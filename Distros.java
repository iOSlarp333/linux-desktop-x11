package com.termux.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The catalogue of distributions and desktops, and the systems the user has created. */
final class Distros {
    static final String[][] IMAGES = {
            {"debian:trixie", "Debian 13"},
            {"ubuntu:24.04", "Ubuntu 24.04"},
            {"kalilinux/kali-rolling", "Kali Linux"},
            {"fedora:latest", "Fedora"},
            {"danhunsaker/archlinuxarm:latest", "Arch Linux ARM"}};
    static final String[][] DESKTOPS = {
            {"xfce", "XFCE"},
            {"lxqt", "LXQt"},
            {"mate", "MATE"},
            {"kde", "KDE Plasma"},
            {"openbox", "Openbox"}};

    static final class System {
        String id, name, image, desktop;
        boolean gpu, fx;

        String imageName() {
            return lookup(IMAGES, image);
        }

        String desktopName() {
            return lookup(DESKTOPS, desktop);
        }

        /** Folder on shared storage, visible inside Linux as /mnt/shared. */
        File folder() {
            return new File(Environment.getExternalStorageDirectory(), "LinuxDesktop/" + id);
        }

        File rootfs() {
            return new File(Bootstrap.PREFIX, "var/lib/proot-distro/containers/" + id + "/rootfs");
        }
    }

    private static String lookup(String[][] table, String key) {
        for (String[] row : table)
            if (row[0].equals(key))
                return row[1];
        return key;
    }

    private final SharedPreferences store;

    Distros(Context context) {
        store = context.getSharedPreferences("systems", Context.MODE_PRIVATE);
        // The Debian made by earlier versions shows up as a system of its own.
        System old = new System();
        old.id = "debian";
        if (!store.contains("list") && old.rootfs().isDirectory()) {
            old.name = "Debian";
            old.image = "debian:trixie";
            old.desktop = "xfce";
            old.gpu = true;
            add(old);
        }
        // Fedora and Arch were saved without acceleration before there was a driver step for them.
        if (!store.getBoolean("gpuFedoraArch", false)) {
            List<System> list = all();
            for (System s : list)
                if (s.image.startsWith("fedora") || s.image.contains("archlinux"))
                    s.gpu = true;
            save(list);
            store.edit().putBoolean("gpuFedoraArch", true).apply();
        }
    }

    List<System> all() {
        List<System> result = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(store.getString("list", "[]"));
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.getJSONObject(i);
                System s = new System();
                s.id = o.getString("id");
                s.name = o.getString("name");
                s.image = o.getString("image");
                s.desktop = o.getString("desktop");
                s.gpu = o.getBoolean("gpu");
                s.fx = o.optBoolean("fx");
                result.add(s);
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return result;
    }

    System selected() {
        String id = store.getString("selected", "");
        List<System> list = all();
        for (System s : list)
            if (s.id.equals(id))
                return s;
        return list.isEmpty() ? null : list.get(0);
    }

    void select(String id) {
        store.edit().putString("selected", id).apply();
    }

    void add(System system) {
        List<System> list = all();
        list.add(system);
        save(list);
        select(system.id);
    }

    void setFx(String id, boolean fx) {
        List<System> list = all();
        for (System s : list)
            if (s.id.equals(id))
                s.fx = fx;
        save(list);
    }

    void remove(String id) {
        List<System> list = all();
        list.removeIf(s -> s.id.equals(id));
        save(list);
    }

    /** A container name that is not taken yet. */
    String freeId(String image) {
        String base = image.startsWith("kali") ? "kali"
                : image.contains("archlinux") ? "arch" : image.substring(0, image.indexOf(':'));
        String id = base;
        for (int n = 2; taken(id); n++)
            id = base + "-" + n;
        return id;
    }

    private boolean taken(String id) {
        for (System s : all())
            if (s.id.equals(id))
                return true;
        System probe = new System();
        probe.id = id;
        return probe.rootfs().exists();
    }

    private void save(List<System> systems) {
        JSONArray list = new JSONArray();
        try {
            for (System s : systems)
                list.put(new JSONObject().put("id", s.id).put("name", s.name).put("image", s.image)
                        .put("desktop", s.desktop).put("gpu", s.gpu).put("fx", s.fx));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        store.edit().putString("list", list.toString()).apply();
    }
}
