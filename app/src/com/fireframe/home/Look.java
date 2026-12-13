package com.fireframe.home;

import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;

import java.util.Calendar;

// The look of the home screen: night mode, the glass tint, the clock size and the date line.
final class Look {
    final HomeScreen s;

    Look(HomeScreen s) { this.s = s; }

    static final int[] GLASS_TINTS = {0x1A000000, 0x2E000000, 0x66000000}; // light, normal, dark
    static final float[] NIGHT_ALPHAS = {0.28f, 0.42f, 0.58f}; // light, medium, strong

    int clockSize;
    float nightShown = -1;

    // ---- Night mode ----

    boolean labelsOnFocus() { return "focus".equals(s.options.get(Options.LABELS)); }
    boolean labelsNever() { return "never".equals(s.options.get(Options.LABELS)); }

    // The clock's size, and the date and weather line under it, which moves with it.
    void applyClockSize() {
        String clock = s.options.get(Options.CLOCK_SIZE);
        int size = "small".equals(clock) ? 54 : "large".equals(clock) ? 84 : 66;
        if (clockSize == size) return;
        clockSize = size;
        s.clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, s.px(size));
        s.dateLine.setLayoutParams(s.at(142, 74 + size, -2, -2));
    }

    boolean inNightWindow() {
        int from = Integer.parseInt(s.options.get(Options.NIGHT_FROM)), until = Integer.parseInt(s.options.get(Options.NIGHT_UNTIL));
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return NightMath.inWindow(h, from, until);
    }

    // On the schedule, or switched by hand with the moon button.
    boolean nightActive() {
        String mode = s.options.get(Options.NIGHT);
        if (mode.equals("off")) return false;
        if (mode.equals("manual")) return s.prefs.getBoolean("night_on", false);
        boolean in = inNightWindow();
        String ov = s.prefs.getString("night_ov", ""); // "on1": switched on by hand while the schedule said night
        if (!ov.isEmpty()) {
            if (ov.endsWith(in ? "1" : "0")) return ov.startsWith("on"); // still the same stretch of the schedule
            s.prefs.edit().remove("night_ov").apply(); // the schedule has moved on: back to following it
        }
        return in;
    }

    void toggleNight() {
        boolean target = !nightActive();
        if ("manual".equals(s.options.get(Options.NIGHT))) s.prefs.edit().putBoolean("night_on", target).apply();
        else s.prefs.edit().putString("night_ov", (target ? "on" : "off") + (inNightWindow() ? "1" : "0")).apply();
        applyNight();
        s.showCaption(L.t(target ? "Night mode on" : "Night mode off"));
    }

    // The night veil's alpha for the chosen strength, or 0 when night mode is not on.
    float nightAlpha() {
        if (!nightActive()) return 0f;
        return NIGHT_ALPHAS[Options.find(Options.NIGHT_STRENGTH).values.indexOf(s.options.get(Options.NIGHT_STRENGTH))];
    }

    // Shows or hides the moon button and fades the night veil in or out.
    void applyNight() {
        boolean enabled = !"off".equals(s.options.get(Options.NIGHT));
        int vis = enabled ? View.VISIBLE : View.GONE;
        if (s.moonBtn.getVisibility() != vis) {
            s.moonBtn.setVisibility(vis);
            s.fixTopFocus();
        }
        ((HudIcon) ((FrameLayout) s.moonBtn).getChildAt(0)).setFilled(nightActive());
        float target = nightAlpha();
        // "Also in other apps": one window above everything dims all of it, so this screen's own veil steps aside.
        // Only the overlay copy drives that window, since the activity copy sits under it.
        boolean all = "on".equals(s.options.get(Options.NIGHT_ALL));
        s.host.setNightVeil(all ? target : 0f);
        if (all) target = 0f;
        if (target == nightShown) return;
        nightShown = target;
        s.nightScrim.animate().cancel();
        if (s.snap || !s.isShown()) s.nightScrim.setAlpha(target);
        else s.nightScrim.animate().alpha(target).setDuration(500).start();
    }

    void applyGlass() {
        s.glass.setTint(glassTint());
    }

    int glassTint() {
        return GLASS_TINTS[Options.find(Options.GLASS).values.indexOf(s.options.get(Options.GLASS))];
    }

    // The date and the weather under the clock, whichever of them are turned on.
    void updateDateLine() {
        StringBuilder sb = new StringBuilder();
        if ("on".equals(s.options.get(Options.DATE))) {
            String pattern = android.text.format.DateFormat.getBestDateTimePattern(L.locale(), "EEEdMMM");
            sb.append(new java.text.SimpleDateFormat(pattern, L.locale()).format(new java.util.Date()));
        }
        String weather = Weather.line(s.store, s.options, System.currentTimeMillis());
        if (!weather.isEmpty()) {
            if (sb.length() > 0) sb.append("  ·  ");
            sb.append(weather);
        }
        s.dateLine.setText(sb);
        s.dateLine.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
    }
}
