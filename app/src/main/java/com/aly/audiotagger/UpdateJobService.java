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
                // No guessed fallback here: without the installed version there is no honest
                // comparison, and a wrong one is a notification about an update he already has.
                String installed = null;
                try {
                    android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                    installed = pi.versionName;
                } catch (Throwable ignored) {
                }
                if (tag != null && installed != null && installed.length() > 0
                        && Updates.isNewer(tag, installed)) {
                    UpdateNotify.show(UpdateJobService.this, tag);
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
