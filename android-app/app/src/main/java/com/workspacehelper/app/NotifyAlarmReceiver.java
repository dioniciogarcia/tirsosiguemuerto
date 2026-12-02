package com.workspacehelper.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Posts a notification when a scheduled alarm fires. */
public class NotifyAlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String text = intent.getStringExtra("text");
        if (text != null && !text.isEmpty()) {
            Notif.battery(ctx, text);
        }
    }
}
