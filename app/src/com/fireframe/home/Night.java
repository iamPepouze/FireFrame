package com.fireframe.home;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Set;

// Night mode's rules: Off, Manual (on and off with the moon button) or Schedule (on between Night from and Night
// until, also across midnight; the end hour is day), and the Moon override. One per process (FireFrameApp.night).
// Plain Java, so test.sh can check it: the stored values, the Settings and the local calendar come in as ports.
//
// A Moon override is stored with the moment the night or day stretch it was pressed in ends, and is honoured until
// then, even if nothing ran in between or the app restarted. Past that it is ignored, not deleted: reading the state
// never writes. A change of Night mode, Night from or Night until deletes it; Night strength and Also in other apps
// keep it. Callers only draw what state() says. Call it from the main thread only.
final class Night {
    static final float[] ALPHAS = {0.28f, 0.42f, 0.58f}; // the veil for light, medium and strong
    static final int VEIL_COLOR = 0xFF140A02; // a warm dark, for both veils

    static final String MANUAL_ON = "night_on"; // Manual mode's on/off: "true" or "false"
    // The Moon override: "on@<end>" or "off@<end>", end in wall-clock milliseconds. Older versions stored "on1",
    // "off0" and the like, which read as no override.
    static final String OVERRIDE = "night_ov";
    private static final long MAX_STRETCH = 24 * 60 * 60 * 1000L; // longer: stored while the clock was wrong

    // The local calendar at a wall-clock time, in the TV's time zone as it is now.
    interface Clock { Calendar at(long millis); }

    interface Listener { void changed(); } // the state may have changed: a moon press or a night Setting change

    // What Night mode shows now.
    static final class State {
        final boolean active; // the veil is on
        final float alpha; // the veil's alpha for the chosen strength, 0 when not active
        final boolean moonShown, moonFilled; // the moon button: shown unless Night mode is off, filled while active
        final boolean otherApps; // Also in other apps: the veil goes over every app instead of the home screen

        State(boolean active, float alpha, boolean moonShown, boolean otherApps) {
            this.active = active;
            this.alpha = alpha;
            this.moonShown = moonShown;
            this.moonFilled = active;
            this.otherApps = otherApps;
        }

        float screenAlpha() { return otherApps ? 0f : alpha; } // the home screen's own veil

        float otherAppsAlpha() { return otherApps ? alpha : 0f; } // the veil over every app, the accessibility service's
    }

    private final Store store;
    private final Options options;
    private final Clock clock;
    private final List<Listener> listeners = new ArrayList<>();

    Night(Store store, Options options, Clock clock) {
        this.store = store;
        this.options = options;
        this.clock = clock;
    }

    void listen(Listener l) { if (!listeners.contains(l)) listeners.add(l); }

    void unlisten(Listener l) { listeners.remove(l); }

    // True if the hour (0-23) is in the night that runs from `from` to `until`, also across midnight (22 to 6).
    static boolean inWindow(int hour, int from, int until) {
        return from > until ? (hour >= from || hour < until) : (hour >= from && hour < until);
    }

    State state(long now) {
        String mode = options.get(Options.NIGHT);
        boolean active;
        if (mode.equals("off")) active = false;
        else if (mode.equals("manual")) active = "true".equals(store.get(MANUAL_ON));
        else {
            Boolean ov = override(now);
            active = ov != null ? ov : scheduled(now);
        }
        float alpha = active ? ALPHAS[Options.find(Options.NIGHT_STRENGTH).values.indexOf(options.get(Options.NIGHT_STRENGTH))] : 0f;
        return new State(active, alpha, !mode.equals("off"), "on".equals(options.get(Options.NIGHT_ALL)));
    }

    // A moon press. Manual: on or off. Schedule: against what the schedule says now, until the current stretch ends,
    // or back to the schedule if an override was on. Returns the new state, for the "Night mode on/off" caption.
    State toggle(long now) {
        String mode = options.get(Options.NIGHT);
        if (mode.equals("off")) return state(now);
        boolean target = !state(now).active;
        if (mode.equals("manual")) store.put(MANUAL_ON, String.valueOf(target));
        else if (target == scheduled(now)) store.remove(OVERRIDE);
        else store.put(OVERRIDE, (target ? "on@" : "off@") + stretchEnd(now));
        tell();
        return state(now);
    }

    // Settings changed, with these effects (Options.set): a change of the schedule ends the Moon override.
    void settingsChanged(Set<Options.Effect> e) {
        if (e.contains(Options.Effect.NIGHT_SCHEDULE)) store.remove(OVERRIDE);
        if (e.contains(Options.Effect.NIGHT)) tell();
    }

    private void tell() {
        for (Listener l : new ArrayList<>(listeners)) l.changed();
    }

    private int from() { return Integer.parseInt(options.get(Options.NIGHT_FROM)); }

    private int until() { return Integer.parseInt(options.get(Options.NIGHT_UNTIL)); }

    private boolean scheduled(long now) {
        return inWindow(clock.at(now).get(Calendar.HOUR_OF_DAY), from(), until());
    }

    // The Moon override in force at now: true for on, false for off, null when there is none.
    private Boolean override(long now) {
        String v = store.get(OVERRIDE);
        if (v == null) return null;
        int at = v.indexOf('@');
        if (at < 0) return null;
        String side = v.substring(0, at);
        if (!side.equals("on") && !side.equals("off")) return null;
        long end;
        try { end = Long.parseLong(v.substring(at + 1)); } catch (NumberFormatException e) { return null; }
        if (now >= end || end - now > MAX_STRETCH) return null;
        return side.equals("on");
    }

    // When the night or day stretch now is in ends: the next Night until if it is night, else the next Night from.
    private long stretchEnd(long now) {
        int hour = scheduled(now) ? until() : from();
        Calendar c = clock.at(now);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now) {
            c.add(Calendar.DAY_OF_MONTH, 1);
            c.set(Calendar.HOUR_OF_DAY, hour);
        }
        return c.getTimeInMillis();
    }
}
