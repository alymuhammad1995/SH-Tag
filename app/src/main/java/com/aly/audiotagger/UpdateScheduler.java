package com.aly.audiotagger;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;

/**
 * The daily check, scheduled with the platform job scheduler: no support library, runs with the
 * app closed, and survives a reboot because the job is persisted.
 */
final class UpdateScheduler {

    private static final int JOB = 4202;
    private static final int JOB_SOON = 4203;

    private UpdateScheduler() {}

    static void schedule(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            JobInfo job = new JobInfo.Builder(JOB, new ComponentName(c, UpdateJobService.class))
                    .setPeriodic(24L * 60L * 60L * 1000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build();
            js.schedule(job);
            // A one-shot as well, so a check happens seconds after the app is opened rather than
            // waiting out the day. Harmless if it runs twice: the notification never repeats.
            JobInfo soon = new JobInfo.Builder(JOB_SOON, new ComponentName(c, UpdateJobService.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setOverrideDeadline(10L * 1000L)
                    .build();
            js.schedule(soon);
        } catch (Throwable ignored) {
        }
    }

    static void cancel(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) {
                js.cancel(JOB);
                js.cancel(JOB_SOON);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Called when the switch is turned on, or the app starts with it already on. */
    static void sync(Context c) {
        if (Prefs.updatesOn(c)) schedule(c);
        else {
            cancel(c);
            UpdateNotify.cancel(c);
        }
    }
}
