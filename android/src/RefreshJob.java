package net.gordpool.u1widget;

import android.app.job.JobParameters;
import android.app.job.JobService;

public final class RefreshJob extends JobService {
    @Override public boolean onStartJob(JobParameters p) {
        Widget.IO.execute(()->{try { Widget.refresh(getApplicationContext()); } finally { jobFinished(p,false); }});
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) { return false; }
}
