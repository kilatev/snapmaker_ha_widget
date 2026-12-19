package net.gordpool.u1widget;

import android.app.job.*;

public final class WasteSyncJob extends JobService {
    @Override public boolean onStartJob(JobParameters p) {
        Waste.IO.execute(()->{try{Waste.refresh(getApplicationContext());}finally{jobFinished(p,false);}});
        return true;
    }
    @Override public boolean onStopJob(JobParameters p){return true;}
}
