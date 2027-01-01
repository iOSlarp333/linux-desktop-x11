package com.termux.app;

import android.content.Context;
import android.content.SharedPreferences;

import com.termux.x11.app.R;

/** The launcher's colour themes. The colours are also saved as numbers for the screens of the desktop itself. */
final class Look {
    static final String[] NAMES = {"Индиго", "Изумруд", "Закат", "Чёрная AMOLED", "Светлая"};
    private static final int[] STYLES = {R.style.LauncherTheme, R.style.LauncherTheme_Emerald, R.style.LauncherTheme_Sunset, R.style.LauncherTheme_Black, R.style.LauncherTheme_Light};
    private static final String[] KEYS = {"accent", "on_accent", "surface", "card", "hero", "nav", "on_surface", "muted", "ok", "error"};
    private static final int[][] COLORS = {
            {0xffb4c5ff, 0xff0b2a6f, 0xff10131c, 0xff1c2030, 0xff252c46, 0xff171a26, 0xffe4e6f4, 0xffa8adc4, 0xff7fdca0, 0xffffb4ab},
            {0xff83dbb2, 0xff00382a, 0xff0e1512, 0xff18231e, 0xff203029, 0xff141d19, 0xffe0ece5, 0xffa3b8ad, 0xff8fe388, 0xffffb4ab},
            {0xffffb68f, 0xff552000, 0xff17120f, 0xff261d18, 0xff3a2a21, 0xff201915, 0xfff3e4dc, 0xffc4aea1, 0xffa8d98a, 0xffffb4ab},
            {0xffd0bcff, 0xff381e72, 0xff000000, 0xff101014, 0xff1c1b22, 0xff08080a, 0xffebe6f2, 0xffa9a4b2, 0xff7fdca0, 0xffffb4ab},
            {0xff3f5aa9, 0xffffffff, 0xfff9f9ff, 0xffffffff, 0xffdde4ff, 0xffeceef8, 0xff191b22, 0xff5a5f72, 0xff1b7f46, 0xffba1a1a}
    };

    static int current(Context context) {
        int value = context.getSharedPreferences("look", Context.MODE_PRIVATE).getInt("theme", 0);
        return value >= 0 && value < NAMES.length ? value : 0;
    }

    static int style(Context context) {
        return STYLES[current(context)];
    }

    static void choose(Context context, int theme) {
        SharedPreferences.Editor editor = context.getSharedPreferences("look", Context.MODE_PRIVATE).edit();
        editor.putInt("theme", theme);
        for (int i = 0; i < KEYS.length; i++)
            editor.putInt(KEYS[i], COLORS[theme][i]);
        editor.commit();
    }

    /** Takes one of the ld_ colours and returns its value in the chosen theme. */
    static int color(Context context, int id) {
        int theme = current(context);
        if (id == R.color.ld_accent) return COLORS[theme][0];
        if (id == R.color.ld_on_accent) return COLORS[theme][1];
        if (id == R.color.ld_surface) return COLORS[theme][2];
        if (id == R.color.ld_card) return COLORS[theme][3];
        if (id == R.color.ld_hero) return COLORS[theme][4];
        if (id == R.color.ld_nav) return COLORS[theme][5];
        if (id == R.color.ld_on_surface) return COLORS[theme][6];
        if (id == R.color.ld_muted) return COLORS[theme][7];
        if (id == R.color.ld_ok) return COLORS[theme][8];
        if (id == R.color.ld_error) return COLORS[theme][9];
        return context.getColor(id);
    }
}
