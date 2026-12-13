package com.fireframe.home;

import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;

// The look of the home screen: Night mode as Night says it is, the glass tint, the clock size and the date line.
final class Look {
    final HomeScreen s;

    Look(HomeScreen s) { this.s = s; }

    static final int[] GLASS_TINTS = {0x1A000000, 0x2E000000, 0x66000000}; // light, normal, dark

    int clockSize;
    float nightShown = -1;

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

    // A moon press: Night says what it is now, this draws it and says so.
    void toggleNight() {
        Night.State n = s.night.toggle(System.currentTimeMillis());
        drawNight(n);
        s.showCaption(L.t(n.active ? "Night mode on" : "Night mode off"));
    }

    // Shows or hides the moon button and fades the night veil in or out, as Night says it is now.
    void applyNight() {
        drawNight(s.night.state(System.currentTimeMillis()));
    }

    private void drawNight(Night.State n) {
        int vis = n.moonShown ? View.VISIBLE : View.GONE;
        if (s.moonBtn.getVisibility() != vis) {
            s.moonBtn.setVisibility(vis);
            s.fixTopFocus();
        }
        ((HudIcon) ((FrameLayout) s.moonBtn).getChildAt(0)).setFilled(n.moonFilled);
        // "Also in other apps": the accessibility service's veil dims everything, so this screen's own steps aside.
        float target = n.screenAlpha();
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
