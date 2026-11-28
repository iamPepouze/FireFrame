package com.fireframe.home;

import java.util.ArrayList;
import java.util.List;

// What the logcat watcher reads in the system's logs, as Takeover events. Plain Java, so test.sh checks it.
//
// Event log lines name the activity coming to the front:
//   "I am_resume_activity: [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext]"
// Fire OS 6 keeps Home's broadcasts from other apps, so Home comes from here too: every press hands Amazon's
// launcher a new intent, even when it's already in front and nothing resumes:
//   "I am_new_intent: [0,123,45,com.amazon.tv.launcher/.ui.HomeActivity_vNext,android.intent.action.MAIN,...]"
// Amazon's device control service logs every key from either remote:
//   "I/OZ-DCS:KeyPressReceiver( 1413): Received keyCode: KEYCODE_BACK"
final class Logcat {
    private Logcat() {}

    // The event an event log line means, to run on the main thread; null when it means nothing.
    static Runnable event(String line, Takeover t) {
        String component = component(line);
        if (component == null) return null;
        if (!line.contains("am_new_intent")) {
            String[] pc = split(component);
            return () -> t.inFront(pc[0], pc[1]);
        }
        return isAmazonHome(component) ? t::homePressed : null;
    }

    // What the event log's lines from before the watcher started say was in front, to run on the main thread;
    // null when they name nothing. Every resume is replayed in order, so Takeover skips the windows it ignores.
    static Runnable backlog(Iterable<String> lines, Takeover t) {
        final List<String[]> resumed = new ArrayList<>();
        for (String line : lines) {
            String component = component(line);
            if (component != null && !line.contains("am_new_intent")) resumed.add(split(component));
        }
        if (resumed.isEmpty()) return null;
        return () -> {
            for (String[] r : resumed) t.seenInFront(r[0], r[1]);
        };
    }

    // The same for a line of the Back key filter (readKeys in HomeWatcher).
    static Runnable key(String line, Takeover t) {
        return line.contains("KeyPressReceiver") ? t::backPressed : null;
    }

    // The "package/class" in an event log line, or null.
    static String component(String line) {
        int open = line.lastIndexOf('['), close = line.lastIndexOf(']');
        if (open < 0 || close < open) return null;
        for (String part : line.substring(open + 1, close).split(",")) {
            if (part.indexOf('/') > 0) return part.trim();
        }
        return null;
    }

    // "package/class" as {package, class}.
    private static String[] split(String component) {
        int slash = component.indexOf('/');
        return new String[] {component.substring(0, slash), component.substring(slash + 1)};
    }

    static boolean isAmazonHome(String component) {
        return component.startsWith(Takeover.AMAZON_HOME + "/") && component.contains("HomeActivity");
    }
}
