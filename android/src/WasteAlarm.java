package net.gordpool.u1widget;

import android.content.*;

public final class WasteAlarm extends BroadcastReceiver {
    static final String REMIND="net.gordpool.u1widget.WASTE_REMIND";
    @Override public void onReceive(Context c,Intent intent) {
        String action=intent.getAction();
        if(REMIND.equals(action))Waste.fire(c);
        else if(Intent.ACTION_BOOT_COMPLETED.equals(action)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                ||Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action)){
            Waste.ensureScheduled(c);Waste.schedule(c);Widget.render(c,false);
        }
    }
}
