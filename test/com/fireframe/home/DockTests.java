package com.fireframe.home;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.fireframe.home.Tests.check;

// Checks for the Dock, through its interface, on an in-memory store.
final class DockTests {
    private DockTests() {}

    static List<String> list(String... items) { return Arrays.asList(items); }

    static Set<String> set(String... items) { return new HashSet<>(Arrays.asList(items)); }

    // A Dock loaded from a store holding these saved values: key, value, key, value...
    static Dock saved(Store s, String... keysAndValues) {
        for (int i = 0; i < keysAndValues.length; i += 2) s.put(keysAndValues[i], keysAndValues[i + 1]);
        return new Dock(s);
    }

    static Dock saved(String... keysAndValues) { return saved(new MemoryStore(), keysAndValues); }

    // A store that counts its writes.
    static final class CountingStore implements Store {
        final MemoryStore inner = new MemoryStore();
        int writes;
        @Override public String get(String key) { return inner.get(key); }
        @Override public void put(String key, String value) { writes++; inner.put(key, value); }
        @Override public void remove(String key) { writes++; inner.remove(key); }
    }

    static void run() {
        hiddenApps();
        folders();
        prune();
        defaultDock();
        savedFormat();
        revisions();
        moveMode();
    }

    static void hiddenApps() {
        Dock d = saved("dock", "a,b,c,d");
        d.hide("b");
        check("a Hidden app leaves the Shown dock", d.shown().equals(list("a", "c", "d")));
        check("and is hidden", d.isHidden("b") && !d.isHidden("a"));
        d.applyOrder(list("c", "a", "d"));
        d.show("b");
        check("a Hidden app stays right after the entry it followed when that entry moves",
                d.shown().equals(list("c", "a", "b", "d")));

        d = saved("dock", "a,b,c,d", "hidden_apps", "b");
        d.applyOrder(list("a", "d", "c"));
        d.show("b");
        check("a tile moving past a Hidden app leaves it after the entry it followed", d.shown().equals(list("a", "b", "d", "c")));

        d = saved("dock", "h,a,b", "hidden_apps", "h");
        d.applyOrder(list("b", "a"));
        d.show("h");
        check("a Hidden app at the very start stays at the start", d.shown().equals(list("h", "b", "a")));

        d = saved("dock", "a,b,c,d", "hidden_apps", "b");
        d.removeFromDock("c");
        d.addToDock("e");
        String f = d.createFolder("d");
        d.show("b");
        check("a Hidden app keeps its place through other changes", d.shown().equals(list("a", "b", f, "e")));

        d = saved("dock", "a,folder:1,d", "folder:1", "x,y,z", "hidden_apps", "y");
        check("a Hidden app leaves its Folder's shown members", d.shownMembers("folder:1").equals(list("x", "z")));
        d.addToFolder("a", "folder:1");
        d.takeOut("z", "folder:1");
        d.show("y");
        check("a Hidden app keeps its place inside a Folder", d.shownMembers("folder:1").equals(list("x", "y", "a")));
        check("the app taken out sits right after its Folder", d.shown().equals(list("folder:1", "z", "d")));

        d = saved("dock", "a,folder:1,d", "folder:1", "x,y", "hidden_apps", "x,y");
        check("a Folder with all its apps hidden leaves the Shown dock", d.shown().equals(list("a", "d")));
        d.applyOrder(list("d", "a"));
        d.show("y");
        check("and comes back in its place when one is shown again", d.shown().equals(list("d", "a", "folder:1")));
        check("with only that app shown", d.shownMembers("folder:1").equals(list("y")));
        MemoryStore s = new MemoryStore();
        d = saved(s, "dock", "a,folder:1", "folder:1", "x", "hidden_apps", "x");
        d.removeFromDock("a");
        check("a Folder with all its apps hidden stays saved", "folder:1".equals(s.get("dock")) && "x".equals(s.get("folder:1")));
    }

    static void folders() {
        Dock d = saved("dock", "a,b,c");
        String f = d.merge("b", "c");
        check("merge makes a Folder in the first app's place", d.shown().equals(list("a", f)));
        check("with both apps in it, first app first", d.shownMembers(f).equals(list("b", "c")));
        check("the first Folder is folder:1", "folder:1".equals(f));
        check("a new Folder has no name of its own", d.name(f) == null);

        d.addToFolder("a", f);
        check("adding an app to a Folder takes it off the dock", d.shown().equals(list(f)));
        check("and puts it last in the Folder", d.shownMembers(f).equals(list("b", "c", "a")));

        d = saved("dock", "folder:1,b", "folder:1", "a");
        d.addToFolder("b", "folder:2");
        d.addToFolder("a", "folder:2");
        check("an app lives in one place: moving it to a Folder takes it out of another",
                d.shownMembers("folder:2").equals(list("b", "a")) && d.shown().equals(list("folder:2")));
        d.addToDock("b");
        check("putting an app on the dock takes it out of its Folder",
                d.shownMembers("folder:2").equals(list("a")) && d.shown().equals(list("folder:2", "b")));
        d.addToDock("b");
        check("adding an app that is on the dock does nothing", d.shown().equals(list("folder:2", "b")));

        d = saved("dock", "a,folder:1,b", "folder:1", "x,y");
        d.takeOut("x", "folder:1");
        check("taking an app out puts it right after its Folder", d.shown().equals(list("a", "folder:1", "x", "b")));
        check("and out of the Folder", d.shownMembers("folder:1").equals(list("y")));
        d.takeOut("y", "folder:1");
        check("a Folder with no apps left goes", d.shown().equals(list("a", "y", "x", "b")));

        MemoryStore s = new MemoryStore();
        d = saved(s, "dock", "a,folder:1,b", "folder:1", "x,y", "folder:1:name", "Films", "hidden_apps", "y");
        d.deleteFolder("folder:1");
        check("deleting a Folder puts its apps back where it was", d.shown().equals(list("a", "x", "b")));
        d.show("y");
        check("its hidden apps too, in their places", d.shown().equals(list("a", "x", "y", "b")));
        check("and forgets the Folder", s.get("folder:1") == null && s.get("folder:1:name") == null);

        s = new MemoryStore();
        d = saved(s, "dock", "folder:1,a", "folder:1", "x");
        d.rename("folder:1", "Kids");
        check("rename gives a Folder its name", "Kids".equals(d.name("folder:1")) && "Kids".equals(s.get("folder:1:name")));

        d = saved("dock", "folder:1,folder:3,a,b", "folder:1", "x", "folder:3", "y");
        check("a new Folder takes the lowest free number", "folder:2".equals(d.createFolder("a")));
        check("and then the next one", "folder:4".equals(d.createFolder("b")));
        check("each in its app's place", d.shown().equals(list("folder:1", "folder:3", "folder:2", "folder:4")));

        d = saved("dock", "folder:1,a", "folder:1", "x", "hidden_apps", "x");
        check("a Folder with all its apps hidden keeps its number", "folder:2".equals(d.createFolder("a")));

        s = new MemoryStore();
        d = saved(s, "dock", "a", "folder:1", "old", "folder:1:name", "Old name");
        String fresh = d.createFolder("a");
        check("a new Folder starts clean, with nothing left from an older one",
                "folder:1".equals(fresh) && d.shownMembers(fresh).equals(list("a")) && d.name(fresh) == null
                        && "a".equals(s.get("folder:1")) && s.get("folder:1:name") == null);

        d = saved("dock", "folder:1,a,b", "folder:1", "a");
        d.addToFolder("a", "folder:2");
        check("an app saved in two places ends up in one, in its place on the dock",
                d.shown().equals(list("folder:2", "b")) && d.shownMembers("folder:2").equals(list("a")));

        d = saved("dock", "a");
        String g = d.createFolder("z");
        check("a Folder made for an app not on the dock goes at the end", d.shown().equals(list("a", g)));
    }

    static void prune() {
        MemoryStore s = new MemoryStore();
        Dock d = saved(s, "dock", "a,gone,folder:1,folder:2,b", "folder:1", "x,gone2,y", "folder:2", "gone3",
                "folder:2:name", "Old");
        d.prune(set("a", "b", "x", "y"));
        check("prune drops uninstalled apps from the dock", d.shown().equals(list("a", "folder:1", "b")));
        check("and from Folders", d.shownMembers("folder:1").equals(list("x", "y")));
        check("and drops Folders with nothing installed left",
                "a,folder:1,b".equals(s.get("dock")) && "x,y".equals(s.get("folder:1"))
                        && s.get("folder:2") == null && s.get("folder:2:name") == null);

        CountingStore c = new CountingStore();
        d = saved(c, "dock", "a,folder:1", "folder:1", "x", "hidden_apps", "a");
        c.writes = 0;
        int rev = d.revision();
        d.prune(set("a", "x"));
        check("prune writes nothing when everything is installed", c.writes == 0);
        check("nor counts as a change", d.revision() == rev);
        check("hidden but installed apps are kept", d.isHidden("a"));

        c = new CountingStore();
        d = new Dock(c);
        d.prune(set("a"));
        check("prune with nothing saved writes nothing", c.writes == 0);
    }

    static void defaultDock() {
        String netflix = Dock.PREFERRED[0], youtube = "com.amazon.firetv.youtube";
        MemoryStore s = new MemoryStore();
        Dock d = new Dock(s);
        d.defaultIfUnsaved(list("app1", youtube, "sys1", "app2", netflix, "app3", "app4", "app5"), set("sys1")::contains);
        check("with nothing saved, preferred apps come first in their order, topped up to 6 with other apps",
                d.shown().equals(list(netflix, youtube, "app1", "app2", "app3", "app4")));
        check("the default is not saved by itself", s.get("dock") == null);
        d.removeFromDock("app4");
        check("the first change saves it", (netflix + "," + youtube + ",app1,app2,app3").equals(s.get("dock")));

        d = new Dock(new MemoryStore());
        d.defaultIfUnsaved(list("sys1", "app1", "sys2"), set("sys1", "sys2")::contains);
        check("system apps never top up the default", d.shown().equals(list("app1")));

        d = new Dock(new MemoryStore());
        d.defaultIfUnsaved(Collections.<String>emptyList(), app -> false);
        check("no apps, an empty default", d.shown().isEmpty());

        d = saved("dock", "a");
        d.defaultIfUnsaved(list(netflix, "b"), app -> false);
        check("a saved dock is kept, even with preferred apps installed", d.shown().equals(list("a")));

        d = saved("dock", "");
        d.defaultIfUnsaved(list(netflix, "b"), app -> false);
        check("an empty saved dock is kept empty", d.shown().isEmpty());

        d = saved("hidden_apps", netflix);
        d.defaultIfUnsaved(list(netflix, "b"), app -> false);
        check("hidden apps are left out of the default", d.shown().equals(list("b")));
    }

    static void savedFormat() {
        String[] today = {"dock", "a,folder:2,b,h", "folder:2", "x,y", "folder:2:name", "Films", "hidden_apps", "h,y"};
        MemoryStore s = new MemoryStore();
        Dock d = saved(s, today);
        d.hide("b");
        d.show("b");
        check("saved values in today's format load and save back as they were",
                "a,folder:2,b,h".equals(s.get("dock")) && "x,y".equals(s.get("folder:2"))
                        && "Films".equals(s.get("folder:2:name")) && "h,y".equals(s.get("hidden_apps")));
        check("and read as today", d.shown().equals(list("a", "folder:2", "b")) && d.shownMembers("folder:2").equals(list("x"))
                && "Films".equals(d.name("folder:2")) && d.isHidden("h"));

        s = new MemoryStore();
        d = saved(s, "dock", "a,,b,", "hidden_apps", ",x,");
        check("stray commas are read as nothing", d.shown().equals(list("a", "b")) && d.isHidden("x"));
        d = saved("hidden_apps", "ab,c");
        check("part of a hidden app's name is not hidden", !d.isHidden("a") && !d.isHidden("b") && !d.isHidden("ab,c"));

        s = new MemoryStore();
        d = saved(s, "dock", "a,b");
        d.hide("a");
        check("hidden apps are saved comma separated in the order hidden", "a".equals(s.get("hidden_apps")));
        d.hide("b");
        check("each one added at the end", "a,b".equals(s.get("hidden_apps")));
        check("a hidden app keeps its place in the saved dock", "a,b".equals(s.get("dock")));
        d.show("a");
        check("showing it again takes it out of the list", "b".equals(s.get("hidden_apps")));
        d.hide("b");
        check("hiding twice is once", "b".equals(s.get("hidden_apps")));
        d.show("z");
        check("showing an app that isn't hidden changes nothing", "b".equals(s.get("hidden_apps")));
        d.show("b");
        check("showing the last one leaves the empty list", "".equals(s.get("hidden_apps")) && !d.isHidden("b"));
    }

    static void revisions() {
        Dock d = saved("dock", "a,b,c", "folder:1", "x");
        int r = d.revision();
        d.shown();
        d.shownMembers("folder:1");
        d.name("folder:1");
        d.isHidden("a");
        check("reads don't change the revision", d.revision() == r);

        String[] what = {"hide", "show", "remove", "add", "folder", "add to folder", "take out", "rename", "order",
                "delete folder", "merge"};
        String f = null;
        for (String w : what) {
            int before = d.revision();
            switch (w) {
                case "hide": d.hide("a"); break;
                case "show": d.show("a"); break;
                case "remove": d.removeFromDock("c"); break;
                case "add": d.addToDock("c"); break;
                case "folder": f = d.createFolder("c"); break;
                case "add to folder": d.addToFolder("b", f); break;
                case "take out": d.takeOut("b", f); break;
                case "rename": d.rename(f, "Films"); break;
                case "order": d.applyOrder(list("b", f, "a")); break;
                case "delete folder": d.deleteFolder(f); break;
                case "merge": d.merge("a", "b"); break;
                default: break;
            }
            check("the revision goes up on " + w, d.revision() > before);
        }

        int before = d.revision();
        d.prune(set("a", "c"));
        check("the revision goes up on a prune that drops something", d.revision() > before);

        before = d.revision();
        d.applyOrder(d.shown());
        check("the same order again is no change", d.revision() == before);

        int display = d.displayRevision();
        d.displayChanged();
        check("a display change has its own revision", d.displayRevision() > display);
    }

    static void moveMode() {
        MemoryStore s = new MemoryStore();
        Dock d = saved(s, "dock", "a,b,c");
        d.applyOrder(list("c", "b"));
        check("an order that isn't the Shown dock's entries is refused", d.shown().equals(list("a", "b", "c")));
        d.applyOrder(list("c", "b", "a", "a"));
        check("so is one with an entry twice", d.shown().equals(list("a", "b", "c")) && "a,b,c".equals(s.get("dock")));
        d.applyOrder(list("c", "a", "b"));
        check("applying an order saves it", "c,a,b".equals(s.get("dock")));
    }
}
