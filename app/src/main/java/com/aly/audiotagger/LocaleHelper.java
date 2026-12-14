package com.aly.audiotagger;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.view.View;

import java.util.Locale;

/** Applies the chosen app language to a context and to view direction. */
final class LocaleHelper {

    private LocaleHelper() {}

    static Context wrap(Context base) {
        String lang = Prefs.language(base);
        if ("system".equals(lang)) return base;
        Locale locale = new Locale(lang);
        if ("ar".equals(lang)) {
            // Western digits everywhere: the app shows 35, never ٣٥
            try {
                locale = new Locale.Builder().setLanguage("ar").setRegion("EG").setExtension('u', "nu-latn").build();
            } catch (Throwable ignored) {}
        }
        Locale.setDefault(locale);
        Configuration c = new Configuration(base.getResources().getConfiguration());
        if (Build.VERSION.SDK_INT >= 17) {
            c.setLocale(locale);
            c.setLayoutDirection(locale);
        } else {
            c.locale = locale;
        }
        return base.createConfigurationContext(c);
    }

    static boolean isRtl(Context c) {
        return c.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    /** Layout direction for a root view: Arabic is RTL, English is LTR. */
    static int direction(Context c) {
        return isRtl(c) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
    }
}
