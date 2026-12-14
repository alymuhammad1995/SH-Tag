package com.aly.audiotagger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Widget and notification buttons land here, whether or not a screen is open. */
public class PlayerReceiver extends BroadcastReceiver {

    static final String ACTION_TOGGLE = "com.aly.audiotagger.widget.TOGGLE";
    static final String ACTION_NEXT = "com.aly.audiotagger.widget.NEXT";
    static final String ACTION_PREV = "com.aly.audiotagger.widget.PREV";
    static final String ACTION_OPEN = "com.aly.audiotagger.widget.OPEN";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (action == null) return;
        if (ACTION_TOGGLE.equals(action)) PlaybackService.send(context, PlaybackService.CMD_TOGGLE, 0);
        else if (ACTION_NEXT.equals(action)) PlaybackService.send(context, PlaybackService.CMD_NEXT, 0);
        else if (ACTION_PREV.equals(action)) PlaybackService.send(context, PlaybackService.CMD_PREV, 0);
        else if (ACTION_OPEN.equals(action)) {
            Intent open = new Intent(context, PlayerActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            try { context.startActivity(open); } catch (Throwable ignored) {}
        }
    }
}
