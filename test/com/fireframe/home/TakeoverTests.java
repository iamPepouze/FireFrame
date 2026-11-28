package com.fireframe.home;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.fireframe.home.Tests.check;

// Checks for the Home takeover, through Takeover's events, with a fake Overlay window, device and clock.
final class TakeoverTests {
    static final long SEC = 1000, MIN = 60 * SEC;
    static final String HOME_ACTIVITY = "com.amazon.tv.launcher.ui.HomeActivity_vNext";
    static final String SETTINGS_ACTIVITY = "com.amazon.tv.launcher.ui.MainSettingsActivity";

    // Everything the Takeover did to the window and the device, in order, on one clock it controls.
    static final class Fake implements Takeover.Window, Takeover.Device, Takeover.Clock {
        final List<String> calls = new ArrayList<>();
        final List<Object[]> pending = new ArrayList<>(); // {due time, Runnable}
        long now = 1000 * MIN;
        boolean attachFails, menusOpen, blockOff, guardOn;

        @Override public boolean attach() { return !attachFails; }
        @Override public void setShown(boolean shown) { calls.add(shown ? "shown" : "hidden"); }
        @Override public void onShown(boolean reset) { calls.add(reset ? "caught up, reset" : "caught up"); }
        @Override public void setFocusable(boolean focusable) { calls.add(focusable ? "focused" : "unfocused"); }
        @Override public boolean menusOpen() { return menusOpen; }
        @Override public void later(Runnable r, long delayMs) { pending.add(new Object[] {now + delayMs, r}); }
        @Override public void cancel(Runnable r) { pending.removeIf(p -> p[1] == r); }

        @Override public boolean amazonBlockOff() { return blockOff; }
        @Override public boolean crashGuardOn() { return guardOn; }
        @Override public void openAppScreen() { calls.add("App screen"); }
        @Override public void sayCrashGuard() { calls.add("Crash guard message"); }

        @Override public long now() { return now; }

        // Moves the clock on, running what was due on the way.
        void advance(long ms) {
            long end = now + ms;
            while (true) {
                Object[] next = null;
                for (Object[] p : pending) if ((long) p[0] <= end && (next == null || (long) p[0] < (long) next[0])) next = p;
                if (next == null) break;
                pending.remove(next);
                now = (long) next[0];
                ((Runnable) next[1]).run();
            }
            now = end;
        }

        // The calls since the last time this was asked.
        List<String> take() {
            List<String> c = new ArrayList<>(calls);
            calls.clear();
            return c;
        }
    }

    // A Takeover with a fake window plugged in.
    static Fake fake;
    static Takeover plugged() {
        fake = new Fake();
        Takeover t = new Takeover("com.fireframe.home", fake, fake);
        t.plug(fake);
        return t;
    }

    static boolean calls(String... expected) {
        List<String> got = fake.take();
        boolean ok = got.equals(Arrays.asList(expected));
        if (!ok) System.out.println("      got " + got);
        return ok;
    }

    static void home(Takeover t) { t.inFront(Takeover.AMAZON_HOME, HOME_ACTIVITY); }

    static void run() {
        coverAndHandOver();
        pauseRules();
        offSwitches();
        bothFeedsAgree();
        logcatLines();
        bootStart();
        eventLogBacklog();
    }

    static void coverAndHandOver() {
        Takeover t = plugged();
        home(t);
        check("Amazon HomeActivity in front: shown, focused, reset to the Dock, App screen opened",
                calls("shown", "focused", "caught up, reset", "App screen"));
        check("the Overlay is showing", t.overlayShowing());

        home(t);
        check("a second sighting while showing catches up without a reset", calls("caught up", "App screen"));

        t.appScreenDrawn();
        check("App screen drawn: hidden", calls("hidden", "unfocused") && !t.overlayShowing());

        t = plugged();
        home(t);
        fake.take();
        fake.menusOpen = true;
        t.appScreenDrawn();
        check("App screen drawn with a menu open: still showing", calls() && t.overlayShowing());
        t.menusClosed();
        check("menus closed: hidden then", calls("hidden", "unfocused") && !t.overlayShowing());
        t.menusClosed();
        check("menus closed again: nothing", calls());

        t = plugged();
        t.menusClosed();
        t.appScreenDrawn();
        check("App screen drawn with nothing showing: nothing", calls());

        t = plugged();
        home(t);
        fake.take();
        t.inFront("com.netflix.ninja", "com.netflix.ninja.MainActivity");
        check("another app in front: unfocused now", calls("unfocused") && t.overlayShowing());
        fake.advance(599);
        check("still showing at 599 ms", calls() && t.overlayShowing());
        fake.advance(1);
        check("hidden at 600 ms", calls("hidden") && !t.overlayShowing());

        t = plugged();
        home(t);
        t.inFront("com.netflix.ninja", "com.netflix.ninja.MainActivity");
        fake.advance(300);
        home(t);
        fake.take();
        fake.advance(10 * SEC);
        check("a new Cover inside those 600 ms cancels the hide", calls() && t.overlayShowing());

        t = plugged();
        t.inFront("com.netflix.ninja", "com.netflix.ninja.MainActivity");
        check("another app in front with nothing showing: nothing", calls());

        // The Quick menu, on the accessibility service
        t = plugged();
        check("shown for the Quick menu", t.showForQuickMenu() && calls("shown", "focused", "caught up"));
        t.unfocus();
        t.hideAfter(700);
        fake.advance(700);
        check("the Quick menu hands the remote back, then hides", calls("unfocused", "hidden"));

        // No window, or one that can't attach
        Fake bare = new Fake();
        Takeover alone = new Takeover("com.fireframe.home", bare, bare);
        alone.inFront(Takeover.AMAZON_HOME, HOME_ACTIVITY);
        check("with no window plugged in a Cover only opens the App screen",
                bare.calls.equals(Arrays.asList("App screen")) && !alone.overlayShowing());
        t = plugged();
        fake.attachFails = true;
        home(t);
        check("a window that can't attach: only the App screen", calls("App screen") && !t.overlayShowing());
        check("and no Quick menu", !t.showForQuickMenu());

        t = plugged();
        home(t);
        t.unplug(fake);
        fake.take();
        t.appScreenDrawn();
        t.hide();
        check("unplugged: nothing more reaches the window", calls() && !t.overlayShowing());
    }

    static void pauseRules() {
        Takeover t = plugged();
        home(t);
        fake.take();
        t.pause(false);
        check("starting a Pause hides the Overlay", calls("hidden", "unfocused") && t.paused());
        fake.advance(3 * SEC);
        home(t);
        check("during a Pause, Amazon's home screen isn't Covered", calls());
        fake.advance(10 * MIN - 3 * SEC - 1);
        check("still paused just before 10 minutes", t.paused());
        fake.advance(1);
        check("the Pause lasts 10 minutes", !t.paused());
        home(t);
        check("after it, Covers again", calls("shown", "focused", "caught up, reset", "App screen"));

        t = plugged();
        t.pause(false);
        t.inFront("com.amazon.tv.settings.v2", "com.amazon.tv.settings.v2.SomeActivity");
        t.inFront("com.android.settings", "com.android.settings.Settings");
        t.inFront(Takeover.APPSTORE, "com.amazon.venezia.Main");
        check("settings packages and the Appstore keep the Pause", t.paused() && calls());

        t = plugged();
        t.pause(false);
        t.inFront("com.netflix.ninja", "com.netflix.ninja.MainActivity");
        check("another app ends the Pause", !t.paused());

        t = plugged();
        t.pause(false);
        fake.advance(2 * SEC - 1);
        t.homePressed();
        check("Home within 2 s of pause() is ignored", t.paused() && calls());
        fake.advance(1);
        t.homePressed();
        check("Home after 2 s ends the Pause and Covers",
                !t.paused() && calls("shown", "focused", "caught up, reset", "App screen"));

        t = plugged();
        t.pause(false);
        fake.advance(3 * SEC);
        home(t);
        t.backPressed();
        check("Back on Amazon HomeActivity ends the Pause and Covers",
                !t.paused() && calls("shown", "focused", "caught up, reset", "App screen"));

        t = plugged();
        t.backPressed();
        check("Back with nothing known in front: nothing", calls());
        t.pause(false);
        t.inFront(Takeover.AMAZON_HOME, SETTINGS_ACTIVITY);
        t.backPressed();
        check("Back on one of Amazon's settings screens: still paused", t.paused() && calls());
        t.inFront("com.netflix.ninja", "com.netflix.ninja.MainActivity");
        t.pause(false);
        t.backPressed();
        check("Back in another app: still paused", t.paused() && calls());

        t = plugged();
        t.pause(true);
        t.inFront(Takeover.AMAZON_HOME, SETTINGS_ACTIVITY);
        check("a settings screen inside Amazon's launcher is never Covered", t.paused() && calls());
        home(t);
        check("leaving a settings screen for HomeActivity ends the Pause and Covers",
                !t.paused() && calls("shown", "focused", "caught up, reset", "App screen"));

        t = plugged();
        t.pause(false);
        t.inFront(Takeover.AMAZON_HOME, SETTINGS_ACTIVITY);
        home(t);
        check("a Pause not for settings isn't ended by leaving a settings screen", t.paused() && calls());

        t = plugged();
        t.pause(true);
        t.inFront(Takeover.AMAZON_HOME, "com.amazon.tv.launcher.ui.SomeOtherActivity");
        check("another of Amazon's screens during a Pause: nothing", t.paused() && calls());

        t = plugged();
        t.pause(true);
        t.appScreenResumed();
        check("the App screen resuming ends the Pause", !t.paused());
    }

    static void offSwitches() {
        Takeover t = plugged();
        fake.blockOff = true;
        home(t);
        t.homePressed();
        check("amazon_block=off never Covers", calls() && !t.overlayShowing());

        t = plugged();
        fake.guardOn = true;
        home(t);
        t.homePressed();
        home(t);
        check("the Crash guard never Covers and asks for its message exactly once",
                calls("Crash guard message") && !t.overlayShowing());
        t.unplug(fake);
        t.plug(fake);
        fake.take();
        home(t);
        check("a new service run says it once more", calls("Crash guard message"));

        t = plugged();
        home(t);
        fake.take();
        for (String p : new String[] {"android", "com.android.systemui", "com.amazon.tv.ime", "com.fireframe.home"}) {
            t.inFront(p, p + ".SomeWindow");
        }
        fake.advance(10 * SEC);
        check("ignored system windows and FireFrame's own windows change nothing", calls() && t.overlayShowing());
        t.pause(false);
        fake.take();
        for (String p : new String[] {"android", "com.android.systemui", "com.amazon.tv.ime", "com.fireframe.home"}) {
            t.inFront(p, p + ".SomeWindow");
        }
        check("and don't end a Pause", t.paused() && calls());
    }

    // The same scenario, as the accessibility service and as the logcat watcher hear it.
    static void bothFeedsAgree() {
        Takeover a = plugged();
        Fake fa = fake;
        a.homePressed();
        a.inFront(Takeover.AMAZON_HOME, HOME_ACTIVITY);
        fa.advance(200);
        a.appScreenDrawn();
        fa.advance(5 * SEC);
        a.inFront("com.netflix.ninja", "com.netflix.ninja.MainActivity");
        fa.advance(5 * SEC);
        a.homePressed();
        a.inFront(Takeover.AMAZON_HOME, HOME_ACTIVITY);
        fa.advance(100);
        a.inFront("com.netflix.ninja", "com.netflix.ninja.MainActivity");
        fa.advance(1 * SEC);
        a.pause(true);
        fa.advance(3 * SEC);
        a.inFront(Takeover.AMAZON_HOME, SETTINGS_ACTIVITY);
        a.inFront(Takeover.AMAZON_HOME, HOME_ACTIVITY);
        List<String> accessibility = fa.take();

        Takeover w = plugged();
        Fake fw = fake;
        feed(w, "I/am_new_intent( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext,android.intent.action.MAIN,NULL,NULL,270532608]");
        feed(w, "I/am_resume_activity( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext]");
        fw.advance(200);
        w.appScreenDrawn();
        fw.advance(5 * SEC);
        feed(w, "I/am_resume_activity( 512): [0,456,46,com.netflix.ninja/.MainActivity]");
        fw.advance(5 * SEC);
        feed(w, "I/am_new_intent( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext,android.intent.action.MAIN,NULL,NULL,270532608]");
        feed(w, "I/am_resume_activity( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext]");
        fw.advance(100);
        feed(w, "I/am_resume_activity( 512): [0,456,46,com.netflix.ninja/.MainActivity]");
        fw.advance(1 * SEC);
        w.pause(true);
        fw.advance(3 * SEC);
        feed(w, "I/am_resume_activity( 512): [0,789,47,com.amazon.tv.launcher/.ui.MainSettingsActivity]");
        feed(w, "I/am_resume_activity( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext]");
        List<String> watcher = fw.take();

        boolean same = accessibility.equals(watcher);
        if (!same) System.out.println("      accessibility " + accessibility + "\n      logcat        " + watcher);
        check("both feeds give the same window calls", same && !accessibility.isEmpty());

        // Back, which only the watcher hears
        w = plugged();
        w.pause(false);
        fake.advance(3 * SEC);
        feed(w, "I/am_resume_activity( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext]");
        key(w, "I/OZ-DCS:KeyPressReceiver( 1413): Received keyCode: KEYCODE_BACK");
        check("the Back key line on Amazon HomeActivity ends the Pause and Covers",
                !w.paused() && calls("shown", "focused", "caught up, reset", "App screen"));
    }

    static void feed(Takeover t, String line) {
        Runnable r = Logcat.event(line, t);
        if (r != null) r.run();
    }

    static void key(Takeover t, String line) {
        Runnable r = Logcat.key(line, t);
        if (r != null) r.run();
    }

    static void logcatLines() {
        check("the component of a resume line",
                "com.amazon.tv.launcher/.ui.HomeActivity_vNext".equals(Logcat.component(
                        "I/am_resume_activity( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext]")));
        check("the component of a new-intent line, not its action",
                "com.amazon.tv.launcher/.ui.HomeActivity_vNext".equals(Logcat.component(
                        "I/am_new_intent( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext,android.intent.action.MAIN,NULL,NULL,270532608]")));
        check("a line without brackets has none", Logcat.component("--------- beginning of events") == null);
        check("a bracket list without a component has none", Logcat.component("I/x( 1): [0,1,2]") == null);
        check("Amazon's HomeActivity is recognised", Logcat.isAmazonHome("com.amazon.tv.launcher/.ui.HomeActivity_vNext"));
        check("Amazon's settings screen is not it", !Logcat.isAmazonHome("com.amazon.tv.launcher/.ui.MainSettingsActivity"));
        check("another app's HomeActivity is not it", !Logcat.isAmazonHome("com.other.app/.HomeActivity"));

        Fake f = new Fake();
        Takeover t = new Takeover("com.fireframe.home", f, f);
        check("a new intent for another app means nothing",
                Logcat.event("I/am_new_intent( 512): [0,1,2,com.netflix.ninja/.MainActivity,android.intent.action.MAIN]", t) == null);
        check("a line without a component means nothing", Logcat.event("--------- beginning of events", t) == null);
        check("a key line from elsewhere means nothing", Logcat.key("I/Other( 1): Received keyCode: KEYCODE_BACK", t) == null);
    }

    // Boot start opens FireFrame only over the Amazon home screen, or when nothing is known yet.
    static void bootStart() {
        Takeover t = plugged();
        check("Boot start with nothing seen in front: opens", t.mayBootStart(false));
        home(t);
        check("Boot start with the Amazon home screen in front: opens", t.mayBootStart(false));
        t.inFront("com.netflix.ninja", "com.netflix.ninja.MainActivity");
        check("Boot start with another app in front: doesn't open", !t.mayBootStart(false));
        check("after an update, opens whatever is in front", t.mayBootStart(true));
        home(t);
        t.inFront("com.netflix.ninja", "com.netflix.ninja.MainActivity");
        for (String p : new String[] {"android", "com.android.systemui", "com.amazon.tv.ime"}) {
            t.inFront(p, p + ".SomeWindow");
        }
        check("system windows over another app don't count as in front", !t.mayBootStart(false));
        home(t);
        t.inFront("com.android.systemui", "com.android.systemui.Toast");
        check("nor over the Amazon home screen", t.mayBootStart(false));
        t.inFront("com.fireframe.home", "com.fireframe.home.MainActivity");
        check("FireFrame in front: doesn't open", !t.mayBootStart(false));
        t.inFront(Takeover.AMAZON_HOME, SETTINGS_ACTIVITY);
        check("Fire TV settings in Amazon's launcher: doesn't open", !t.mayBootStart(false));

        t = plugged();
        fake.guardOn = true;
        check("Crash guard on: nothing opens", !t.mayBootStart(false));
        home(t);
        check("not even over the Amazon home screen", !t.mayBootStart(false));
        check("nor after an update while it is still on", !t.mayBootStart(true));

        t = plugged();
        fake.take();
        t.seenInFront("com.netflix.ninja", "com.netflix.ninja.MainActivity");
        check("an app seen in front from the backlog: doesn't open, and nothing else happens",
                !t.mayBootStart(false) && calls());
        t.seenInFront(Takeover.AMAZON_HOME, HOME_ACTIVITY);
        check("the Amazon home screen seen from the backlog: opens, but isn't Covered",
                t.mayBootStart(false) && calls() && !t.overlayShowing());
    }

    // The Fire OS 6 feed at boot: the event log's lines from before the watcher started.
    static void eventLogBacklog() {
        Takeover t = plugged();
        check("an empty backlog reports nothing", Logcat.backlog(Arrays.asList(), t) == null);
        check("a backlog without a resume reports nothing", Logcat.backlog(Arrays.asList(
                "--------- beginning of events",
                "I/am_new_intent( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext,android.intent.action.MAIN,NULL,NULL,270532608]"),
                t) == null);
        check("so Boot start opens", t.mayBootStart(false));

        Runnable r = Logcat.backlog(Arrays.asList(
                "--------- beginning of events",
                "I/am_resume_activity( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext]",
                "I/am_resume_activity( 512): [0,456,46,com.stremio.one/.MainActivity]",
                "I/am_new_intent( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext,android.intent.action.MAIN,NULL,NULL,270532608]",
                "I/am_resume_activity( 512): [0,7,8,com.android.systemui/.SomeDialog]"), t);
        fake.take();
        r.run();
        check("the latest app resumed in the backlog is in front: Boot start doesn't open",
                !t.mayBootStart(false) && calls() && !t.overlayShowing());

        t = plugged();
        Logcat.backlog(Arrays.asList(
                "I/am_resume_activity( 512): [0,456,46,com.stremio.one/.MainActivity]",
                "I/am_resume_activity( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext]"), t).run();
        check("the Amazon home screen last in the backlog: Boot start opens", t.mayBootStart(false));

        t = plugged();
        t.inFront("com.stremio.one", "com.stremio.one.MainActivity");
        Logcat.backlog(Arrays.asList(
                "I/am_resume_activity( 512): [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext]"), t).run();
        check("a backlog replayed after the live feed has spoken changes nothing", !t.mayBootStart(false));
    }
}
