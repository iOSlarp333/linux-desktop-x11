package com.termux.app;

import android.content.Context;
import android.system.Os;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Unpacks the Termux base system on first start. */
final class Bootstrap {
    static final String FILES = "/data/data/com.termux/files";
    static final String PREFIX = FILES + "/usr";
    static final String HOME = FILES + "/home";

    static void install(Context context) throws Exception {
        new File(HOME).mkdirs();
        if (new File(PREFIX, "bin/login").exists())
            return;

        File staging = new File(FILES, "usr-staging");
        delete(staging);
        if (!staging.mkdirs())
            throw new IOException("Не удалось создать " + staging);

        List<String[]> links = new ArrayList<>();
        byte[] buffer = new byte[65536];
        try (ZipInputStream zip = new ZipInputStream(context.getAssets().open("bootstrap.zip"))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().equals("SYMLINKS.txt")) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(zip, "UTF-8"));
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String[] parts = line.split("←");
                        if (parts.length == 2)
                            links.add(parts);
                    }
                    continue;
                }
                File target = new File(staging, entry.getName());
                File parent = entry.isDirectory() ? target : target.getParentFile();
                if (!parent.isDirectory() && !parent.mkdirs())
                    throw new IOException("Не удалось создать " + parent);
                if (entry.isDirectory())
                    continue;
                try (OutputStream out = new FileOutputStream(target)) {
                    int read;
                    while ((read = zip.read(buffer)) != -1)
                        out.write(buffer, 0, read);
                }
                Os.chmod(target.getAbsolutePath(), 0700);
            }
        }
        for (String[] link : links) {
            File path = new File(staging, link[1]);
            path.getParentFile().mkdirs();
            Os.symlink(link[0], path.getAbsolutePath());
        }
        new File(staging, "tmp").mkdirs();
        delete(new File(PREFIX));
        if (!staging.renameTo(new File(PREFIX)))
            throw new IOException("Не удалось переименовать " + staging);
    }

    /** Copies the desktop start script to the home directory. */
    static void copyScript(Context context) throws IOException {
        File dir = new File(HOME, ".desktop");
        dir.mkdirs();
        try (InputStream in = context.getAssets().open("start-desktop.sh");
             OutputStream out = new FileOutputStream(new File(dir, "start.sh"))) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1)
                out.write(buffer, 0, read);
        }
    }

    private static void delete(File file) throws IOException {
        // Never follow symlinks: they may point to user files outside.
        if (file.getCanonicalFile().equals(file.getAbsoluteFile())) {
            File[] children = file.listFiles();
            if (children != null)
                for (File child : children)
                    delete(child);
        }
        file.delete();
    }
}
