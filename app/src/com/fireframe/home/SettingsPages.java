package com.fireframe.home;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

// FireFrame's own settings: the settings pages, and the screens that type a city or a name.
final class SettingsPages {
    final HomeScreen s;

    SettingsPages(HomeScreen s) { this.s = s; }

    Runnable settingsRefresh; // redraws the open settings screen, if there is one
    final List<Runnable> pageRedraws = new ArrayList<>(); // the settings pages that are open, to redraw together
    String checkStatus, installStatus; // what the Updates rows show after a check or an install; null shows the version

    // ---- FireFrame's own settings ----

    // What an action row does: the value it shows, whether it is shown, and what OK does.
    abstract static class ActionRow {
        String value() { return "›"; }

        boolean shown() { return true; }

        abstract void open(View v);
    }

    final Map<SettingsMenu.Action, ActionRow> actions = new EnumMap<>(SettingsMenu.Action.class);

    {
        actions.put(SettingsMenu.Action.HIDDEN_APPS, new ActionRow() {
            @Override String value() {
                int n = s.hiddenMap().size();
                return n == 0 ? "›" : String.valueOf(n);
            }

            @Override void open(View v) { s.openHidden(v); }
        });
        actions.put(SettingsMenu.Action.SETUP_GUIDE, new ActionRow() {
            @Override void open(View v) { s.welcome.start(); }
        });
        actions.put(SettingsMenu.Action.CHECK_FOR_UPDATES, new ActionRow() {
            @Override String value() { return checkStatus != null ? checkStatus : currentVersion(); }

            @Override void open(View v) {
                checkStatus = L.t("Checking…");
                settingsRefresh.run();
                s.fetcher.checkForUpdates((state, version) -> {
                    checkStatus = state == Fetcher.FAILED ? L.t("Check failed")
                            : state == Fetcher.AVAILABLE ? String.format(L.t("Update available: %s"), version) : L.t("Up to date");
                    settingsRefresh.run();
                });
            }
        });
        actions.put(SettingsMenu.Action.INSTALL_UPDATE, new ActionRow() {
            @Override String value() { return installStatus != null ? installStatus : Updater.available(s.ctx); }

            // Shown as soon as a check finds a newer release, not only on the next open of this page.
            @Override boolean shown() { return Updater.available(s.ctx) != null; }

            @Override void open(View v) {
                installStatus = L.t("Downloading…");
                settingsRefresh.run();
                Updater.install(s.ctx, () -> {
                    installStatus = L.t("Confirm on the TV");
                    settingsRefresh.run();
                }, () -> {
                    installStatus = L.t("Couldn't download");
                    settingsRefresh.run();
                });
            }
        });
    }

    String rowValue(SettingsMenu.Row row) {
        if (row.page != null) return "›";
        if (row.action != null) return actions.get(row.action).value();
        Options.Option o = Options.find(row.key);
        String v = s.options.get(row.key);
        if (o.typedIn()) return v.isEmpty() ? L.t("Not set") : v;
        return L.t(o.label(v));
    }

    // Stores a value and does what the change affects.
    void set(String key, String value) {
        s.changed(s.options.set(key, value));
    }

    void openSettings(View anchor) {
        openSettingsPage(SettingsMenu.SETTINGS, anchor);
    }

    String currentVersion() {
        try { return s.pm.getPackageInfo(s.ctx.getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
    }

    // One page of settings: a list of rows. Some rows open a page of their own.
    void openSettingsPage(final SettingsMenu.Page page, View anchor) {
        FrameLayout layer = new FrameLayout(s.ctx);
        layer.addView(new GlassView(s, 0, 0xA6000000), new FrameLayout.LayoutParams(-1, -1));
        final TextView title = new TextView(s.ctx);
        s.style(title, 48, s.semibold);
        layer.addView(title, s.at(140, 64, -2, -2));

        final List<Runnable> redraw = new ArrayList<>();
        redraw.add(() -> title.setText(L.t(page.title)));
        LinearLayout list = new LinearLayout(s.ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        View first = null;
        for (final SettingsMenu.Row st : page.rows) {
            FrameLayout row = s.focusTile(24, 1.02f);
            final TextView label = new TextView(s.ctx), value = new TextView(s.ctx);
            s.style(label, 30, s.medium);
            s.style(value, 30, s.medium);
            value.setAlpha(0.75f);
            label.setPadding(s.px(32), 0, 0, 0);
            value.setPadding(0, 0, s.px(32), 0);
            row.addView(label, new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.CENTER_VERTICAL));
            row.addView(value, new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT | Gravity.CENTER_VERTICAL));
            redraw.add(() -> {
                label.setText(L.t(st.title()));
                value.setText(rowValue(st));
                if (st.action != null) row.setVisibility(actions.get(st.action).shown() ? View.VISIBLE : View.GONE);
            });
            row.setOnClickListener(v -> {
                if (st.page != null) {
                    openSettingsPage(st.page, v);
                } else if (st.action != null) {
                    actions.get(st.action).open(v);
                } else if (Options.find(st.key).typedIn()) {
                    openCityEntry(v);
                } else {
                    s.changed(s.options.cycle(st.key));
                    for (Runnable r : pageRedraws) r.run();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s.px(1100), s.px(84));
            lp.bottomMargin = s.px(8);
            list.addView(row, lp);
            if (first == null) first = row;
        }
        Runnable all = () -> { for (Runnable r : redraw) r.run(); };
        pageRedraws.add(all);
        all.run();
        settingsRefresh = () -> { for (Runnable r : pageRedraws) r.run(); };

        ScrollView sv = new ScrollView(s.ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        sv.setPadding(s.px(140), s.px(20), s.px(140), s.px(80));
        sv.addView(list);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-1, -1);
        slp.topMargin = s.px(170);
        layer.addView(sv, slp);
        s.openLayer(layer, anchor, first);
    }


    interface Done { void done(String name); }

    // Looks a city up and keeps it for the weather. "" or "off" clears it. done gets the name found,
    // "" when cleared, or null if there was no such city or no connection.
    void setCity(final String city, final Done done) {
        if (city.isEmpty() || city.equalsIgnoreCase("off")) {
            s.prefs.edit().remove(Options.WEATHER_CITY).remove("weather_lat").remove("weather_lon").remove("weather_at").apply();
            s.look.updateDateLine();
            if (done != null) done.done("");
            return;
        }
        new Thread(() -> {
            String[] found = null;
            try { found = Weather.lookup(new NetHttp(), city); } catch (Exception e) { /* offline: found stays null */ }
            final String[] r = found;
            s.post(() -> {
                if (r != null) {
                    // Picking a city is a clear sign you want the weather, so it turns on. The last city's reading
                    // goes, so it isn't shown for the new one.
                    s.prefs.edit().putString(Options.WEATHER_CITY, r[0]).putString("weather_lat", r[1])
                            .putString("weather_lon", r[2]).putString(Options.WEATHER, "on").remove("weather_at").apply();
                    s.fetcher.fetchNow(Fetcher.Source.WEATHER);
                    s.tick.run();
                }
                if (done != null) done.done(r == null ? null : r[0]);
            });
        }).start();
    }

    interface Entry { void submit(String text, TextView status, Runnable close); }

    void openCityEntry(View returnFocus) {
        openTextEntry(returnFocus, L.t("Weather city"), s.options.get(Options.WEATHER_CITY), (text, status, close) -> {
            status.setText(L.t("Looking up…"));
            setCity(text, name -> {
                if (name == null) status.setText(L.t("Couldn't find that city. Check the Wi-Fi and the spelling."));
                else close.run();
            });
        });
    }

    // A screen with a text box. Typing needs the keyboard, which only the app can show: not the overlay in
    // the 5 seconds after Home. entry gets the text on OK; it calls close when it's done.
    void openTextEntry(View returnFocus, String titleText, String initial, final Entry entry) {
        if (!s.host.isAppScreen()) {
            Toast.makeText(s.ctx, L.t("Open FireFrame from the app list to type text."), Toast.LENGTH_LONG).show();
            return;
        }
        final FrameLayout layer = new FrameLayout(s.ctx);
        layer.addView(new GlassView(s, 0, 0xCC000000), new FrameLayout.LayoutParams(-1, -1));
        TextView title = new TextView(s.ctx);
        s.style(title, 48, s.semibold);
        title.setText(titleText);
        layer.addView(title, s.at(140, 64, -2, -2));

        final EditText input = new EditText(s.ctx);
        s.style(input, 40, s.medium);
        input.setSingleLine(true);
        input.setHint(L.t("Type a name and press OK"));
        input.setHintTextColor(0x80FFFFFF);
        input.setText(initial);
        input.setSelection(input.length());
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setPadding(s.px(28), s.px(18), s.px(28), s.px(18));
        GradientDrawable box = new GradientDrawable();
        box.setColor(0x33FFFFFF);
        box.setCornerRadius(s.px(24));
        input.setBackground(box);
        layer.addView(input, s.at(140, 190, 1100, 100));

        final TextView status = new TextView(s.ctx);
        s.style(status, 26, s.medium);
        status.setAlpha(0.75f);
        layer.addView(status, s.at(144, 312, -2, -2));

        final Runnable close = () -> {
            if (!s.layers.isEmpty() && s.layers.get(s.layers.size() - 1) == layer) {
                ((InputMethodManager) s.ctx.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(s.getWindowToken(), 0);
                s.closeLayer();
            }
            if (settingsRefresh != null) settingsRefresh.run();
        };
        input.setOnEditorActionListener((view, action, ev) -> {
            entry.submit(input.getText().toString().trim(), status, close);
            return true;
        });
        s.openLayer(layer, returnFocus, input);
    }
}
