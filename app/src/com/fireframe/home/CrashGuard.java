package com.fireframe.home;

import java.util.ArrayList;

// The Crash guard. If FireFrame crashes again and again, it stops Covering the Amazon home screen for an
// hour, so the TV goes back to Amazon's home screen instead of a broken launcher. Opening FireFrame from the
// app list, or updating it, ends the guard at once. Plain Java, so test.sh checks it; times are passed in.
final class CrashGuard {
    static final String CRASHES = "crashes";       // the last few crash times, comma separated
    static final String UNTIL = "safe_until";      // the guard is on until this time
    static final long LENGTH = 60 * 60 * 1000;     // ms the guard stays on
    static final long WINDOW = 5 * 60 * 1000;      // ms in which LIMIT crashes turn it on
    static final int LIMIT = 3;
    static final int KEEP = 5;

    private final Store store;

    CrashGuard(Store store) {
        this.store = store;
    }

    // FireFrame is crashing. Remembers the time and turns the guard on after LIMIT crashes within WINDOW.
    // Crash times after now (the clock went backwards) are dropped.
    void crashed(long now) {
        ArrayList<Long> times = new ArrayList<>();
        String saved = store.get(CRASHES);
        for (String s : saved == null ? new String[0] : saved.split(",")) {
            try {
                long t = Long.parseLong(s.trim());
                if (t <= now) times.add(t);
            } catch (NumberFormatException ignored) {}
        }
        times.add(now);
        while (times.size() > KEEP) times.remove(0);

        StringBuilder text = new StringBuilder();
        int recent = 0;
        for (long t : times) {
            if (text.length() > 0) text.append(',');
            text.append(t);
            if (now - t <= WINDOW) recent++;
        }
        // The end time first: if the process dies between the two writes, the guard is still on.
        if (recent >= LIMIT) store.put(UNTIL, String.valueOf(now + LENGTH));
        store.put(CRASHES, text.toString());
    }

    // Whether the guard is on. An end time more than LENGTH away means the clock went backwards: off.
    boolean active(long now) {
        String saved = store.get(UNTIL);
        if (saved == null) return false;
        long until;
        try {
            until = Long.parseLong(saved.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        return until > now && until - now <= LENGTH;
    }

    // The App screen is starting: whether it may open. While the guard is on only a launch from the app list
    // opens it, and that launch ends the guard (the user wants FireFrame back).
    boolean opened(boolean fromAppList, long now) {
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
        store.remove(CRASHES);
        store.remove(UNTIL);
    }
}
