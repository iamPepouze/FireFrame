package com.fireframe.home;

import java.util.Calendar;
import java.util.TimeZone;

import static com.fireframe.home.Tests.check;

// Checks for Night mode: Off, Manual, the Schedule and its Moon override, on an in-memory store and a UTC clock.
final class NightTests {
    private NightTests() {}

    static final long MIN = 60 * 1000L, HOUR = 60 * MIN, DAY = 24 * HOUR;
    static final long MONDAY = 1_767_571_200_000L; // 2026-01-05 00:00 UTC

    static final Night.Clock UTC = at -> {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.setTimeInMillis(at);
        return c;
    };

    // Day 0 is Monday; at(1, 2, 30) is Tuesday 02:30.
    static long at(int day, int hour, int minute) { return MONDAY + day * DAY + hour * HOUR + minute * MIN; }

    static long at(int day, int hour) { return at(day, hour, 0); }

    // A store that counts its writes.
    static final class CountingStore implements Store {
        final MemoryStore inner = new MemoryStore();
        int writes;

        @Override public String get(String key) { return inner.get(key); }
        @Override public void put(String key, String value) { writes++; inner.put(key, value); }
        @Override public void remove(String key) { writes++; inner.remove(key); }
    }

    static CountingStore store;
    static Options options;
    static int told;

    // A fresh Night on a fresh store, with the given Settings ("night", "schedule", ...).
    static Night night(String... keysAndValues) {
        store = new CountingStore();
        options = new Options(store);
        for (int i = 0; i < keysAndValues.length; i += 2) options.set(keysAndValues[i], keysAndValues[i + 1]);
        told = 0;
        Night n = new Night(store, options, UTC);
        n.listen(() -> told++);
        return n;
    }

    static boolean active(Night n, long now) { return n.state(now).active; }

    static void run() {
        window();
        offAndManual();
        schedule();
        cancel();
        oldValues();
        readOnly();
        listeners();
    }

    // The hour window, through Night's interface.
    static void window() {
        Night n = night("night", "schedule");
        check("23:00 is night from 22 to 6", active(n, at(0, 23)));
        check("0:00 and 3:00 are night from 22 to 6", active(n, at(1, 0)) && active(n, at(1, 3)));
        check("22:00 is the first night hour", active(n, at(0, 22)));
        check("6:00 is already day", !active(n, at(1, 6)));
        check("noon and 21:59 are day", !active(n, at(0, 12)) && !active(n, at(0, 21, 59)));
        n = night("night", "schedule", "night_from", "20", "night_until", "8");
        check("the other choices: 20 to 8",
                active(n, at(0, 20)) && active(n, at(1, 7, 59)) && !active(n, at(1, 8)) && !active(n, at(0, 19, 59)));
        int hours = 0;
        n = night("night", "schedule");
        for (int h = 0; h < 24; h++) if (active(n, at(0, h))) hours++;
        check("exactly 8 night hours from 22 to 6", hours == 8);
        check("a window inside one day", Night.inWindow(13, 12, 14) && !Night.inWindow(14, 12, 14) && !Night.inWindow(11, 12, 14));
    }

    static void offAndManual() {
        Night n = night();
        Night.State s = n.state(at(0, 23));
        check("off: not active, no veil, no moon", !s.active && s.alpha == 0 && !s.moonShown && !s.moonFilled);
        n.toggle(at(0, 23));
        check("off: a toggle changes nothing", !n.state(at(0, 23)).active);

        n = night("night", "manual");
        s = n.state(at(0, 12));
        check("manual starts off, the moon shown and empty", !s.active && s.alpha == 0 && s.moonShown && !s.moonFilled);
        s = n.toggle(at(0, 12));
        check("manual toggle turns it on and returns the new state", s.active && s.moonFilled && s.alpha == 0.42f);
        check("manual stays on, at any hour", active(n, at(3, 3)) && active(n, at(3, 15)));
        options.set(Options.NIGHT_STRENGTH, "light");
        check("light strength", n.state(at(0, 12)).alpha == 0.28f);
        options.set(Options.NIGHT_STRENGTH, "strong");
        check("strong strength", n.state(at(0, 12)).alpha == 0.58f);
        s = n.toggle(at(0, 12));
        check("manual toggle turns it off again", !s.active && !s.moonFilled && s.alpha == 0 && s.moonShown);

        n = night("night", "manual");
        store.put("night_on", "true"); // a value from SharedPreferences' boolean, as PrefsStore reads it
        check("an older version's manual on is read", active(n, at(0, 12)));

        n = night("night", "manual", "night_all", "on");
        n.toggle(at(0, 12));
        s = n.state(at(0, 12));
        check("also in other apps: the veil goes over other apps, not this screen",
                s.otherAppsAlpha() == 0.42f && s.screenAlpha() == 0);
        n = night("night", "manual");
        n.toggle(at(0, 12));
        s = n.state(at(0, 12));
        check("only on the home screen: its own veil, none over other apps", s.screenAlpha() == 0.42f && s.otherAppsAlpha() == 0);
    }

    static void schedule() {
        Night n = night("night", "schedule");
        Night.State s = n.state(at(0, 23));
        check("schedule: the moon is shown and filled at night", s.active && s.moonShown && s.moonFilled && s.alpha == 0.42f);
        s = n.state(at(0, 12));
        check("schedule: shown and empty by day", !s.active && s.moonShown && !s.moonFilled && s.alpha == 0);

        n = night("night", "schedule");
        check("toggle at 23:00 turns it off", !n.toggle(at(0, 23)).active);
        check("still off at 02:00", !active(n, at(1, 2)));
        check("still off at 05:59", !active(n, at(1, 5, 59)));
        check("at 06:00 the schedule again: day", !active(n, at(1, 6)));
        check("at 22:00 that evening active again", active(n, at(1, 22)));

        n = night("night", "schedule");
        n.toggle(at(0, 23));
        check("toggle at 23:00, nothing until 22:30 the next day: active", active(n, at(1, 22, 30)));
        check("and after a restart (a new Night on the same store)", new Night(store, options, UTC).state(at(1, 22, 30)).active);
        check("a restart keeps the override within its stretch", !new Night(store, options, UTC).state(at(1, 2)).active);

        n = night("night", "schedule");
        check("toggle by day at 15:00 turns it on", n.toggle(at(0, 15)).active);
        check("on at 21:59", active(n, at(0, 21, 59)));
        check("at 22:00 active per the schedule", active(n, at(0, 22)));
        check("still active the next morning until 05:59", active(n, at(1, 5, 59)));
        check("not after 06:00", !active(n, at(1, 6)));

        n = night("night", "schedule");
        n.toggle(at(0, 23));
        check("a second toggle goes back to the schedule", n.toggle(at(0, 23, 30)).active && active(n, at(1, 2)));

        n = night("night", "schedule");
        n.toggle(at(0, 23));
        store.put("night_ov", "off@" + (at(0, 23) + 3 * DAY)); // stored while the clock was days behind
        check("an override ending more than a day ahead is ignored", active(n, at(0, 23)));
    }

    static void cancel() {
        for (String[] change : new String[][] {{"night", "manual"}, {"night_from", "21"}, {"night_until", "7"}}) {
            Night n = night("night", "schedule");
            n.toggle(at(0, 23));
            n.settingsChanged(options.set(change[0], change[1]));
            if (!change[0].equals("night")) check("changing " + change[0] + " cancels the override", active(n, at(0, 23)));
            options.set(Options.NIGHT, "schedule");
            check("changing " + change[0] + " cancels the override, also after going back to schedule", active(n, at(0, 23)));
        }
        for (String[] change : new String[][] {{"night_strength", "strong"}, {"night_all", "on"}}) {
            Night n = night("night", "schedule");
            n.toggle(at(0, 23));
            n.settingsChanged(options.set(change[0], change[1]));
            check("changing " + change[0] + " keeps the override", !active(n, at(0, 23)));
        }
        Night n = night("night", "schedule");
        n.toggle(at(0, 23));
        n.settingsChanged(options.set(Options.CLOCK_SIZE, "large"));
        check("another Setting keeps the override", !active(n, at(0, 23)));
    }

    static void oldValues() {
        for (String old : new String[] {"on1", "off0", "on0", "off1", "rubbish", "on@", "off@x"}) {
            Night n = night("night", "schedule");
            store.put("night_ov", old);
            check("the old value " + old + " reads as no override", active(n, at(0, 23)) && !active(n, at(0, 12)));
        }
    }

    static void readOnly() {
        Night n = night("night", "schedule");
        n.toggle(at(0, 23));
        int before = store.writes;
        for (int h = 0; h < 48; h++) n.state(at(0, h));
        check("state() makes no Store writes, also past an override's end", store.writes == before);
        store.put("night_ov", "on1");
        before = store.writes;
        n.state(at(0, 12));
        check("state() makes no Store writes on an old value", store.writes == before);
    }

    static void listeners() {
        Night n = night("night", "schedule");
        n.toggle(at(0, 23));
        check("a moon press notifies", told == 1);
        n.settingsChanged(options.set(Options.NIGHT_STRENGTH, "strong"));
        check("a night Setting change notifies", told == 2);
        n.settingsChanged(options.set(Options.CLOCK_SIZE, "large"));
        check("another Setting doesn't", told == 2);
        n.state(at(0, 23));
        n.state(at(1, 12));
        check("state() doesn't notify", told == 2);
        Night.Listener l = () -> told += 100;
        n.listen(l);
        n.unlisten(l);
        n.toggle(at(0, 23));
        check("an unlistened listener isn't told", told == 3);
    }
}
