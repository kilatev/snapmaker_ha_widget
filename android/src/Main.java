package net.gordpool.u1widget;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.*;

public final class Main extends Activity {
    private final Handler h=new Handler(Looper.getMainLooper());
    private FrameLayout card;
    private Switch notice;
    private static final int NOTICE_PERMISSION=31;
    private boolean started;
    private final Runnable tick=new Runnable() {
        public void run() {
            if(!started) return;
            Widget.IO.execute(()->{
                Widget.refresh(getApplicationContext());
                h.post(()->{if(started) show();});
            });
            h.postDelayed(this,15000);
        }
    };
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().getDecorView().setSystemUiVisibility(0);
        LinearLayout outer=new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL); outer.setPadding(dp(18),dp(44),dp(18),dp(16));
        outer.setBackgroundColor(0xFF0D161A);
        TextView title=new TextView(this); title.setText("Snapmaker U1"); title.setTextSize(25); title.setTextColor(0xFFE7F5F1);
        outer.addView(title);
        card=new FrameLayout(this);
        LinearLayout.LayoutParams cardParams=new LinearLayout.LayoutParams(-1,dp(180)); cardParams.topMargin=dp(16);
        outer.addView(card,cardParams);
        Button pin=new Button(this); pin.setText("Добавить виджет на экран");
        pin.setOnClickListener(v->{
            AppWidgetManager mgr=AppWidgetManager.getInstance(this);
            if(mgr.isRequestPinAppWidgetSupported()) mgr.requestPinAppWidget(new ComponentName(this,Widget.class),null,null);
            else Toast.makeText(this,"Добавь виджет через меню рабочего стола",Toast.LENGTH_LONG).show();
        });
        outer.addView(pin);
        notice=new Switch(this);
        notice.setText("Прогресс печати в шторке");
        notice.setChecked(PrintNotice.enabled(this));
        notice.setOnClickListener(v->{
            if(notice.isChecked() && Build.VERSION.SDK_INT>=33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTICE_PERMISSION);
            } else {
                setNotice(notice.isChecked());
            }
        });
        outer.addView(notice);
        Button waste=new Button(this);waste.setText("Вывоз мусора и напоминания");
        waste.setOnClickListener(v->startActivity(new Intent(this,WasteSettings.class)));
        outer.addView(waste);
        TextView note=new TextView(this);
        note.setText("В приложении данные обновляются каждые 15 секунд. На рабочем столе Android решает, когда обновить автоматически; ↻ обновляет по нажатию. Вне дома включи Tailscale.");
        note.setTextSize(14); note.setTextColor(0xFFA9BDBF); outer.addView(note);
        ScrollView scroll=new ScrollView(this);scroll.addView(outer);setContentView(scroll); show();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==NOTICE_PERMISSION) setNotice(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED);
    }
    private void setNotice(boolean on) {
        notice.setChecked(on);
        PrintNotice.setEnabled(this,on);
        if(on && started) { h.removeCallbacks(tick); tick.run(); }
    }
    private int dp(int d) { return Math.round(d*getResources().getDisplayMetrics().density); }
    private void show() {
        card.removeAllViews();
        View v=Widget.view(this).apply(this,card);
        v.setOnClickListener(null);
        v.findViewById(R.id.refresh).setOnClickListener(w->{h.removeCallbacks(tick); tick.run();});
        v.findViewById(R.id.wasteRow).setOnClickListener(w->startActivity(new Intent(this,WasteSettings.class)));
        card.addView(v);
    }
    @Override protected void onStart() {
        super.onStart(); started=true; tick.run();
        Waste.IO.execute(()->{Waste.refresh(getApplicationContext());h.post(()->{if(started)show();});});
    }
    @Override protected void onStop() { started=false; h.removeCallbacks(tick); super.onStop(); }
}
