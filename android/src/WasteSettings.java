package net.gordpool.u1widget;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.*;
import android.text.InputType;
import android.view.View;
import android.widget.*;

public final class WasteSettings extends Activity {
    private static final int NOTICE_PERMISSION=32;
    private EditText api;
    private Switch reminders;
    private TextView status;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll=new ScrollView(this);
        LinearLayout outer=new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);outer.setPadding(dp(18),dp(44),dp(18),dp(24));
        outer.setBackgroundColor(0xFF0D161A);
        scroll.addView(outer);
        TextView title=new TextView(this);title.setText("Вывоз мусора");title.setTextSize(25);outer.addView(title);
        status=new TextView(this);status.setTextSize(16);status.setPadding(0,dp(14),0,dp(14));outer.addView(status);
        api=new EditText(this);
        api.setHint("https://…/waste/api/v1/pickups");
        api.setSingleLine(true);api.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        api.setText(Waste.url(this));outer.addView(api);
        Button save=new Button(this);save.setText("Сохранить адрес и обновить");outer.addView(save);
        save.setOnClickListener(v->{
            String value=api.getText().toString().trim();
            if(!Waste.validUrl(value)){api.setError("Нужна ссылка HTTPS на API без параметров");return;}
            Waste.setUrl(this,value);refresh();
        });
        reminders=new Switch(this);
        reminders.setText("Вечерние напоминания на телефоне");
        reminders.setChecked(Waste.enabled(this));outer.addView(reminders);
        reminders.setOnClickListener(v->{
            if(reminders.isChecked()&&Build.VERSION.SDK_INT>=33&&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTICE_PERMISSION);
            else setNotice(reminders.isChecked());
        });
        Button test=new Button(this);test.setText("Тестовое уведомление");outer.addView(test);
        test.setOnClickListener(v->{
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
                Toast.makeText(this,"Сначала включи вечерние напоминания",Toast.LENGTH_LONG).show();
            }else if(!Waste.test(this))Toast.makeText(this,"Разреши уведомления в настройках Android",Toast.LENGTH_LONG).show();
        });
        TextView note=new TextView(this);
        note.setText("За два дня и за день около 19:00 по Риге. Напоминания используют последний загруженный график, даже если телефон без сети. Для обновления графика нужен доступ к Tailscale.");
        outer.addView(note);
        setContentView(scroll);
        outer.setFocusableInTouchMode(true);outer.requestFocus();
        refresh();
    }
    private void refresh(){
        status.setText(Waste.summary(this,false));
        Waste.IO.execute(()->{
            Waste.refresh(getApplicationContext());
            runOnUiThread(()->{if(!isDestroyed())status.setText(Waste.summary(this,false));});
        });
    }
    private void setNotice(boolean on) {
        reminders.setChecked(on);
        Waste.setEnabled(this,on);
        if(on)refresh();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==NOTICE_PERMISSION)setNotice(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED);
    }
    private int dp(int d){return Math.round(d*getResources().getDisplayMetrics().density);}
}
