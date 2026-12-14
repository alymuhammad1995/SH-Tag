package com.aly.audiotagger;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Runs the daily check in the background, with the app closed. */
public class UpdateJobService extends JobService {

    @Override
    public boolean onStartJob(final JobParameters params) {
        if (!Prefs.updatesOn(this)) {
            jobFinished(params, false);
            return false;
        }
        Updates.check(this, new Updates.Callback() {
            public void done(String tag) {
                if (tag != null) {
                    String installed = "1.0.1";
                    try {
                        android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                        if (pi.versionName != null) installed = pi.versionName;
                    } catch (Throwable ignored) {
                    }
                    if (Updates.isNewer(tag, installed)) UpdateNotify.show(UpdateJobService.this, tag);
                }
                jobFinished(params, false);
            }
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
