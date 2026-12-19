package net.gordpool.u1widget;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

public final class ManualRefresh extends Service {
    private static final String CHANNEL="widget_refresh";
    private final Handler main=new Handler(Looper.getMainLooper());
    private int latestStart;
    private boolean running;

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        latestStart=startId;
        if(running) return START_NOT_STICKY;
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL,"Обновление виджета",NotificationManager.IMPORTANCE_LOW));
        startForeground(1,new Notification.Builder(this,CHANNEL)
            .setContentTitle("Обновление Snapmaker U1").setSmallIcon(R.drawable.icon)
            .setOngoing(true).setOnlyAlertOnce(true).build());
        running=true;
        Context c=getApplicationContext();
        Widget.render(c,true);
        Widget.IO.execute(()->{
            try { Widget.refresh(c,true); Waste.refresh(c); }
            finally {
                main.post(()->{
                    running=false;
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    stopSelf(latestStart);
                });
            }
        });
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
