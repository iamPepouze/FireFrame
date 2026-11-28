package com.fireframe.home;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// The Dock: the Full order of Dock entries, the Folders' apps and names, and the Hidden apps. Every change to
// them goes through here and is saved at once, in the keys FireFrame has always used:
//   dock           the Full order, comma separated: apps and Folders ("folder:3"), Hidden apps included
//   folder:N       a Folder's apps, Hidden apps included
//   folder:N:name  a Folder's own name, if the user gave it one
//   hidden_apps    the Hidden apps
// An app is in one place only: on the dock or in one Folder. What is installed always comes in as arguments.
// One per process (FireFrameApp.dock), shared by the App screen and the Overlay. Main thread only.
final class Dock {
    static final String FOLDER_PREFIX = "folder:";

    // The dock when nothing is saved yet: these, in order, if installed, topped up to six with other apps.
    static final String[] PREFERRED = {
        "com.netflix.ninja",
        "com.amazon.firetv.youtube", "com.google.android.youtube.tv",
        "com.disney.disneyplus",
        "com.hulu.plus", "com.hulu.livingroomplus",
        "com.crunchyroll.crunchyroid",
        "com.amazon.firebat", "com.amazon.amazonvideo.livingroom",
        "com.wbd.stream", "com.hbo.hbonow",
        "com.apple.atve.amazon.appletv", "com.apple.atve.androidtv.appletv",
        "com.cbs.ott", "com.plexapp.android", "com.spotify.tv.android",
    };
    static final int DEFAULT_SIZE = 6;

    // Whether an installed app is part of the system: those never top up the default dock.
    interface SystemApps {
        boolean has(String app);
    }

    private final Store store;
    private final List<String> full = new ArrayList<>();
    private final Map<String, List<String>> members = new HashMap<>(); // every Folder in the Full order
    private final Map<String, String> names = new HashMap<>();
    private final Set<String> hidden = new LinkedHashSet<>(); // in the order hidden, as saved
    private final Set<String> droppedFolders = new HashSet<>(); // gone since the last save: their keys go too
    private boolean hasSavedDock; // whether there is a saved dock; until then it is the default one, and not saved
    private int revision, displayRevision;

    Dock(Store store) {
        this.store = store;
        String dock = store.get("dock");
        hasSavedDock = dock != null;
        if (hasSavedDock) {
            for (String e : csv(dock)) {
                if (full.contains(e)) continue;
                full.add(e);
                if (isFolder(e)) {
                    members.put(e, csv(store.get(e)));
                    String name = store.get(e + ":name");
                    if (name != null) names.put(e, name);
                }
            }
        }
        hidden.addAll(csv(store.get("hidden_apps")));
    }

    static boolean isFolder(String entry) {
        return entry.startsWith(FOLDER_PREFIX);
    }

    // ---- Reading ----

    // The Shown dock: the Full order without Hidden apps and without Folders that have nothing to show.
    List<String> shown() {
        List<String> out = new ArrayList<>();
        for (String e : full) if (isShown(e)) out.add(e);
        return out;
    }

    // A Folder's apps that aren't hidden, in their order.
    List<String> shownMembers(String folder) {
        List<String> out = new ArrayList<>();
        List<String> m = members.get(folder);
        if (m != null) for (String p : m) if (!hidden.contains(p)) out.add(p);
        return out;
    }

    // The Folder's own name, or null if the user never named it.
    String name(String folder) {
        return names.get(folder);
    }

    boolean isHidden(String app) {
        return hidden.contains(app);
    }

    // Goes up on every change to what the Dock holds. Never saved: it only tells the two home screens apart.
    int revision() {
        return revision;
    }

    // Goes up when a Setting changes how the Dock is drawn (language, labels, dock size, dynamic dock).
    int displayRevision() {
        return displayRevision;
    }

    void displayChanged() {
        displayRevision++;
    }

    // ---- Keeping up with what is installed ----

    // With no saved dock: the preferred apps that are installed, in their order, topped up to six with other
    // apps that aren't system apps, in the order given (by name). system is asked only while topping up.
    // Hidden apps are left out. Not saved: the first change saves it. With a saved dock this does nothing.
    void defaultIfUnsaved(List<String> installedByLabel, SystemApps system) {
        if (hasSavedDock) return;
        List<String> out = new ArrayList<>();
        Set<String> installed = new HashSet<>(installedByLabel);
        for (String p : PREFERRED) if (installed.contains(p) && !hidden.contains(p) && !out.contains(p)) out.add(p);
        for (String p : installedByLabel) {
            if (out.size() >= DEFAULT_SIZE) break;
            if (!out.contains(p) && !hidden.contains(p) && !system.has(p)) out.add(p);
        }
        if (out.equals(full)) return;
        full.clear();
        full.addAll(out);
        revision++;
    }

    // Forgets apps that are no longer installed, on the dock and in Folders, and Folders left with none.
    // Saves only if something went.
    void prune(Collection<String> installed) {
        if (!hasSavedDock) return;
        Set<String> have = new HashSet<>(installed);
        boolean changed = false;
        for (List<String> m : members.values()) changed |= m.retainAll(have);
        for (int i = full.size() - 1; i >= 0; i--) {
            String e = full.get(i);
            if (isFolder(e) ? members.get(e).isEmpty() : !have.contains(e)) {
                removeEntry(i);
                changed = true;
            }
        }
        if (changed) changed();
    }

    // ---- Changing ----

    void hide(String app) {
        if (hidden.add(app)) changed();
    }

    void show(String app) {
        if (hidden.remove(app)) changed();
    }

    // Remove from Home: the app leaves the dock and keeps no place.
    void removeFromDock(String app) {
        if (full.remove(app)) changed();
    }

    // Puts an app at the end of the dock, out of any Folder it was in.
    void addToDock(String app) {
        boolean changed = leaveFolders(app);
        if (!full.contains(app)) {
            full.add(app);
            changed = true;
        }
        if (changed) changed();
    }

    // A new Folder with this app in it, in the app's place (at the end if the app isn't on the dock).
    String createFolder(String app) {
        String folder = newFolder();
        addToFolder(app, folder);
        return folder;
    }

    // Two apps into a new Folder, in the first app's place.
    String merge(String first, String second) {
        String folder = createFolder(first);
        addToFolder(second, folder);
        return folder;
    }

    // Puts an app last in a Folder, out of wherever it was. A Folder not on the dock yet takes the app's place.
    void addToFolder(String app, String folder) {
        leaveFolders(app); // may drop an emptied Folder, so the app's place is looked up after
        int at = full.indexOf(app);
        List<String> m = members.get(folder);
        if (m == null) members.put(folder, m = new ArrayList<>());
        if (!m.contains(app)) m.add(app);
        droppedFolders.remove(folder);
        if (at >= 0) {
            if (full.contains(folder)) full.remove(at); else full.set(at, folder);
        } else if (!full.contains(folder)) {
            full.add(folder);
        }
        changed();
    }

    // Puts an app from a Folder on the dock, right after the Folder. A Folder left empty goes.
    void takeOut(String app, String folder) {
        List<String> m = members.get(folder);
        if (m == null || !m.remove(app)) return;
        if (!full.contains(app)) {
            int at = full.indexOf(folder);
            full.add(at >= 0 ? at + 1 : full.size(), app);
        }
        if (m.isEmpty()) removeEntry(full.indexOf(folder));
        changed();
    }

    // The Folder's apps, hidden ones too, go back on the dock where the Folder was.
    void deleteFolder(String folder) {
        int at = full.indexOf(folder);
        if (at < 0) return;
        List<String> back = new ArrayList<>();
        for (String p : members.get(folder)) if (!full.contains(p)) back.add(p);
        removeEntry(at);
        full.addAll(at, back);
        changed();
    }

    void rename(String folder, String name) {
        if (!members.containsKey(folder) || name.equals(names.get(folder))) return;
        if (name.isEmpty()) names.remove(folder); else names.put(folder, name);
        changed();
    }

    // Move mode's new order of the Shown dock. Each entry that isn't shown (a Hidden app, a Folder of Hidden
    // apps) moves along with the shown entry it followed; ones before every shown entry stay first. An order
    // that isn't the Shown dock's entries, each once, is ignored.
    void applyOrder(List<String> order) {
        List<String> now = shown();
        if (order.size() != now.size() || !new HashSet<>(order).equals(new HashSet<>(now))) return;
        List<String> out = new ArrayList<>();
        Map<String, List<String>> followers = new HashMap<>();
        List<String> group = out; // the entries before the first shown one stay first
        for (String e : full) {
            if (isShown(e)) {
                group = new ArrayList<>();
                followers.put(e, group);
            } else {
                group.add(e);
            }
        }
        for (String e : order) {
            out.add(e);
            out.addAll(followers.get(e));
        }
        if (out.equals(full)) return;
        full.clear();
        full.addAll(out);
        changed();
    }

    // ---- Inside ----

    private boolean isShown(String entry) {
        return isFolder(entry) ? !shownMembers(entry).isEmpty() : !hidden.contains(entry);
    }

    // An app lives in one place: out of every Folder. A Folder left empty goes.
    private boolean leaveFolders(String app) {
        boolean left = false;
        for (int i = full.size() - 1; i >= 0; i--) {
            String e = full.get(i);
            if (!isFolder(e) || !members.get(e).remove(app)) continue;
            left = true;
            if (members.get(e).isEmpty()) removeEntry(i);
        }
        return left;
    }

    // The lowest number no Folder has, so the first Folder is "Folder 1" again after the last was deleted.
    private String newFolder() {
        for (int n = 1; ; n++) {
            String folder = FOLDER_PREFIX + n;
            if (members.containsKey(folder)) continue;
            names.remove(folder); // nothing left over from an older Folder with this number
            droppedFolders.add(folder);
            return folder;
        }
    }

    private void removeEntry(int at) {
        if (at < 0) return;
        String e = full.remove(at);
        if (isFolder(e)) {
            members.remove(e);
            names.remove(e);
            droppedFolders.add(e);
        }
    }

    private void changed() {
        revision++;
        hasSavedDock = true;
        save();
    }

    // Writes each key whose value differs from what is saved, and nothing else.
    private void save() {
        write("dock", join(full));
        for (String f : droppedFolders) {
            if (members.containsKey(f)) continue;
            write(f, null);
            write(f + ":name", null);
        }
        droppedFolders.clear();
        for (Map.Entry<String, List<String>> f : members.entrySet()) {
            write(f.getKey(), join(f.getValue()));
            write(f.getKey() + ":name", names.get(f.getKey()));
        }
        String h = join(new ArrayList<>(hidden));
        write("hidden_apps", h.isEmpty() && store.get("hidden_apps") == null ? null : h);
    }

    // value null: the key goes.
    private void write(String key, String value) {
        String now = store.get(key);
        if (value == null ? now == null : value.equals(now)) return;
        if (value == null) store.remove(key); else store.put(key, value);
    }

    private static List<String> csv(String s) {
        List<String> out = new ArrayList<>();
        if (s != null) for (String p : s.split(",")) if (!p.isEmpty() && !out.contains(p)) out.add(p);
        return out;
    }

    private static String join(List<String> items) {
        StringBuilder out = new StringBuilder();
        for (String s : items) {
            if (out.length() > 0) out.append(',');
            out.append(s);
        }
        return out.toString();
    }
}
