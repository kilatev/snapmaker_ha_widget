package net.gordpool.u1widget;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.graphics.Color;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.widget.RemoteViews;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class Waste {
    private static final String CHANNEL="waste_pickups";
    private static final int JOB=120613, ALARM=45, NOTICE_ID=45, TEST_ID=46;
    private static final long STALE=36L*60*60*1000;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("d MMMM",new Locale("ru"));
    static final ExecutorService IO=Executors.newSingleThreadExecutor();

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("waste_calendar",Context.MODE_PRIVATE); }
    static String url(Context c) { return prefs(c).getString("url",Endpoints.WASTE); }
    static boolean enabled(Context c) { return prefs(c).getBoolean("notice",false); }
    static boolean validUrl(String value) {
        if(value.isEmpty()) return true;
        try {
            URI u=URI.create(value);
            return "https".equals(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null&&
                u.getRawQuery()==null&&u.getRawFragment()==null&&u.getPath().length()>1&&
                value.length()<=1000;
        } catch(IllegalArgumentException ex) { return false; }
    }

    static synchronized void setUrl(Context c,String value) {
        if(value.equals(url(c))) return;
        prefs(c).edit().putString("url",value).remove("cache").remove("readAt").remove("error").remove("sent").apply();
        ensureScheduled(c); schedule(c);
        Widget.render(c,false);
    }

    static synchronized void setEnabled(Context c,boolean on) {
        prefs(c).edit().putBoolean("notice",on).apply();
        if(on) channel(c); else c.getSystemService(NotificationManager.class).cancel(NOTICE_ID);
        ensureScheduled(c);schedule(c);
    }

    static List<WasteSchedule.Pickup> parse(String json) throws JSONException {
        JSONObject data=new JSONObject(json);
        if(!"Europe/Riga".equals(data.getString("timezone"))) throw new JSONException("Calendar timezone");
        JSONArray items=data.getJSONArray("items");
        if(items.length()>2048) throw new JSONException("Too many pickups");
        List<WasteSchedule.Pickup> rows=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(int i=0;i<items.length();i++) {
            JSONObject item=items.getJSONObject(i);
            String date=item.getString("date"),type=item.getString("type");
            if(!date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")||!seen.add(date+type)) throw new JSONException("Pickup date");
            rows.add(new WasteSchedule.Pickup(LocalDate.parse(date),type));
        }
        return rows;
    }

    private static List<WasteSchedule.Pickup> cached(Context c) {
        try{return parse(prefs(c).getString("cache",""));}catch(Exception e){return Collections.emptyList();}
    }

    static void refresh(Context c) {
        String endpoint=url(c);
        if(endpoint.isEmpty()) return;
        try {
            String json=new String(PrintData.read(endpoint,"",262144),StandardCharsets.UTF_8);
            parse(json);
            synchronized(Waste.class) {
                if(!endpoint.equals(url(c)))return;
                prefs(c).edit().putString("cache",json).putLong("readAt",System.currentTimeMillis()).remove("error").apply();
                schedule(c);
            }
        } catch(Exception e) {
            synchronized(Waste.class) {if(endpoint.equals(url(c)))prefs(c).edit().putBoolean("error",true).apply();}
            Log.w("U1Waste","Calendar request failed: "+e.getClass().getSimpleName());
        }
        Widget.render(c,false);
    }

    static synchronized void ensureScheduled(Context c) {
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(url(c).isEmpty()||(Widget.ids(c).length==0&&!enabled(c))) {js.cancel(JOB);return;}
        if(js.getPendingJob(JOB)!=null)return;
        js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,WasteSyncJob.class))
            .setPeriodic(6*60*60*1000L).setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
    }

    private static String countdown(LocalDate today,LocalDate date) {
        long d=ChronoUnit.DAYS.between(today,date);
        return d==0?"сегодня":d==1?"завтра":d+" д";
    }

    static CharSequence summary(Context c,boolean compact) {
        if(url(c).isEmpty())return compact?"Мусор · настроить":"Укажи адрес API календаря";
        if(prefs(c).getLong("readAt",0)==0)return prefs(c).getBoolean("error",false)?
            (compact?"Мусор · нет связи":"Нет связи с календарём. Проверь Tailscale."):(compact?"Мусор · загружаю…":"Загружаю календарь…");
        LocalDate today=LocalDate.now(WasteSchedule.RIGA);
        List<WasteSchedule.Pickup> dates=cached(c);
        boolean old=prefs(c).getBoolean("error",false)||System.currentTimeMillis()-prefs(c).getLong("readAt",0)>STALE;
        SpannableStringBuilder text=new SpannableStringBuilder(compact?"Мусор · ":"");
        boolean any=false;
        for(String kind:new String[]{WasteSchedule.YELLOW,WasteSchedule.GREEN}) {
            WasteSchedule.Pickup p=WasteSchedule.next(dates,kind,today);
            if(p==null) continue;
            if(any)text.append(compact?" · ":"\n");
            int start=text.length();
            text.append(compact?(WasteSchedule.YELLOW.equals(kind)?"Жёлт.":"Зел."):WasteSchedule.label(kind)+" бак")
                .append(" ").append(countdown(today,p.date));
            if(!compact)text.append(" · ").append(DATE.format(p.date));
            text.setSpan(new ForegroundColorSpan(WasteSchedule.YELLOW.equals(kind)?0xFFFFDA7F:0xFF92EBC0),
                start,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            any=true;
        }
        if(!any)text.append("нет дат");
        if(old)text.append(compact?" *":"\nПоследние сохранённые даты");
        return text;
    }

    static void render(Context c,RemoteViews view) {
        view.setTextViewText(R.id.wasteRow,summary(c,true));
        view.setContentDescription(R.id.wasteRow,summary(c,false));
        view.setOnClickPendingIntent(R.id.wasteRow,open(c));
    }

    private static PendingIntent open(Context c) {
        return PendingIntent.getActivity(c,ALARM,new Intent(c,WasteSettings.class),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent alarm(Context c) {
        return PendingIntent.getBroadcast(c,ALARM,new Intent(c,WasteAlarm.class).setAction(WasteAlarm.REMIND),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static LocalDate lastDay(Context c) {
        String day=prefs(c).getString("sent","");
        return day.isEmpty()?null:LocalDate.parse(day);
    }

    static synchronized void schedule(Context c) {
        AlarmManager mgr=c.getSystemService(AlarmManager.class);
        PendingIntent pi=alarm(c);mgr.cancel(pi);
        if(!enabled(c)||!permitted(c))return;
        ZonedDateTime next=WasteSchedule.nextEvening(cached(c),Instant.now(),lastDay(c));
        if(next!=null)mgr.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next.toInstant().toEpochMilli(),pi);
    }

    private static void channel(Context c) {
        c.getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL,"Вывоз мусора",NotificationManager.IMPORTANCE_DEFAULT));
    }

    private static boolean permitted(Context c) {
        NotificationManager m=c.getSystemService(NotificationManager.class);
        NotificationChannel existing=m.getNotificationChannel(CHANNEL);
        return m.areNotificationsEnabled()&&(existing==null||existing.getImportance()!=NotificationManager.IMPORTANCE_NONE);
    }

    private static boolean notify(Context c,int id,String body) {
        if(!permitted(c))return false;
        channel(c);
        try {
            c.getSystemService(NotificationManager.class).notify(id,new Notification.Builder(c,CHANNEL)
                .setSmallIcon(R.drawable.waste_notice).setContentTitle("Вывоз мусора")
                .setContentText(body.replace('\n',' ')).setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(open(c)).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build());
            return true;
        }catch(SecurityException ex){return false;}
    }

    static boolean test(Context c) {return notify(c,TEST_ID,"Тест: напоминания календаря работают.");}

    static synchronized void fire(Context c) {
        ZonedDateTime now=ZonedDateTime.now(WasteSchedule.RIGA);
        LocalDate today=now.toLocalDate();
        if(enabled(c)&&!now.toLocalTime().isBefore(WasteSchedule.EVENING)&&
                now.toLocalTime().isBefore(WasteSchedule.CUTOFF)&&!today.equals(lastDay(c))) {
            StringBuilder body=new StringBuilder();
            for(WasteSchedule.Pickup p:WasteSchedule.due(cached(c),today)) {
                if(body.length()>0)body.append('\n');
                body.append(p.date.equals(today.plusDays(1))?"Завтра":"Послезавтра")
                    .append(", ").append(DATE.format(p.date)).append(": ")
                    .append(WasteSchedule.label(p.type).toLowerCase(new Locale("ru"))).append(" бак.");
            }
            if(body.length()>0 && notify(c,NOTICE_ID,body.toString()))prefs(c).edit().putString("sent",today.toString()).apply();
        }
        schedule(c); Widget.render(c,false);
    }

    private Waste(){}
}
