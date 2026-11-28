package com.fireframe.home;

import android.app.Notification;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

// HomeService for Fire OS 6. Fire OS 6 (Android 7.1) never starts third-party accessibility services,
// so HomeService doesn't run there. This does the same job without one:
//  - It learns that Amazon's home screen opened from the system's event log (READ_LOGS, granted by
//    fireframe.sh install), and sooner from the Home key broadcasts.
//  - It covers Amazon's home screen with a system overlay (SYSTEM_ALERT_WINDOW, allowed by
//    fireframe.sh install) and opens the FireFrame app behind it, as HomeService does.
// Without an accessibility service it can't press Amazon's tiles, so an app picked on the overlay in
// the 5 seconds after Home opens when those 5 seconds are up.
public class HomeWatcher extends Service {
    static HomeWatcher running;

    final Handler main = new Handler(Looper.getMainLooper());
    HomeScreen overlay;
    OverlayWindow window;
    Takeover takeover;
    volatile boolean stopped;
    final java.util.List<Process> logcats = new java.util.ArrayList<>();

    // Only where HomeService can't run (newer Fire OS versions keep using HomeService), and only while
    // fireframe.sh install has turned it on: undo takes READ_LOGS back, the way it turns HomeService off.
    // The split at SDK 26 is the same as the Fire OS table in scripts/adb.sh (fireos ... home): change both.
    static boolean wanted(Context c) {
        return Build.VERSION.SDK_INT < 26 && canReadLogs(c);
    }

    static boolean canReadLogs(Context c) {
        return c.getPackageManager().checkPermission("android.permission.READ_LOGS", c.getPackageName())
                == PackageManager.PERMISSION_GRANTED;
    }

    static void start(Context c) {
        if (running != null || !wanted(c)) return;
        try {
            c.startService(new Intent(c, HomeWatcher.class));
        } catch (RuntimeException ignored) {}
    }

    final BroadcastReceiver homePressed = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(i.getAction())
                    && !"homekey".equals(i.getStringExtra("reason"))) return;
            takeover.homePressed();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        // Keeps the watcher alive when memory is short, which on a Fire TV Stick it usually is.
        startForeground(1, new Notification.Builder(this)
                .setSmallIcon(getApplicationInfo().icon)
                .setContentTitle("FireFrame")
                .setContentText("Keeps the Home button on FireFrame")
                .setPriority(Notification.PRIORITY_MIN)
                .build());
        takeover = FireFrameApp.takeover(this);
        // Without an accessibility service there is no Quick menu, no pressing Amazon's tiles and no night veil.
        overlay = new HomeScreen(this, new HomeScreen.Host() {
            @Override public boolean isAppScreen() { return false; }
            @Override public void quickMenuClosed(int which) {}
            @Override public void menusClosed() { takeover.menusClosed(); }
            @Override public boolean launchThroughAmazon(String label, Runnable otherwise) { return false; }
            @Override public void finish() {}
            @Override public void setNightVeil(float alpha) {}
        });
        window = OverlayWindow.systemAlert(this, overlay);
        takeover.plug(window);
        IntentFilter f = new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        f.addAction("com.amazon.tv.launcher.HOME_PRESSED");
        f.addAction("amazon.intent.action.HOME_PRESSED");
        registerReceiver(homePressed, f);
        new Thread(this::readEvents, "FireFrame events").start();
        new Thread(this::readKeys, "FireFrame keys").start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        stopped = true;
        synchronized (logcats) {
            for (Process p : logcats) p.destroy();
        }
        unregisterReceiver(homePressed);
        takeover.unplug(window);
        window.detach();
        running = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // Follows the system's event log for activities coming to the front, and Home (see Logcat). Fire OS 6
    // keeps Home's broadcasts from other apps (CLOSE_SYSTEM_DIALOGS needs an Amazon permission).
    void readEvents() {
        follow(new String[] {"-b", "events", "am_resume_activity:I", "am_new_intent:I", "*:S"}, line -> {
            Runnable event = Logcat.event(line, takeover);
            if (event != null) main.post(event);
        });
    }

    // Many TV remotes, talking to the stick over HDMI-CEC, have no Home button that reaches it: the TV
    // keeps Home for itself. So Back on Amazon's home screen brings FireFrame back too. Amazon's device
    // control service logs every key from either remote (see Logcat). Its tag has a colon, which logcat's tag
    // filter can't take: match the message.
    void readKeys() {
        follow(new String[] {"-b", "main", "-e", "^Received keyCode: KEYCODE_BACK$"}, line -> {
            Runnable event = Logcat.key(line, takeover);
            if (event != null) main.post(event);
        });
    }

    // What the event log says was in front before the watcher started (see Logcat.backlog): the lines logcat
    // still holds. Null when they name nothing or can't be read. Runs logcat, so never on the main thread.
    static Runnable backlog(Takeover t) {
        List<String> lines = new ArrayList<>();
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[] {
                    "logcat", "-d", "-v", "brief", "-b", "events", "am_resume_activity:I", "*:S"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            for (String line; (line = r.readLine()) != null; ) lines.add(line);
        } catch (Exception e) {
            return null;
        } finally {
            if (p != null) p.destroy();
        }
        return Logcat.backlog(lines, t);
    }

    interface Lines { void line(String line); }

    // Runs logcat from now on and hands each line over, starting it again whenever it ends.
    void follow(String[] args, Lines handler) {
        while (!stopped) {
            String since = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
            String[] cmd = new String[args.length + 5];
            cmd[0] = "logcat"; cmd[1] = "-v"; cmd[2] = "brief"; cmd[3] = "-T"; cmd[4] = since;
            System.arraycopy(args, 0, cmd, 5, args.length);
            Process p = null;
            try {
                p = Runtime.getRuntime().exec(cmd);
                synchronized (logcats) { logcats.add(p); }
                if (stopped) break;
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                for (String line; (line = r.readLine()) != null; ) handler.line(line);
            } catch (Exception ignored) {
            } finally {
                if (p != null) {
                    p.destroy();
                    synchronized (logcats) { logcats.remove(p); }
                }
            }
            if (!stopped) SystemClock.sleep(2000);
        }
    }
}
