package com.aly.audiotagger;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;

/** The wide card: blurred artwork behind, the track on the left, transport under it. */
public class PlayerWidgetMedium extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        Widgets.updateAll(c);
    }

    @Override
    public void onEnabled(Context c) {
        Widgets.updateAll(c);
    }
}
