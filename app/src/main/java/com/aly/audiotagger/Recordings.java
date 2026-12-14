package com.aly.audiotagger;

import java.util.Locale;

/** Decides whether a file is a voice recording or a call recording rather than music. */
final class Recordings {

    private Recordings() {}

    private static final String[] FOLDERS = {
            "recording", "recordings", "callrecord", "callrecords", "call record", "callrecorder",
            "voice recorder", "voicerecorder", "voicerecorder", "recorder", "call", "calls",
            "تسجيلات", "تسجيل", "مكالمات", "مكالمة", "مسجل", "ريكورد"
    };

    private static final String[] NAME_STARTS = {
            "rec", "record", "recording", "voice", "audio_rec", "audiorec", "call", "new recording",
            "مكالمة", "تسجيل", "ريكورد"
    };

    /** True when the path, the file name or the media row says this is a recording. */
    static boolean isRecording(AudioRepo.Item it) {
        if (it.mediaRecording) return true;
        String path = it.path == null ? "" : it.path.toLowerCase(Locale.ROOT);
        int slash = path.lastIndexOf('/');
        String folder = slash <= 0 ? "" : path.substring(0, slash);
        int prev = folder.lastIndexOf('/');
        String lastDir = (prev < 0 ? folder : folder.substring(prev + 1));
        for (String f : FOLDERS) {
            if (lastDir.equals(f) || lastDir.contains(f)) return true;
        }
        String name = slash < 0 ? path : path.substring(slash + 1);
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        for (String p : NAME_STARTS) {
            if (name.startsWith(p)) return true;
        }
        return false;
    }

    /**
     * Notification, ringtone and alarm audio. Android keeps those in known folders, so the
     * path is the reliable signal; length is a separate rule and lives in isShort below.
     */
    static boolean isNotificationSound(AudioRepo.Item it) {
        if (it == null) return false;
        String p = it.path == null ? "" : it.path.toLowerCase(java.util.Locale.ROOT);
        if (p.contains("/notifications/") || p.contains("/ringtones/") || p.contains("/alarms/")
                || p.contains("/alarm/") || p.contains("/ui/")) {
            return true;
        }
        if (p.startsWith("/system/media/audio/") || p.startsWith("/product/media/audio/")
                || p.startsWith("/oem/media/") || p.startsWith("/vendor/media/audio/")) {
            return true;
        }
        return false;
    }

    /** Shorter than the length set on the settings page, the one place that threshold lives. */
    static boolean isShort(AudioRepo.Item it, int seconds) {
        return it != null && it.duration > 0 && it.duration < Math.max(1, seconds) * 1000L;
    }
}
