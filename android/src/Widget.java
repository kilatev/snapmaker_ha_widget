package net.gordpool.u1widget;

import android.app.PendingIntent;
import android.app.job.*;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.util.Log;
import android.widget.RemoteViews;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public final class Widget extends AppWidgetProvider {
    static final int JOB=120612;
    static final ExecutorService IO=Executors.newSingleThreadExecutor();
    static volatile PrintData last;
    static volatile boolean offline;

    static int[] ids(Context c) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c,Widget.class));
    }

    static void ensureScheduled(Context c) {
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        if(scheduler.getPendingJob(JOB)!=null) return;
        int result=scheduler.schedule(new JobInfo.Builder(JOB,new ComponentName(c,RefreshJob.class))
             .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L).build());
        if(result!=JobScheduler.RESULT_SUCCESS) Log.w("U1Widget","Periodic refresh was not scheduled");
    }

    @Override public void onEnabled(Context c) { ensureScheduled(c); }
    @Override public void onDisabled(Context c) { cancelIfUnused(c); }

    static void cancelIfUnused(Context c) {
        if(ids(c).length==0 && !PrintNotice.enabled(c)) c.getSystemService(JobScheduler.class).cancel(JOB);
        Waste.ensureScheduled(c);
    }

    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids) {
        ensureScheduled(c);
        render(c,false);
        Waste.ensureScheduled(c);
        updateAsync(c);
    }

    @Override public void onReceive(Context c,Intent i) {
        if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            if(ids(c).length!=0 || PrintNotice.enabled(c)) onUpdate(c,AppWidgetManager.getInstance(c),ids(c));
        } else {
            super.onReceive(c,i);
        }
    }

    void updateAsync(Context c) {
        PendingResult result=goAsync(); Context app=c.getApplicationContext();
        IO.execute(()->{try { refresh(app); } finally { result.finish(); }});
    }

    static void refresh(Context c) { refresh(c,false); }

    static void refresh(Context c,boolean manual) {
        for(int attempt=0;;attempt++) {
            try { last=PrintData.load(last); offline=false; break; }
            catch(Exception e) {
                if(!manual || attempt==1) {
                    offline=true;
                    Log.w("U1Widget","Refresh failed: "+e.getClass().getSimpleName());
                    break;
                }
                android.os.SystemClock.sleep(500);
            }
        }
        render(c,false);
        PrintNotice.publish(c,last,offline);
    }

    static void render(Context c,boolean refreshing) {
        AppWidgetManager m=AppWidgetManager.getInstance(c);
        int[] widgets=ids(c);
        if(widgets.length>0) m.updateAppWidget(widgets,view(c,refreshing));
    }

    static String label(String s) {
        switch(s) {
            case "printing": return "Печатает";
            case "paused": return "Пауза";
            case "complete": return "Готово";
            case "cancelled": case "canceled": return "Отменено";
            case "error": return "Ошибка";
            case "standby": return "Ожидает";
            default: return "Нет данных";
        }
    }

    private static Bitmap progress(int percent,int a,int b) {
        int width=480, height=28;
        Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(image);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFF344850);
        canvas.drawRoundRect(0,0,width,height,14,14,paint);
        if(percent>0) {
            float end=width*Math.min(percent,100)/100f;
            paint.setShader(new LinearGradient(0,0,end,0,a,b,Shader.TileMode.CLAMP));
            canvas.drawRoundRect(0,0,end,height,Math.min(end/2,14),14,paint);
        }
        return image;
    }

    private static final int[] SPOOL_ICONS={R.id.spool0,R.id.spool1,R.id.spool2,R.id.spool3};
    private static final int[] SPOOL_TEXT={R.id.spoolText0,R.id.spoolText1,R.id.spoolText2,R.id.spoolText3};

    private static Bitmap spoolIcon(String rgb,boolean loaded) {
        Bitmap image=Bitmap.createBitmap(42,42,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(image);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(loaded && rgb.matches("[0-9a-fA-F]{6}") ? Color.parseColor("#"+rgb) : 0xFF344850);
        canvas.drawCircle(21,21,15,paint);
        paint.setColor(0xFF9BAEB2);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        canvas.drawCircle(21,21,15,paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ModelPalette.PANEL);
        canvas.drawCircle(21,21,4,paint);
        return image;
    }

    static RemoteViews view(Context c) { return view(c,false); }

    private static RemoteViews view(Context c,boolean refreshing) {
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.widget);
        PrintData d=last;
        v.setTextViewText(R.id.status,refreshing ? "U1 · Обновляю…" : offline ? "U1 · Нет связи" : d==null ? "SNAPMAKER U1" : "U1 · "+label(d.state));
        boolean themed=d!=null && ("printing".equals(d.state)||"paused".equals(d.state));
        int a=themed ? d.palette[0] : ModelPalette.MINT;
        int b=themed ? d.palette[1] : ModelPalette.MINT_LIGHT;
        int tint=!refreshing && (offline || (d!=null && "error".equals(d.state))) ? 0xFFFF8B80 : d!=null && "paused".equals(d.state) ? 0xFFFFD166 : a;
        v.setTextColor(R.id.status,tint);
        v.setTextViewText(R.id.refreshTime,d==null ? "" : new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(d.time)));
        int p=d==null?-1:d.percent;
        v.setTextViewText(R.id.percent,p<0 ? "—":p+"%");
        v.setImageViewBitmap(R.id.track,progress(p,a,b));
        v.setContentDescription(R.id.track,p<0 ? "Прогресс неизвестен" : "Прогресс печати: "+p+"%");
        v.setTextColor(R.id.refresh,b);
        if(offline) v.setTextViewText(R.id.details,d!=null ? "Последние данные" : "Проверь Wi‑Fi или Tailscale");
        else if(d!=null) {
            StringBuilder t=new StringBuilder();
            if(d.minutes>=0) {
                t.append("≈ ");
                if(d.minutes>=60) t.append(d.minutes/60).append(" ч ");
                t.append(d.minutes%60).append(" мин");
            }
            if(d.layer>0 && d.layers>0 && ("printing".equals(d.state)||"paused".equals(d.state))) {
                if(t.length()>0) t.append('\n');
                t.append("Слой ").append(d.layer).append(" / ").append(d.layers);
            }
            v.setTextViewText(R.id.details,t.length()==0 ? "Snapmaker U1":t.toString());
        }
        for(int i=0;i<4;i++) {
            JSONObject slot=d==null || d.spools==null ? null : d.spools.optJSONObject(i);
            boolean loaded=slot!=null && slot.optBoolean("loaded");
            boolean empty=slot!=null && Boolean.FALSE.equals(slot.opt("loaded"));
            int grams=loaded ? slot.optInt("grams",-1) : -1;
            String value=grams>=0 ? "≈"+grams+" г" : "—";
            String rgb=loaded ? slot.optString("color") : "";
            v.setImageViewBitmap(SPOOL_ICONS[i],spoolIcon(rgb,loaded));
            v.setTextViewText(SPOOL_TEXT[i],(i+1)+" "+value);
            v.setContentDescription(SPOOL_TEXT[i],"Катушка "+(i+1)+": "+
                (empty ? "пусто" : grams>=0 ? "по Spoolman примерно "+grams+" граммов" : "остаток неизвестен"));
        }
        if(d!=null && d.image!=null) v.setImageViewBitmap(R.id.preview,d.image);
        Waste.render(c,v);
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        v.setOnClickPendingIntent(R.id.refresh,PendingIntent.getForegroundService(c,1,new Intent(c,ManualRefresh.class),flags));
        v.setOnClickPendingIntent(R.id.card,PendingIntent.getActivity(c,2,new Intent(c,Main.class),flags));
        return v;
    }
}
