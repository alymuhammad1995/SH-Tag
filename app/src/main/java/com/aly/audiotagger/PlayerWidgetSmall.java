package com.aly.audiotagger;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;

/** The square: artwork filling the card, one play/pause button in the corner. */
public class PlayerWidgetSmall extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        Widgets.updateAll(c);
    }

    @Override
    public void onEnabled(Context c) {
        Widgets.updateAll(c);
    }
}
