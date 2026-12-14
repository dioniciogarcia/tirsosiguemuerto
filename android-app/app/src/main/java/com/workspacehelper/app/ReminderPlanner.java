package com.workspacehelper.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Reads today's plan from Firebase (work schedule, lunch, one-off lunch,
 * end-of-shift close, running timer, routines, days off) and schedules a
 * phone notification 5 minutes before each event.
 *
 * Runs when the app opens, after any schedule change, and every ~15 minutes
 * from StatusWorker, so it keeps up even if the app stays closed.
 * Must be called off the main thread (it does network reads).
 */
public class ReminderPlanner {

    static final int OPEN = 300, CLOSE = 301, LUNCH_START = 302, LUNCH_END = 303;
    static final int ONCE_CLOSE = 304, ONCE_OPEN = 305, DAY_OFF = 308;
    static final int ROUTINE_BASE = 310;            // 310..339
    static final int RANGE_START = 300, RANGE_END = 340;
    static final long LEAD = 5 * 60 * 1000L;         // 5 minutes before

    public static synchronized void plan(Context ctx) {
        SharedPreferences pr = ctx.getSharedPreferences("wh", Context.MODE_PRIVATE);
        for (int c = RANGE_START; c < RANGE_END; c++) AlarmScheduler.cancel(ctx, c);
        if (!pr.getBoolean("reminders_enabled", true)) return;

        String url = pr.getString("url", ""), secret = pr.getString("secret", ""),
                dev = pr.getString("deviceId", "");
        if (url.isEmpty() || secret.isEmpty() || dev.isEmpty()) return;
        boolean es = "es".equals(pr.getString("lang", "en"));

        Calendar now = Calendar.getInstance();
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now.getTime());
        int weekday = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7;   // Monday=0 .. Sunday=6

        JSONObject sch = obj(url, secret, dev, "schedule");
        JSONArray hol = arr(url, secret, dev, "holidays_off");
        JSONObject once = obj(url, secret, dev, "lunch_once");
        JSONObject shift = obj(url, secret, dev, "close_today");
        JSONObject routines = obj(url, secret, dev, "routines");
        JSONObject status = obj(url, secret, dev, "status");

        boolean offToday = false;
        if (hol != null) for (int i = 0; i < hol.length(); i++)
            if (today.equals(hol.optString(i))) offToday = true;

        // Weekly work schedule (+ recurring lunch)
        if (sch != null && sch.optBoolean("enabled", false) && dayOk(sch.optJSONArray("days"), weekday)) {
            if (offToday) {
                at(ctx, DAY_OFF, sch.optString("open"), t(es,
                        "Day off today - DeskTime won't open",
                        "Hoy es tu día libre - DeskTime no abrirá"));
            } else {
                at(ctx, OPEN, sch.optString("open"), t(es,
                        "DeskTime opens in 5 minutes", "DeskTime abre en 5 minutos"));
                at(ctx, CLOSE, sch.optString("close"), t(es,
                        "DeskTime closes in 5 minutes", "DeskTime cierra en 5 minutos"));
                if (sch.optBoolean("lunch_enabled", false)) {
                    at(ctx, LUNCH_START, sch.optString("lunch_start"), t(es,
                            "Lunch in 5 minutes - DeskTime will close",
                            "Almuerzo en 5 minutos - DeskTime se cerrará"));
                    at(ctx, LUNCH_END, sch.optString("lunch_end"), t(es,
                            "DeskTime reopens in 5 minutes (end of lunch)",
                            "DeskTime reabre en 5 minutos (fin del almuerzo)"));
                }
            }
        }

        // "Lunch today" set for a specific time
        if (once != null && today.equals(once.optString("date"))) {
            at(ctx, ONCE_CLOSE, once.optString("close"), t(es,
                    "Lunch in 5 minutes - DeskTime will close",
                    "Almuerzo en 5 minutos - DeskTime se cerrará"));
            at(ctx, ONCE_OPEN, once.optString("open"), t(es,
                    "DeskTime reopens in 5 minutes (end of lunch)",
                    "DeskTime reabre en 5 minutos (fin del almuerzo)"));
        }

        // "Close at end of shift" for today
        if (shift != null && today.equals(shift.optString("date"))) {
            at(ctx, AlarmScheduler.SHIFT_SOON, shift.optString("time"), t(es,
                    "DeskTime closes in 5 minutes (end of shift)",
                    "DeskTime cierra en 5 minutos (fin de turno)"));
        }

        // A running timer, e.g. "Take lunch now" (same codes as the buttons use)
        if (status != null) {
            long ends = status.optLong("timer_ends_at", 0) * 1000L;
            if (ends > System.currentTimeMillis()) {
                boolean reopen = "open".equals(status.optString("timer_action"));
                AlarmScheduler.schedule(ctx,
                        reopen ? AlarmScheduler.LUNCH_SOON : AlarmScheduler.SHIFT_SOON,
                        ends - LEAD,
                        reopen ? t(es, "DeskTime reopens in 5 minutes", "DeskTime reabre en 5 minutos")
                               : t(es, "DeskTime closes in 5 minutes", "DeskTime cierra en 5 minutos"));
            }
        }

        // Routines
        if (routines != null) {
            List<String> keys = new ArrayList<>();
            Iterator<String> it = routines.keys();
            while (it.hasNext()) keys.add(it.next());
            Collections.sort(keys);
            int idx = 0;
            for (String k : keys) {
                if (idx >= RANGE_END - ROUTINE_BASE) break;
                JSONObject r = routines.optJSONObject(k);
                if (r == null || !r.optBoolean("enabled", true)) continue;
                if (!dayOk(r.optJSONArray("days"), weekday)) continue;
                String what = routineLabel(r.optString("type"), es);
                at(ctx, ROUTINE_BASE + idx, r.optString("time"),
                        t(es, "In 5 minutes: ", "En 5 minutos: ") + what);
                idx++;
            }
        }
    }

    // ---- helpers ----

    private static void at(Context ctx, int code, String hhmm, String text) {
        long ms = todayAt(hhmm);
        if (ms > 0) AlarmScheduler.schedule(ctx, code, ms - LEAD, text);
    }

    private static long todayAt(String hhmm) {
        try {
            String[] p = hhmm.split(":");
            Calendar c = Calendar.getInstance();
            c.set(Calendar.HOUR_OF_DAY, Integer.parseInt(p[0].trim()));
            c.set(Calendar.MINUTE, Integer.parseInt(p[1].trim()));
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            return c.getTimeInMillis();
        } catch (Exception e) {
            return 0;
        }
    }

    private static boolean dayOk(JSONArray days, int weekday) {
        if (days == null || days.length() == 0) return true;   // no days = every day
        for (int i = 0; i < days.length(); i++) if (days.optInt(i, -1) == weekday) return true;
        return false;
    }

    private static String routineLabel(String type, boolean es) {
        switch (type) {
            case "desktime_open":  return es ? "abrir DeskTime" : "open DeskTime";
            case "desktime_close": return es ? "cerrar DeskTime" : "close DeskTime";
            case "shutdown":       return es ? "apagar la PC" : "shut down the PC";
            default:               return type;
        }
    }

    private static String t(boolean es, String en, String sp) { return es ? sp : en; }

    private static String raw(String url, String secret, String dev, String path) {
        String r = Net.get(Net.fbUrl(url, "devices/" + dev + "/" + path, secret));
        return (r == null || r.equals("null")) ? null : r;
    }

    private static JSONObject obj(String url, String secret, String dev, String path) {
        try { String r = raw(url, secret, dev, path); return r == null ? null : new JSONObject(r); }
        catch (Exception e) { return null; }
    }

    private static JSONArray arr(String url, String secret, String dev, String path) {
        try { String r = raw(url, secret, dev, path); return r == null ? null : new JSONArray(r); }
        catch (Exception e) { return null; }
    }
}
