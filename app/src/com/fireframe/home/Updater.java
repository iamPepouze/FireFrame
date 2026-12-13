package com.fireframe.home;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;

// Updates FireFrame from its GitHub releases. Once a day the Fetcher looks for a newer release; "Update" in the
// settings menu downloads its APK and hands it to Android's installer, which asks for one OK on the TV.
// Releases are signed with the same key, so the update installs over the top and keeps everything.
public class Updater extends BroadcastReceiver {
    // The releases of the repo named in res/values/config.xml, so a fork can follow its own releases.
    static String latest(Context c) {
        int id = c.getResources().getIdentifier("update_repo", "string", c.getPackageName());
        return "https://api.github.com/repos/" + (id == 0 ? "dyascj/FireFrame" : c.getString(id)) + "/releases/latest";
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("fireframe", Context.MODE_PRIVATE);
    }

    // The newer version the last Update check found, or null.
    static String available(Context c) {
        String v = prefs(c).getString("update_version", null);
        try {
            return v != null && Version.newer(v, installed(c)) ? v : null;
        } catch (Exception e) {
            return null;
        }
    }

    // The versionName of the FireFrame running now.
    static String installed(Context c) throws Exception {
        return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
    }

    static void install(final Context c, final Runnable failed) {
        install(c, () -> { }, failed);
    }

    // Downloads the APK straight into an install session. started runs once the installer has it, failed if that
    // fails; both on the main thread.
    static void install(final Context c, final Runnable started, final Runnable failed) {
        final String url = prefs(c).getString("update_url", null);
        new Thread(() -> {
            PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            int id = -1;
            try {
                id = pi.createSession(new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL));
                PackageInstaller.Session s = pi.openSession(id);
                try (InputStream in = new NetHttp().open(url); OutputStream out = s.openWrite("fireframe.apk", 0, -1)) {
                    byte[] buf = new byte[64 * 1024];
                    for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                    s.fsync(out);
                }
                // The installer adds its result to this intent, so it has to be mutable.
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? 0x02000000 : 0);
                s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Updater.class), flags).getIntentSender());
                s.close();
                new Handler(Looper.getMainLooper()).post(started);
            } catch (Exception e) {
                if (id >= 0) pi.abandonSession(id);
                new Handler(Looper.getMainLooper()).post(failed);
            }
        }).start();
    }

    // The installer's answer: show its "Install?" prompt, or say why it failed.
    @Override
    public void onReceive(Context c, Intent i) {
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            // A different signing key: the installer refuses, and the message can say why. (Incompatible means
            // minSdk or ABI, so it gets the generic message.)
            boolean otherKey = status == PackageInstaller.STATUS_FAILURE_CONFLICT;
            String text = otherKey
                    ? L.t("This FireFrame was signed by someone else, so Android can't update it from the releases. Install the release APK once, or build and publish your own.")
                    : String.format(L.t("FireFrame couldn't update: %s"), i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            Toast.makeText(c, text, Toast.LENGTH_LONG).show();
        }
    }
}
