package dev.roomy;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Process-wide jobs survive Activity recreation. All shared state is main-thread confined. */
public final class ScanService extends Service {
    static final ExecutorService workers=Executors.newFixedThreadPool(2);
    static final Job storage=new Job(), apps=new Job();
    static Consumer<Job> listener;
    private static ScanService active;
    private static final Handler main=new Handler(Looper.getMainLooper());

    static final class Job {
        CancellationSignal token;
        Tree result, preview;
        String message="";
        long elapsed;
        boolean full, lastFull, attempted;

        void stop() {
            if(token!=null) token.cancel();
            token=null;
            preview=null;
            message="";
            full=lastFull;
            if(active!=null) active.refresh();
        }
        void reset() {
            stop();
            result=null;
            attempted=full=lastFull=false;
        }
        void start(Context context,boolean deep) {
            if(token!=null) return;
            Context app=context.getApplicationContext();
            attempted=true;
            boolean packages=this==apps;
            full=deep;
            CancellationSignal id=token=new CancellationSignal();
            message=packages?"Measuring apps…":deep?"Reading folders…":"Reading file index…";
            try {
                app.startForegroundService(new Intent(app,ScanService.class));
            } catch (RuntimeException denied) {
                token=null;
                message="Could not start a background scan. Try again.";
                return;
            }
            workers.execute(()->{
                long start=SystemClock.elapsedRealtime();
                Preview builder=new Preview();
                Consumer<Tree> publish=new Consumer<Tree>() {
                    long next;
                    public void accept(Tree source) {
                        long now=SystemClock.elapsedRealtime();
                        if(now<next) return;
                        next=now+600;
                        Tree snapshot=builder.copy(source);
                        int count=source.files.size();
                        main.post(()->{
                            if(token!=id) return;
                            preview=snapshot;
                            elapsed=now-start;
                            message=packages?"Measuring apps  ·  "+count+" found":
                                (deep?"Deep scan":"Quick scan")+"  ·  "+count+" files  ·  "+MainActivity.size(snapshot.root.bytes);
                            changed();
                        });
                    }
                };
                try {
                    Tree found=packages?Scans.apps(app,id,publish):
                        deep?Scans.deep(id,publish):Scans.indexed(app,id,publish);
                    long ms=SystemClock.elapsedRealtime()-start;
                    main.post(()->{
                        if(token!=id) return;
                        token=null;
                        preview=null;
                        result=found;
                        lastFull=deep;
                        elapsed=ms;
                        message="";
                        changed();
                    });
                } catch(RuntimeException e) {
                    main.post(()->{
                        if(token!=id) return;
                        token=null;
                        preview=null;
                        message="Scan failed. Check access and try again.";
                        changed();
                    });
                }
            });
        }
        void changed() {
            if(active!=null) active.refresh();
            if(listener!=null) listener.accept(this);
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        active=this;
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("scan","Storage scans",NotificationManager.IMPORTANCE_LOW));
        startForeground(7,notification());
        if(intent!=null && "stop".equals(intent.getAction())) {
            storage.stop();
            apps.stop();
            storage.changed();
            apps.changed();
        }
        refresh();
        return START_NOT_STICKY;
    }
    private Notification notification() {
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),flags);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,ScanService.class).setAction("stop"),flags);
        return new Notification.Builder(this,"scan").setContentTitle("Roomy is scanning storage")
            .setContentText(storage.token!=null?storage.message:apps.message)
            .setSmallIcon(android.R.drawable.stat_notify_sync).setOnlyAlertOnce(true)
            .setContentIntent(open).setOngoing(true).setProgress(0,0,true)
            .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"Stop scans",stop).build()).build();
    }
    private void refresh() {
        if(storage.token==null && apps.token==null) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            active=null;
        } else getSystemService(NotificationManager.class).notify(7,notification());
    }
    @Override public void onTimeout(int startId,int type) {
        storage.stop();
        apps.stop();
        storage.changed();
        apps.changed();
        stopSelf();
    }
    @Override public void onDestroy() {
        if(active==this) active=null;
        super.onDestroy();
    }
}
