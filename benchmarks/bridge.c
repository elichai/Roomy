#include <jni.h>
#include <stdbool.h>
#include <sys/stat.h>
#include <stdlib.h>

struct context { JNIEnv *env; jobject target; jmethodID accept; };
extern void native_walk(const unsigned char *, size_t, size_t, void *,
                        bool (*)(void *,const unsigned char *,size_t));

static bool emit(void *opaque,const unsigned char *data,size_t length) {
    struct context *ctx=opaque;
    JNIEnv *env=ctx->env;
    jbyteArray bytes=(*env)->NewByteArray(env,length);
    if(!bytes) return false;
    (*env)->SetByteArrayRegion(env,bytes,0,length,(const jbyte *)data);
    (*env)->CallVoidMethod(env,ctx->target,ctx->accept,bytes);
    (*env)->DeleteLocalRef(env,bytes);
    return !(*env)->ExceptionCheck(env);
}

JNIEXPORT void JNICALL Java_dev_roomy_Bench_rust(JNIEnv *env,jobject obj,jbyteArray root,jint workers) {
    jclass cls=(*env)->GetObjectClass(env,obj);
    struct context ctx={env,obj,(*env)->GetMethodID(env,cls,"accept","([B)V")};
    if(!ctx.accept) return;
    jsize n=(*env)->GetArrayLength(env,root);
    jbyte *path=(*env)->GetByteArrayElements(env,root,NULL);
    if(!path) return;
    native_walk((unsigned char *)path,n,workers,&ctx,emit);
    (*env)->ReleaseByteArrayElements(env,root,path,JNI_ABORT);
}

// A thin per-entry metadata call for the Java coordinator. The fixture uses
// ASCII paths so JNI modified UTF-8 is identical to filesystem UTF-8.
JNIEXPORT jlong JNICALL Java_dev_roomy_Bench_stat(JNIEnv *env,jclass cls,jstring filename,
                                                 jlongArray dates,jint i) {
    (void)cls;
    const char *path=(*env)->GetStringUTFChars(env,filename,NULL);
    if(!path) return -3;
    struct stat st;
    int error=lstat(path,&st);
    (*env)->ReleaseStringUTFChars(env,filename,path);
    if(error) return -3;
    jlong date=st.st_mtime;
    (*env)->SetLongArrayRegion(env,dates,i,1,&date);
    return S_ISREG(st.st_mode)?st.st_size:(S_ISDIR(st.st_mode)?-1:-2);
}
