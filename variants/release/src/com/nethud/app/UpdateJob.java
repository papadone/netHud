package com.nethud.app;

import android.app.job.JobParameters;
import android.app.job.JobService;

public final class UpdateJob extends JobService {
    private UpdateFlow.CheckHandle running;
    @Override public boolean onStartJob(JobParameters params) {
        running=new UpdateFlow.CheckHandle(()->jobFinished(params,false));
        if(UpdateCore.check(this,false,running)) return true;
        running=null;
        return false;
    }
    @Override public boolean onStopJob(JobParameters params) {
        if(running!=null) running.stop();
        running=null;
        return false;
    }
}
