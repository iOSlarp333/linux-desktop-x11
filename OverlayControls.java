package com.termux.x11;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.termux.x11.input.InputStub;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** On-screen button layouts and the left edge swipe menu. */
final class OverlayControls {
    private static final String[] NAMES = {"Без кнопок", "Мышь", "Клавиши", "Игры"};
    private final MainActivity activity;
    private final ViewGroup root;
    private final SharedPreferences store;
    private final List<View> buttons = new ArrayList<>();
    private final List<Runnable> releases = new ArrayList<>();
    private final float density;
    private float startX, startY;
    private boolean tracking;

    OverlayControls(MainActivity activity, ViewGroup root) {
        this.activity = activity;
        this.root = root;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.store = activity.getSharedPreferences("overlay", Context.MODE_PRIVATE);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                v.setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, dp(32), b - t)));
        });
        show(store.getInt("layout", 0));
    }

    private int dp(int value) {
        return Math.round(value * density);
    }

    /** Returns true while a gesture that started at the left edge is in progress. */
    boolean handleEdgeSwipe(MotionEvent e) {
        if (!e.isFromSource(android.view.InputDevice.SOURCE_TOUCHSCREEN))
            return false;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            tracking = e.getX() < dp(24);
            startX = e.getX();
            startY = e.getY();
            return tracking;
        }
        if (!tracking)
            return false;
        if (action == MotionEvent.ACTION_UP) {
            tracking = false;
            if (e.getX() - startX > dp(60) && Math.abs(e.getY() - startY) < e.getX() - startX)
                showMenu();
        } else if (action == MotionEvent.ACTION_CANCEL) {
            tracking = false;
        }
        return true;
    }

    private void showMenu() {
        String[] items = {NAMES[0], NAMES[1], NAMES[2], NAMES[3], "Клавиатура телефона", "Настройки"};
        new AlertDialog.Builder(activity)
                .setTitle("Управление")
                .setItems(items, (d, which) -> {
                    if (which < NAMES.length) {
                        store.edit().putInt("layout", which).apply();
                        show(which);
                    } else if (which == NAMES.length) {
                        LorieView view = activity.getLorieView();
                        view.postDelayed(() -> {
                            view.requestFocus();
                            view.setKeyboardVisible(true);
                        }, 300);
                    } else {
                        activity.startActivity(new Intent(activity, LoriePreferences.class).setAction(Intent.ACTION_MAIN));
                    }
                })
                .show();
    }

    /** Releases everything that is still held, e.g. when the app loses focus. */
    void releaseAll() {
        for (Runnable release : releases)
            release.run();
    }

    private void show(int layout) {
        releaseAll();
        for (View v : buttons)
            root.removeView(v);
        buttons.clear();
        releases.clear();

        int left = Gravity.BOTTOM | Gravity.LEFT, right = Gravity.BOTTOM | Gravity.RIGHT;
        if (layout == 1) {
            mouse("ЛКМ", InputStub.BUTTON_LEFT, right, 92, 24);
            mouse("ПКМ", InputStub.BUTTON_RIGHT, right, 24, 24);
            wheel("▲", -120, right, 24, 160);
            wheel("▼", 120, right, 24, 92);
        } else if (layout == 2) {
            key("Esc", KeyEvent.KEYCODE_ESCAPE, left, 24, 92);
            key("Tab", KeyEvent.KEYCODE_TAB, left, 92, 92);
            key("Ctrl", KeyEvent.KEYCODE_CTRL_LEFT, left, 24, 24);
            key("Alt", KeyEvent.KEYCODE_ALT_LEFT, left, 92, 24);
            key("Super", KeyEvent.KEYCODE_META_LEFT, left, 160, 24);
            key("Enter", KeyEvent.KEYCODE_ENTER, right, 24, 24);
        } else if (layout == 3) {
            key("W", KeyEvent.KEYCODE_W, left, 92, 160);
            key("A", KeyEvent.KEYCODE_A, left, 24, 92);
            key("S", KeyEvent.KEYCODE_S, left, 92, 92);
            key("D", KeyEvent.KEYCODE_D, left, 160, 92);
            key("Shift", KeyEvent.KEYCODE_SHIFT_LEFT, left, 24, 24);
            key("Ctrl", KeyEvent.KEYCODE_CTRL_LEFT, left, 92, 24);
            key("␣", KeyEvent.KEYCODE_SPACE, right, 24, 24);
            key("E", KeyEvent.KEYCODE_E, right, 92, 24);
            mouse("ЛКМ", InputStub.BUTTON_LEFT, right, 92, 92);
            mouse("ПКМ", InputStub.BUTTON_RIGHT, right, 24, 92);
        }
    }

    private void key(String label, int code, int gravity, int x, int y) {
        add(label, gravity, x, y,
                () -> activity.getLorieView().sendKeyEvent(0, code, true),
                () -> activity.getLorieView().sendKeyEvent(0, code, false));
    }

    private void mouse(String label, int button, int gravity, int x, int y) {
        add(label, gravity, x, y,
                () -> activity.getLorieView().sendMouseEvent(0, 0, button, true, true),
                () -> activity.getLorieView().sendMouseEvent(0, 0, button, false, true));
    }

    private void wheel(String label, int delta, int gravity, int x, int y) {
        add(label, gravity, x, y, () -> activity.getLorieView().sendMouseWheelEvent(0, delta), () -> {});
    }

    @SuppressLint("ClickableViewAccessibility")
    private void add(String label, int gravity, int x, int y, Runnable press, Runnable release) {
        TextView button = new TextView(activity);
        button.setText(label);
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(0x66000000);
        background.setStroke(dp(1), 0x99FFFFFF);
        button.setBackground(background);

        boolean[] held = {false};
        Runnable up = () -> {
            if (held[0]) {
                held[0] = false;
                button.setAlpha(1f);
                release.run();
            }
        };
        button.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                held[0] = true;
                v.setAlpha(0.5f);
                press.run();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                up.run();
            }
            return true;
        });

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(60), dp(60), gravity);
        if ((gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.LEFT)
            params.leftMargin = dp(x);
        else
            params.rightMargin = dp(x);
        params.bottomMargin = dp(y);
        root.addView(button, params);
        buttons.add(button);
        releases.add(up);
    }
}
