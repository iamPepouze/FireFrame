package com.fireframe.home;

import android.content.Context;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

// A picture of the day for the wallpaper, once a day, from Wikimedia Commons or from NASA's Astronomy
// Picture of the Day. Off until the wallpaper source is set to one of them. Each fetch sends the TV's IP address
// to wikimedia.org or nasa.gov, like any request, and nothing else. The Fetcher decides when and fetches; the
// files are kept here.
final class Daily {
    private Daily() {}

    static final java.util.Map<String, Boolean> checked = new java.util.HashMap<>(); // file name + time -> is it a good wallpaper

    // True if a fetched picture is there and fits (pictures fetched by an older version are checked, and thrown away if not).
    static boolean usable(Context c, String name) {
        File f = file(c, name);
        if (!f.exists()) return false;
        String key = name + f.lastModified();
        Boolean ok = checked.get(key);
        if (ok == null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            ok = Pictures.suitable(o.outWidth, o.outHeight);
            if (!ok) f.delete();
            checked.put(key, ok);
        }
        return ok;
    }

    static File file(Context c, String name) {
        return new File(c.getFilesDir(), "daily_" + name + ".jpg");
    }

    // The Fetcher's picture files: each picture is written to a temporary file beside its place, measured, and
    // moved into place once the Fetcher keeps it.
    static final class Files implements Fetcher.PictureFiles {
        private final Context c;

        Files(Context c) { this.c = c.getApplicationContext(); }

        private File tmp(String name) { return new File(c.getFilesDir(), "daily_" + name + ".tmp"); }

        @Override public boolean has(String name) { return file(c, name).exists(); }

        @Override public int[] save(String name, InputStream in) throws IOException {
            File tmp = tmp(name);
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[64 * 1024];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(tmp.getPath(), o);
            return new int[] {o.outWidth, o.outHeight};
        }

        @Override public void keep(String name) throws IOException {
            if (!tmp(name).renameTo(file(c, name))) throw new IOException("couldn't keep the picture");
        }

        @Override public void discard(String name) {
            tmp(name).delete();
        }
    }
}
