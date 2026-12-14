package net.gordpool.u1widget;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class PrintNotice {
    private static final String CHANNEL="print_progress";
    private static final int ID=3;

    static boolean enabled(Context c) {
        return c.getSharedPreferences("print_notice",Context.MODE_PRIVATE).getBoolean("enabled",false);
    }

    static synchronized void setEnabled(Context c,boolean on) {
        c.getSharedPreferences("print_notice",Context.MODE_PRIVATE).edit().putBoolean("enabled",on).apply();
        if(on) Widget.ensureScheduled(c);
        else {
            c.getSystemService(NotificationManager.class).cancel(ID);
            Widget.cancelIfUnused(c);
        }
    }

    static boolean active(String state) {
        return "printing".equals(state) || "paused".equals(state);
    }

    static String detail(int percent,int minutes,boolean offline) {
        String progress=percent<0 ? "" : percent+"% · ";
        if(offline) return progress+"Нет связи";
        if(minutes<0) return percent<0 ? "Осталось неизвестно" : percent+"%";
        return progress+"≈ "+(minutes>=60 ? minutes/60+" ч " : "")+minutes%60+" мин";
    }

    static synchronized void publish(Context c,PrintData d,boolean offline) {
        if(!enabled(c)) return;
        NotificationManager m=c.getSystemService(NotificationManager.class);
        if(d==null || !active(d.state)) { m.cancel(ID); return; }
        if(!m.areNotificationsEnabled()) return;
        m.createNotificationChannel(new NotificationChannel(CHANNEL,"Прогресс печати",NotificationManager.IMPORTANCE_LOW));
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(c,2,new Intent(c,Main.class),flags);
        PendingIntent refresh=PendingIntent.getForegroundService(c,1,new Intent(c,ManualRefresh.class),flags);
        Notification notice=new Notification.Builder(c,CHANNEL)
            .setSmallIcon(R.drawable.print_notice)
            .setContentTitle("Snapmaker U1 · "+Widget.label(d.state))
            .setContentText(detail(d.percent,d.minutes,offline))
            .setProgress(100,Math.max(d.percent,0),d.percent<0)
            .setWhen(d.time).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null,"Обновить",refresh).build())
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(true).setOnlyAlertOnce(true).build();
        try { m.notify(ID,notice); } catch(SecurityException ignored) { /* permission may have been revoked */ }
    }
}
