package com.workspacehelper.app;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.json.JSONObject;

// Runs in the background (every ~15 min, even when the app is closed) and
// posts a notification when the PC transitions from online to offline.
public class StatusWorker extends Worker {
    public StatusWorker(@NonNull Context c, @NonNull WorkerParameters p) {
        super(c, p);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        SharedPreferences pr = ctx.getSharedPreferences("wh", Context.MODE_PRIVATE);
        // Keep the 5-minute heads-ups up to date (independent of "PC alerts").
        try { ReminderPlanner.plan(ctx); } catch (Exception ignored) {}
        if (!pr.getBoolean("notif_enabled", false)) return Result.success();
        String url = pr.getString("url", "");
        String secret = pr.getString("secret", "");
        String dev = pr.getString("deviceId", "");
        if (url.isEmpty() || secret.isEmpty() || dev.isEmpty()) return Result.success();

        String res = Net.get(Net.fbUrl(url, "devices/" + dev + "/status", secret));
        boolean online = false;
        JSONObject st = null;
        try {
            if (res != null && !res.equals("null")) {
                st = new JSONObject(res);
                online = st.optBoolean("online", false)
                        && (System.currentTimeMillis() / 1000.0 - st.optLong("ts", 0) < 120);
            }
        } catch (Exception ignored) {}

        boolean last = pr.getBoolean("last_online", true);
        if (last && !online) {
            Notif.battery(ctx, "PC went offline");
        } else if (!last && online) {
            Notif.battery(ctx, "PC is back online");
        }

        // PC battery / charging alerts.
        if (st != null && online) {
            JSONObject batt = st.optJSONObject("battery");
            if (batt != null) {
                boolean charging = batt.optBoolean("charging", true);
                int pct = batt.optInt("percent", 100);
                boolean lastCharging = pr.getBoolean("last_charging", charging);
                int lastPct = pr.getInt("last_batt_pct", pct);

                if (lastCharging && !charging) {
                    Notif.battery(ctx, "PC unplugged - on battery (" + pct + "%)");
                } else if (!lastCharging && charging) {
                    Notif.battery(ctx, "PC is charging (" + pct + "%)");
                }
                // Milestone alerts while on battery: crossing below 50 / 30 / 20.
                if (!charging) {
                    int[] marks = {50, 30, 20};
                    for (int mk : marks) {
                        if (lastPct > mk && pct <= mk) {
                            Notif.battery(ctx, "PC battery at " + pct + "%");
                            break;
                        }
                    }
                }
                pr.edit()
                        .putBoolean("last_charging", charging)
                        .putInt("last_batt_pct", pct)
                        .apply();
            }
        }

        // US daylight-saving reminder (for schedules that follow US time).
        if (pr.getBoolean("dst_alerts", false)) {
            String dstMsg = dstMessageForToday();
            if (dstMsg != null && !pr.getString("dst_last", "").equals(dstMsg)) {
                Notif.battery(ctx, dstMsg);
                pr.edit().putString("dst_last", dstMsg).apply();
            }
        }

        pr.edit().putBoolean("last_online", online).apply();
        return Result.success();
    }

    // Returns a message if today is a US DST transition (2nd Sun Mar / 1st Sun Nov).
    private static String dstMessageForToday() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        int y = c.get(java.util.Calendar.YEAR);
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(c.getTime());
        String spring = nthSunday(y, java.util.Calendar.MARCH, 2);
        String fall = nthSunday(y, java.util.Calendar.NOVEMBER, 1);
        if (today.equals(spring)) return "US clocks sprang forward today - check your schedule";
        if (today.equals(fall)) return "US clocks fell back today - check your schedule";
        return null;
    }

    private static String nthSunday(int year, int month, int n) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.clear();
        c.set(year, month, 1);
        while (c.get(java.util.Calendar.DAY_OF_WEEK) != java.util.Calendar.SUNDAY)
            c.add(java.util.Calendar.DAY_OF_MONTH, 1);
        c.add(java.util.Calendar.DAY_OF_MONTH, (n - 1) * 7);
        return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(c.getTime());
    }
}
