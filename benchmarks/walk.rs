// Host-only, fail-fast prototype for a controlled UTF-8 fixture.
use std::collections::VecDeque;
use std::ffi::{c_void, OsString};
use std::os::unix::{ffi::OsStrExt, fs::MetadataExt};
use std::path::{Path, PathBuf};
use std::sync::{mpsc, Arc, Mutex};
use std::thread;

enum Task {
    List(PathBuf),
    Stat(PathBuf, Vec<OsString>),
}
enum Reply {
    Names(PathBuf, Vec<OsString>),
    Records(Vec<PathBuf>, Vec<u8>),
}

fn process(base: &Path, task: Task) -> Reply {
    match task {
        Task::List(dir) => {
            let names = base.join(&dir).read_dir().unwrap()
                .map(|e| e.unwrap().file_name()).collect();
            Reply::Names(dir, names)
        }
        Task::Stat(dir, names) => {
            let mut children = Vec::new();
            let mut buf = Vec::with_capacity(128 + 52 * names.len());
            let mut path = base.join(&dir);
            put_name(&mut buf, &dir);
            for name in names {
                path.push(&name);
                let st = path.symlink_metadata().unwrap();
                path.pop();
                let size = if st.is_dir() {
                    children.push(dir.join(&name));
                    -1
                } else if st.is_file() {
                    st.len() as i64
                } else {
                    continue;
                };
                buf.extend_from_slice(&size.to_le_bytes());
                buf.extend_from_slice(&st.mtime().to_le_bytes());
                put_name(&mut buf, Path::new(&name));
            }
            Reply::Records(children, buf)
        }
    }
}

fn put_name(out: &mut Vec<u8>, name: &Path) {
    let bytes = name.as_os_str().as_bytes();
    out.extend_from_slice(&(bytes.len() as u32).to_le_bytes());
    out.extend_from_slice(bytes);
}

type Callback = extern "C" fn(*mut c_void, *const u8, usize) -> bool;

// Only this calling thread invokes Java. Neither JNI references nor the data
// pointer outlive the synchronous call. No Java work runs on Rust workers.
#[no_mangle]
pub unsafe extern "C" fn native_walk(root: *const u8, len: usize, workers: usize,
                                    context: *mut c_void, emit: Callback) {
    let base = Path::new(std::ffi::OsStr::from_bytes(std::slice::from_raw_parts(root, len)));
    thread::scope(|scope| {
        let (send, jobs) = mpsc::channel();
        let jobs = Arc::new(Mutex::new(jobs));
        let (done, results) = mpsc::channel();
        for _ in 0..workers {
            let jobs = jobs.clone();
            let done = done.clone();
            scope.spawn(move || loop {
                let task = jobs.lock().unwrap().recv();
                let Ok(task) = task else { break };
                if done.send(process(base, task)).is_err() { break; }
            });
        }
        drop(done);
        let mut queue = VecDeque::from([Task::List(PathBuf::new())]);
        let mut active = 0;
        while active > 0 || !queue.is_empty() {
            while active < workers * 2 {
                let Some(task) = queue.pop_front() else { break };
                send.send(task).unwrap();
                active += 1;
            }
            match results.recv().unwrap() {
                Reply::Names(dir, names) => {
                    let mut it = names.into_iter();
                    while it.len() > 0 {
                        queue.push_front(Task::Stat(dir.clone(), it.by_ref().take(96).collect()));
                    }
                }
                Reply::Records(children, buf) => {
                    if !emit(context, buf.as_ptr(), buf.len()) { break; }
                    queue.extend(children.into_iter().map(Task::List));
                }
            }
            active -= 1;
        }
        drop(send);
    });
}
