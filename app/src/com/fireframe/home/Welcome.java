package com.fireframe.home;

import android.content.pm.PackageInfo;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

// The setup guide: one screen per feature that says what it does, what it costs and what the default is,
// then lets you choose. It opens by itself on a fresh install, and from Settings > Setup guide. Back leaves it;
// what was chosen stays. Every choice is a normal setting, so it can be changed later. The screens are in SetupGuide.
final class Welcome {
    final HomeScreen s;
    FrameLayout layer, content;
    int index;

    Welcome(HomeScreen s) { this.s = s; }

    // A fresh install (not an update) shows the guide once.
    void startIfFresh() {
        if (!s.host.isAppScreen() || !s.layers.isEmpty() || !s.prefs.getString("welcome", "").isEmpty()) return;
        try {
            PackageInfo p = s.pm.getPackageInfo(s.ctx.getPackageName(), 0);
            if (p.firstInstallTime != p.lastUpdateTime) {
                s.prefs.edit().putString("welcome", "updated").apply();
                return;
            }
        } catch (Exception e) {
            return;
        }
        start();
    }

    void start() {
        if (!s.host.isAppScreen()) return;
        s.prefs.edit().putString("welcome", "shown").apply(); // however it ends, it doesn't come back by itself
        layer = new FrameLayout(s.ctx);
        layer.addView(new GlassView(s, 0, 0xE6000000), new FrameLayout.LayoutParams(-1, -1));
        content = new FrameLayout(s.ctx);
        layer.addView(content, new FrameLayout.LayoutParams(-1, -1));
        s.openLayer(layer, null, null);
        index = 0;
        show();
    }

    void show() {
        content.removeAllViews();
        final SetupGuide.Step st = SetupGuide.STEPS.get(index);
        TextView title = new TextView(s.ctx), count = new TextView(s.ctx), text = new TextView(s.ctx), hint = new TextView(s.ctx);
        s.style(title, 56, s.semibold);
        s.style(count, 26, s.medium);
        s.style(text, 32, s.medium);
        s.style(hint, 24, s.medium);
        count.setAlpha(0.6f);
        text.setAlpha(0.85f);
        text.setLineSpacing(0, 1.2f);
        hint.setAlpha(0.55f);
        title.setText(L.t(st.title));
        count.setText((index + 1) + " / " + SetupGuide.STEPS.size());
        String body = L.t(st.text);
        text.setText(body.contains("%s") ? String.format(body, ip()) : body);
        hint.setText(L.t("OK Choose  ·  Back Leave the guide"));
        content.addView(title, s.at(140, 90, -2, -2));
        content.addView(count, s.at(1640, 108, -2, -2));
        content.addView(text, s.at(140, 230, 1240, -2));
        content.addView(hint, s.at(140, 960, -2, -2));

        LinearLayout row = new LinearLayout(s.ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String current = st.key != null ? s.options.get(st.key) : st.values.get(0);
        if (st == SetupGuide.WEATHER && "on".equals(s.options.get(Options.WEATHER))) current = "next"; // already set up: OK keeps it
        View focus = null;
        for (int i = 0; i < st.values.size(); i++) {
            final String value = st.values.get(i);
            FrameLayout tile = s.focusTile(28, 1.04f);
            TextView label = new TextView(s.ctx);
            s.style(label, 30, s.medium);
            label.setText(L.t(st.labels.get(i)));
            label.setGravity(Gravity.CENTER);
            tile.addView(label, new FrameLayout.LayoutParams(-1, -1));
            tile.setOnClickListener(v -> choose(st, value, v));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s.px(360), s.px(100));
            lp.rightMargin = s.px(24);
            row.addView(tile, lp);
            if (focus == null || value.equals(current)) focus = tile;
        }
        content.addView(row, s.at(140, 740, -2, -2));
        if (focus != null) focus.requestFocus();
    }

    void choose(SetupGuide.Step st, String value, View v) {
        if ("skip".equals(value) || "done".equals(value)) {
            s.closeLayer();
            return;
        }
        if ("city".equals(value)) { // stays on this screen: the city box opens over it, then Next
            s.settings.openCityEntry(v);
            return;
        }
        if (st.key != null) s.settings.set(st.key, value);
        else if (st == SetupGuide.WEATHER && "off".equals(value)) s.settings.set(Options.WEATHER, "off");
        index++;
        show();
    }

    // The TV's address on the Wi-Fi, for the command shown on the last screen.
    static String ip() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception e) {
            // no network: the placeholder below tells what to put there
        }
        return "<tv-ip>";
    }
}
