package com.workspacehelper.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** Schedules exact one-shot notifications (lunch reopen, shift close, etc.). */
public class AlarmScheduler {

    // Stable request codes so re-scheduling replaces the previous alarm.
    public static final int LUNCH_SOON = 201;
    public static final int LUNCH_OPEN = 202;
    public static final int SHIFT_SOON = 203;
    public static final int SHIFT_CLOSED = 204;

    private static PendingIntent pi(Context ctx, int code, String text, boolean create) {
        Intent i = new Intent(ctx, NotifyAlarmReceiver.class);
        i.setAction("wh.notify." + code);
        if (text != null) i.putExtra("text", text);
        int flags = PendingIntent.FLAG_IMMUTABLE
                | (create ? PendingIntent.FLAG_UPDATE_CURRENT : PendingIntent.FLAG_NO_CREATE);
        return PendingIntent.getBroadcast(ctx, code, i, flags);
    }

    public static void schedule(Context ctx, int code, long triggerAtMillis, String text) {
        if (triggerAtMillis <= System.currentTimeMillis()) return;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent p = pi(ctx, code, text, true);
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, p);
        } catch (SecurityException e) {
            am.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, p);
        }
    }

    public static void cancel(Context ctx, int code) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent p = pi(ctx, code, null, false);
        if (p != null) am.cancel(p);
    }
}
