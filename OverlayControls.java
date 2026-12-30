package com.termux.x11;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.termux.x11.input.InputStub;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/** On-screen button presets with an editor, the side menu and the log overlay. */
public final class OverlayControls {
    /** Set by the terminal screen; returns the text of the startup log. */
    public static Supplier<String> logSource;

    private static final int KEY = 0, MOUSE = 1, WHEEL = 2;

    private final MainActivity activity;
    private final ViewGroup root;
    private final SharedPreferences store;
    private final float density;
    private final List<View> buttons = new ArrayList<>();
    private final List<Runnable> releases = new ArrayList<>();
    private final TextView log;
    private JSONArray presets;
    private int current;
    private boolean editing;
    private JSONObject selected;
    private LinearLayout toolbar;

    OverlayControls(MainActivity activity, ViewGroup root) {
        this.activity = activity;
        this.root = root;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.store = activity.getSharedPreferences("overlay", Context.MODE_PRIVATE);
        load();

        log = new TextView(activity);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextSize(10);
        log.setTextColor(0xEEFFFFFF);
        log.setBackgroundColor(0x66000000);
        log.setGravity(Gravity.BOTTOM);
        log.setPadding(dp(6), dp(4), dp(6), dp(4));
        root.addView(log, new FrameLayout.LayoutParams(-1, dp(220), Gravity.TOP));
        updateLog.run();

        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                v.setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, dp(32), b - t)));
            if (r - l != or - ol || b - t != ob - ot)
                v.post(this::show);
        });
    }

    private int dp(int value) {
        return Math.round(value * density);
    }

    boolean doubleTapRight() {
        return store.getBoolean("doubleTapRight", true);
    }

    float sensitivity() {
        return store.getInt("speed", 100) / 100f;
    }

    private final Runnable updateLog = new Runnable() {
        @Override public void run() {
            boolean visible = store.getBoolean("log", true) && logSource != null;
            log.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (visible) {
                String[] lines = logSource.get().split("\n");
                log.setText(String.join("\n", Arrays.copyOfRange(lines, Math.max(0, lines.length - 16), lines.length)));
            }
            log.postDelayed(this, 1000);
        }
    };

    // Presets

    private void load() {
        current = store.getInt("current", 0);
        try {
            presets = new JSONArray(store.getString("presets", ""));
        } catch (JSONException e) {
            presets = defaults();
        }
        if (current < 0 || current >= presets.length())
            current = 0;
    }

    private void save() {
        store.edit().putString("presets", presets.toString()).putInt("current", current).apply();
    }

    private static JSONObject button(String label, int type, int code, double x, double y) {
        try {
            return new JSONObject().put("label", label).put("type", type).put("code", code)
                    .put("x", x).put("y", y).put("size", 60);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JSONObject preset(String name, JSONObject... items) {
        try {
            return new JSONObject().put("name", name).put("buttons", new JSONArray(Arrays.asList(items)));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JSONArray defaults() {
        return new JSONArray(Arrays.asList(
                preset("Без кнопок"),
                preset("Мышь",
                        button("ЛКМ", MOUSE, InputStub.BUTTON_LEFT, .70, .90),
                        button("ПКМ", MOUSE, InputStub.BUTTON_RIGHT, .90, .90),
                        button("▲", WHEEL, -120, .90, .70),
                        button("▼", WHEEL, 120, .90, .80)),
                preset("Клавиши",
                        button("Esc", KEY, KeyEvent.KEYCODE_ESCAPE, .10, .80),
                        button("Tab", KEY, KeyEvent.KEYCODE_TAB, .28, .80),
                        button("Ctrl", KEY, KeyEvent.KEYCODE_CTRL_LEFT, .10, .90),
                        button("Alt", KEY, KeyEvent.KEYCODE_ALT_LEFT, .28, .90),
                        button("Super", KEY, KeyEvent.KEYCODE_META_LEFT, .46, .90),
                        button("Enter", KEY, KeyEvent.KEYCODE_ENTER, .90, .90)),
                preset("Игры",
                        button("W", KEY, KeyEvent.KEYCODE_W, .28, .72),
                        button("A", KEY, KeyEvent.KEYCODE_A, .10, .80),
                        button("S", KEY, KeyEvent.KEYCODE_S, .28, .80),
                        button("D", KEY, KeyEvent.KEYCODE_D, .46, .80),
                        button("Shift", KEY, KeyEvent.KEYCODE_SHIFT_LEFT, .10, .90),
                        button("␣", KEY, KeyEvent.KEYCODE_SPACE, .90, .90),
                        button("ЛКМ", MOUSE, InputStub.BUTTON_LEFT, .70, .80),
                        button("ПКМ", MOUSE, InputStub.BUTTON_RIGHT, .90, .80))));
    }

    private JSONArray items() {
        return presets.optJSONObject(current).optJSONArray("buttons");
    }

    // Menu

    void showMenu() {
        String[] menu = {"Выбрать пресет", "Редактировать пресет", "Новый пресет", "Удалить пресет",
                "Клавиатура телефона",
                "Логи поверх экрана: " + (store.getBoolean("log", true) ? "вкл" : "выкл"),
                "Двойной тап = ПКМ: " + (doubleTapRight() ? "вкл" : "выкл"),
                "Скорость курсора: " + store.getInt("speed", 100) + "%",
                "Настройки", "Терминал", "Главный экран"};
        new AlertDialog.Builder(activity).setTitle("Управление").setItems(menu, (d, which) -> {
            switch (which) {
                case 0: choosePreset(); break;
                case 1: setEditing(true); break;
                case 2: newPreset(); break;
                case 3: deletePreset(); break;
                case 4: {
                    LorieView view = activity.getLorieView();
                    view.postDelayed(() -> {
                        view.requestFocus();
                        view.setKeyboardVisible(true);
                    }, 300);
                    break;
                }
                case 5: store.edit().putBoolean("log", !store.getBoolean("log", true)).apply(); break;
                case 6: store.edit().putBoolean("doubleTapRight", !doubleTapRight()).apply(); break;
                case 7: chooseSpeed(); break;
                case 8:
                    activity.startActivity(new Intent(activity, LoriePreferences.class).setAction(Intent.ACTION_MAIN));
                    break;
                default:
                    activity.startActivity(new Intent()
                            .setClassName(activity, which == 9 ? "com.termux.app.TerminalActivity" : "com.termux.app.HomeActivity")
                            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            }
        }).show();
    }

    private void choosePreset() {
        String[] names = new String[presets.length()];
        for (int i = 0; i < names.length; i++)
            names[i] = presets.optJSONObject(i).optString("name");
        new AlertDialog.Builder(activity).setTitle("Пресет").setSingleChoiceItems(names, current, (d, which) -> {
            setEditing(false);
            current = which;
            save();
            show();
            d.dismiss();
        }).show();
    }

    private void newPreset() {
        EditText name = new EditText(activity);
        name.setInputType(InputType.TYPE_CLASS_TEXT);
        name.setText("Мой пресет " + (presets.length() - 3));
        new AlertDialog.Builder(activity).setTitle("Название пресета").setView(name)
                .setPositiveButton("Создать", (d, w) -> {
                    presets.put(preset(name.getText().toString()));
                    current = presets.length() - 1;
                    save();
                    setEditing(true);
                })
                .setNegativeButton("Отмена", null).show();
    }

    private void deletePreset() {
        if (current == 0) {
            new AlertDialog.Builder(activity).setMessage("Пресет «Без кнопок» удалить нельзя.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        new AlertDialog.Builder(activity)
                .setMessage("Удалить пресет «" + presets.optJSONObject(current).optString("name") + "»?")
                .setPositiveButton("Удалить", (d, w) -> {
                    setEditing(false);
                    presets.remove(current);
                    current = 0;
                    save();
                    show();
                })
                .setNegativeButton("Отмена", null).show();
    }

    private void chooseSpeed() {
        String[] values = {"50", "75", "100", "125", "150", "200", "250"};
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++)
            labels[i] = values[i] + "%";
        new AlertDialog.Builder(activity).setTitle("Скорость курсора").setItems(labels,
                (d, which) -> store.edit().putInt("speed", Integer.parseInt(values[which])).apply()).show();
    }

    // Editor

    private void setEditing(boolean value) {
        editing = value;
        selected = null;
        if (toolbar != null) {
            root.removeView(toolbar);
            toolbar = null;
        }
        if (value) {
            toolbar = new LinearLayout(activity);
            tool("+ Кнопка", this::addButton);
            tool("Меньше", () -> resize(-8));
            tool("Больше", () -> resize(8));
            tool("Убрать", this::removeSelected);
            tool("Готово", () -> {
                save();
                setEditing(false);
            });
            root.addView(toolbar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        }
        show();
    }

    private void tool(String text, Runnable action) {
        Button button = new Button(activity);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(12);
        button.setOnClickListener(v -> action.run());
        toolbar.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void addButton() {
        List<String> names = new ArrayList<>();
        List<int[]> codes = new ArrayList<>();
        String[] special = {"ЛКМ", "ПКМ", "СКМ", "▲", "▼", "Esc", "Tab", "Enter", "␣", "⌫", "Del", "Shift", "Ctrl",
                "Alt", "Super", "↑", "↓", "←", "→", "Home", "End", "PgUp", "PgDn"};
        int[][] values = {{MOUSE, InputStub.BUTTON_LEFT}, {MOUSE, InputStub.BUTTON_RIGHT}, {MOUSE, InputStub.BUTTON_MIDDLE},
                {WHEEL, -120}, {WHEEL, 120}, {KEY, KeyEvent.KEYCODE_ESCAPE}, {KEY, KeyEvent.KEYCODE_TAB},
                {KEY, KeyEvent.KEYCODE_ENTER}, {KEY, KeyEvent.KEYCODE_SPACE}, {KEY, KeyEvent.KEYCODE_DEL},
                {KEY, KeyEvent.KEYCODE_FORWARD_DEL}, {KEY, KeyEvent.KEYCODE_SHIFT_LEFT}, {KEY, KeyEvent.KEYCODE_CTRL_LEFT},
                {KEY, KeyEvent.KEYCODE_ALT_LEFT}, {KEY, KeyEvent.KEYCODE_META_LEFT}, {KEY, KeyEvent.KEYCODE_DPAD_UP},
                {KEY, KeyEvent.KEYCODE_DPAD_DOWN}, {KEY, KeyEvent.KEYCODE_DPAD_LEFT}, {KEY, KeyEvent.KEYCODE_DPAD_RIGHT},
                {KEY, KeyEvent.KEYCODE_MOVE_HOME}, {KEY, KeyEvent.KEYCODE_MOVE_END}, {KEY, KeyEvent.KEYCODE_PAGE_UP},
                {KEY, KeyEvent.KEYCODE_PAGE_DOWN}};
        names.addAll(Arrays.asList(special));
        codes.addAll(Arrays.asList(values));
        for (char c = 'A'; c <= 'Z'; c++) {
            names.add(String.valueOf(c));
            codes.add(new int[] {KEY, KeyEvent.KEYCODE_A + c - 'A'});
        }
        for (char c = '0'; c <= '9'; c++) {
            names.add(String.valueOf(c));
            codes.add(new int[] {KEY, KeyEvent.KEYCODE_0 + c - '0'});
        }
        for (int f = 1; f <= 12; f++) {
            names.add("F" + f);
            codes.add(new int[] {KEY, KeyEvent.KEYCODE_F1 + f - 1});
        }
        new AlertDialog.Builder(activity).setTitle("Новая кнопка").setItems(names.toArray(new String[0]), (d, which) -> {
            selected = button(names.get(which), codes.get(which)[0], codes.get(which)[1], .5, .5);
            items().put(selected);
            save();
            show();
        }).show();
    }

    private void resize(int step) {
        if (selected == null)
            return;
        try {
            selected.put("size", Math.max(36, Math.min(132, selected.optInt("size", 60) + step)));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        save();
        show();
    }

    private void removeSelected() {
        JSONArray list = items();
        for (int i = 0; i < list.length(); i++)
            if (list.optJSONObject(i) == selected) {
                list.remove(i);
                break;
            }
        selected = null;
        save();
        show();
    }

    // Buttons

    /** Releases everything that is still held, e.g. when the app loses focus. */
    void releaseAll() {
        for (Runnable release : releases)
            release.run();
    }

    private void show() {
        releaseAll();
        for (View v : buttons)
            root.removeView(v);
        buttons.clear();
        releases.clear();
        JSONArray list = items();
        for (int i = 0; i < list.length(); i++)
            add(list.optJSONObject(i));
        if (toolbar != null)
            toolbar.bringToFront();
    }

    private void press(JSONObject item, boolean down) {
        LorieView view = activity.getLorieView();
        int code = item.optInt("code");
        switch (item.optInt("type")) {
            case KEY: view.sendKeyEvent(0, code, down); break;
            case MOUSE: view.sendMouseEvent(0, 0, code, down, true); break;
            default: if (down) view.sendMouseWheelEvent(0, code);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void add(JSONObject item) {
        int size = dp(item.optInt("size", 60));
        TextView button = new TextView(activity);
        button.setText(item.optString("label"));
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(0x66000000);
        background.setStroke(dp(item == selected ? 3 : 1), item == selected ? Color.YELLOW : 0x99FFFFFF);
        button.setBackground(background);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.LEFT);
        params.leftMargin = (int) (item.optDouble("x") * root.getWidth()) - size / 2;
        params.topMargin = (int) (item.optDouble("y") * root.getHeight()) - size / 2;

        boolean[] held = {false};
        float[] last = new float[2];
        Runnable up = () -> {
            if (held[0]) {
                held[0] = false;
                button.setAlpha(1f);
                press(item, false);
            }
        };
        button.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            if (editing) {
                if (action == MotionEvent.ACTION_DOWN) {
                    selected = item;
                    background.setStroke(dp(3), Color.YELLOW);
                } else if (action == MotionEvent.ACTION_MOVE) {
                    params.leftMargin += (int) (e.getRawX() - last[0]);
                    params.topMargin += (int) (e.getRawY() - last[1]);
                    v.setLayoutParams(params);
                } else if (action == MotionEvent.ACTION_UP) {
                    try {
                        item.put("x", Math.max(.03, Math.min(.97, (params.leftMargin + size / 2.0) / root.getWidth())));
                        item.put("y", Math.max(.03, Math.min(.97, (params.topMargin + size / 2.0) / root.getHeight())));
                    } catch (JSONException ex) {
                        throw new IllegalStateException(ex);
                    }
                    save();
                    show();
                }
                last[0] = e.getRawX();
                last[1] = e.getRawY();
            } else if (action == MotionEvent.ACTION_DOWN) {
                held[0] = true;
                v.setAlpha(0.5f);
                press(item, true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                up.run();
            }
            return true;
        });

        root.addView(button, params);
        buttons.add(button);
        releases.add(up);
    }
}
