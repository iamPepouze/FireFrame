package com.fireframe.home;

import java.util.ArrayList;

// The Crash guard. If FireFrame crashes again and again, it stops Covering the Amazon home screen for an
// hour, so the TV goes back to Amazon's home screen instead of a broken launcher. Opening FireFrame from the
// app list, or updating it, ends the guard at once. Plain Java, so test.sh checks it; times are passed in.
final class CrashGuard {
    private static final String CRASHES_KEY = "crashes";  // the last few crash times, comma separated
    private static final String END_KEY = "safe_until";   // the guard is on until this time
    private static final long GUARD_MS = 60 * 60 * 1000;  // how long the guard stays on
    private static final long WINDOW_MS = 5 * 60 * 1000;  // CRASH_LIMIT crashes in this long turn it on
    private static final int CRASH_LIMIT = 3;
    private static final int CRASHES_KEPT = 5;
    private static final long NONE = -1;                  // parse's answer for a value that isn't a time

    private final Store store;

    CrashGuard(Store store) {
        this.store = store;
    }

    // FireFrame is crashing. Remembers the time and turns the guard on after CRASH_LIMIT crashes within
    // WINDOW_MS. Crash times after now (the clock went backwards) are dropped.
    void crashed(long now) {
        ArrayList<Long> times = new ArrayList<>();
        String saved = store.get(CRASHES_KEY);
        for (String s : saved == null ? new String[0] : saved.split(",")) {
            long t = parse(s);
            if (t != NONE && t <= now) times.add(t);
        }
        times.add(now);
        while (times.size() > CRASHES_KEPT) times.remove(0);

        StringBuilder text = new StringBuilder();
        int recent = 0;
        for (long t : times) {
            if (text.length() > 0) text.append(',');
            text.append(t);
            if (now - t <= WINDOW_MS) recent++;
        }
        // The end time first: if the process dies between the two writes, the guard is still on.
        if (recent >= CRASH_LIMIT) store.put(END_KEY, String.valueOf(now + GUARD_MS));
        store.put(CRASHES_KEY, text.toString());
    }

    // Whether the guard is on. An end time more than GUARD_MS away means the clock went backwards: off.
    boolean active(long now) {
        long end = parse(store.get(END_KEY));
        return end != NONE && end > now && end - now <= GUARD_MS;
    }

    // The App screen is starting: whether it may open. While the guard is on only a launch from the app list
    // opens it, and that launch ends the guard (the user wants FireFrame back).
    boolean mayOpen(boolean fromAppList, long now) {
        if (!active(now)) return true;
        if (!fromAppList) return false;
        end();
        return true;
    }

    // FireFrame was updated: a new version likely fixes whatever crashed.
    void updated() {
        end();
    }

    private void end() {
        store.remove(CRASHES_KEY);
        store.remove(END_KEY);
    }

    // A saved time, or NONE when it's missing or not a number.
    private static long parse(String s) {
        if (s == null) return NONE;
        try {
            long t = Long.parseLong(s.trim());
            return t < 0 ? NONE : t;
        } catch (NumberFormatException e) {
            return NONE;
        }
    }
}
