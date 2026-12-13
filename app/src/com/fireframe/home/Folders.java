package com.fireframe.home;

import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Folders on the dock: their tiles, their grids, and the moves that put apps in and out of them. The Folders
// themselves are kept by the Dock; this is how they look and what the remote does with them.
final class Folders {
    final HomeScreen s;

    Folders(HomeScreen s) { this.s = s; }

    // A folder on the dock: a rounded square with the first four apps in it, and the folder's name.
    View folderTile(final String token, int w, int h) {
        FrameLayout t = s.focusTile(32, 1.04f);
        LinearLayout col = new LinearLayout(s.ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        FrameLayout box = new FrameLayout(s.ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x33FFFFFF);
        bg.setCornerRadius(s.px(20));
        box.setBackground(bg);
        // The first four apps, as small as the grid needs: a lone app gets the whole box.
        List<String> shownApps = s.dock.shownMembers(token);
        if (shownApps.size() > 4) shownApps = shownApps.subList(0, 4);
        int mini = shownApps.size() <= 1 ? 52 : 30;
        GridLayout minis = new GridLayout(s.ctx);
        minis.setColumnCount(shownApps.size() <= 1 ? 1 : 2);
        for (String p : shownApps) {
            ImageView icon = new ImageView(s.ctx);
            String logo = s.colorIcons() ? null : HomeScreen.LOGOS.get(p);
            if (logo != null) {
                icon.setImageBitmap(s.logo(logo));
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            } else {
                try { icon.setImageDrawable(s.pm.getApplicationIcon(p)); } catch (PackageManager.NameNotFoundException e) { continue; }
                if (s.colorIcons()) {
                    icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                } else {
                    icon.setColorFilter(s.grey());
                    icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    s.rounded(icon, 8);
                }
            }
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = s.px(mini);
            lp.height = s.px(mini);
            lp.setMargins(s.px(4), s.px(4), s.px(4), s.px(4));
            minis.addView(icon, lp);
        }
        box.addView(minis, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        col.addView(box, new LinearLayout.LayoutParams(s.px(82), s.px(82)));
        TextView name = new TextView(s.ctx);
        s.style(name, 32, s.medium);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setText(folderName(token));
        name.setGravity(Gravity.CENTER);
        name.setMaxWidth(s.px(w - 36));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, -2);
        nlp.topMargin = s.px(22);
        col.addView(name, nlp);
        t.addView(col, new FrameLayout.LayoutParams(-1, -1));
        if (s.look.labelsOnFocus()) {
            t.setTag(s.new Reveal(name, box));
        } else if (s.look.labelsNever()) {
            name.setVisibility(View.GONE);
            box.setScaleX(HomeScreen.HIDDEN_LABEL_SCALE);
            box.setScaleY(HomeScreen.HIDDEN_LABEL_SCALE);
        }
        t.setOnClickListener(v -> openFolder(token, v));
        t.setOnLongClickListener(v -> { s.move.startMove(v); return true; });
        t.setOnKeyListener((v, k, e) -> {
            if (k != KeyEvent.KEYCODE_MENU) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) s.move.startMove(v);
            return true;
        });
        return t;
    }

    // The name the user gave the folder, else "Folder N" in the user's language.
    String folderName(String token) {
        String name = s.dock.name(token);
        return name != null ? name : L.t("Folder") + " " + token.substring(Dock.FOLDER_PREFIX.length());
    }

    // A new folder with this app in it, in the app's place on the dock.
    void createFolder(String p) {
        showAddedTo(s.dock.createFolder(p));
    }

    // Two apps into a new folder, in the first one's place.
    String merge(String first, String second) {
        return showAddedTo(s.dock.merge(first, second));
    }

    // Choosing apps for a folder: a grid of the apps that aren't in it yet.
    void openPicker(String token, View anchor) {
        Map<String, String> all = s.installed(), others = new LinkedHashMap<>();
        List<String> inside = s.dock.shownMembers(token);
        for (Map.Entry<String, String> a : all.entrySet()) if (!inside.contains(a.getKey())) others.put(a.getKey(), a.getValue());
        s.showGrid(L.t("Add apps"), L.t("Press OK on an app to put it in this folder"), others, HomeScreen.PICK, token, anchor);
    }

    // Choosing apps for the dock itself, from the plus on an empty dock: the same kind of screen as for a folder.
    void openDockPicker(View anchor) {
        Map<String, String> all = s.installed(), others = new LinkedHashMap<>();
        for (Map.Entry<String, String> a : all.entrySet()) if (!s.drawn.contains(a.getKey())) others.put(a.getKey(), a.getValue());
        s.showGrid(L.t("Add apps"), L.t("Press OK on an app to add it to Home"), others, HomeScreen.PICK, null, anchor);
    }

    // Puts an app on the dock and picks its tile up, so it can be put where it belongs straight away.
    void addToDockAndMove(String p) {
        s.dock.addToDock(p);
        s.buildDock();
        while (!s.layers.isEmpty()) s.closeLayer();
        int at = s.drawn.indexOf(p);
        if (at >= 0 && at < s.dockRow.getChildCount()) {
            View added = s.dockRow.getChildAt(at);
            added.requestFocus();
            s.move.startMove(added);
        }
    }

    void pickApp(String p, String token) {
        if (HomeScreen.HIDDEN_TOKEN.equals(token)) { // a hidden app comes back to its place
            s.dock.show(p);
            s.closeLayer(); // the list of hidden apps
            s.buildDock();
            for (Runnable r : s.settings.pageRedraws) r.run(); // the count on the settings page below
            s.showCaption(L.t("Shown again"));
            return;
        }
        if (token == null) { // for the dock
            addToDockAndMove(p);
            return;
        }
        s.closeLayer(); // the picker
        boolean folderOpen = !s.layers.isEmpty(); // the folder's own view is still beneath: show it again, with the new app
        if (folderOpen) s.closeLayer();
        addToFolder(p, token);
        int at = s.drawn.indexOf(token);
        if (folderOpen && at >= 0 && s.dockRow.getChildCount() > at) openFolder(token, s.dockRow.getChildAt(at));
    }

    void addToFolder(String p, String token) {
        s.dock.addToFolder(p, token);
        showAddedTo(token);
    }

    // After an app went into the folder: the dock is drawn again and says where it went.
    private String showAddedTo(String token) {
        s.buildDock();
        s.showCaption(String.format(L.t("Added to %s"), folderName(token)));
        return token;
    }

    // Puts an app from an open folder back on the dock, next to the folder, and reopens the folder.
    void takeOut(String p, String token) {
        s.dock.takeOut(p, token);
        s.closeLayer(); // the folder
        s.buildDock();
        int where = s.drawn.indexOf(token);
        if (where >= 0 && s.dockRow.getChildCount() > where) openFolder(token, s.dockRow.getChildAt(where));
    }

    void renameFolder(View anchor, final String token) {
        s.settings.openTextEntry(anchor, L.t("Folder name"), folderName(token), (text, status, close) -> {
            if (!text.isEmpty()) s.dock.rename(token, text);
            close.run();
            s.buildDock();
        });
    }

    // The apps go back on the dock where the folder was.
    void deleteFolder(String token) {
        int at = s.drawn.indexOf(token);
        if (at < 0) return;
        s.dock.deleteFolder(token);
        s.buildDock();
        s.focusDock(at);
    }

    void openFolder(String token, View anchor) {
        Map<String, String> all = s.installed(), mine = new LinkedHashMap<>();
        for (String p : s.dock.shownMembers(token)) if (all.containsKey(p)) mine.put(p, all.get(p));
        s.showGrid(folderName(token), L.t("Hold OK or press Menu to take an app out of the folder"), mine, HomeScreen.FOLDER, token, anchor);
    }
}
