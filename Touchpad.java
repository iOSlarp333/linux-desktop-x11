package com.termux.x11;

import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import com.termux.x11.input.InputStub;

/**
 * Touchpad behaving like Winlator: relative movement with acceleration, tap for left click,
 * two-finger tap for right click, two close fingers to scroll, and dragging by resting one
 * finger while moving another one far away from it.
 */
final class Touchpad {
    private static final float ACCELERATION = 1.5f, ACCELERATION_THRESHOLD = 6;
    private static final float TAP_TRAVEL = 10, SCROLL_FINGERS = 350, SCROLL_STEP = 100;
    private static final long TAP_MS = 200, DOUBLE_TAP_MS = 300, CLICK_MS = 30;

    private static final class Finger {
        float x, y, lastX, lastY, startX, startY;
        long down;

        float travel() {
            return (float) Math.hypot(x - startX, y - startY);
        }
    }

    private final MainActivity activity;
    private final OverlayControls overlay;
    private final float density;
    private final Finger[] fingers = new Finger[16];
    private int count;
    private float scroll, remainderX, remainderY;
    private boolean scrolling, dragging, skipTap, fromEdge;
    private long lastTapTime;

    Touchpad(MainActivity activity, OverlayControls overlay) {
        this.activity = activity;
        this.overlay = overlay;
        this.density = activity.getResources().getDisplayMetrics().density;
    }

    private boolean passing;

    /** Returns false for mouse and stylus input, which keeps the original handling. */
    boolean handle(View view, MotionEvent e) {
        if (!e.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) || e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER)
            return false;

        int action = e.getActionMasked();
        // With the Winlator controls off only the swipe from the left edge is taken here.
        if (action == MotionEvent.ACTION_DOWN)
            passing = e.getX() >= 24 * density && !activity.getSharedPreferences("overlay", 0)
                    .getBoolean("winlatorTouch", true);
        if (passing) {
            if (action == MotionEvent.ACTION_DOWN)
                release();
            return false;
        }
        int index = e.getActionIndex();
        int id = e.getPointerId(index);
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                release();
                fromEdge = e.getX() < 24 * density;
                // fall through
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (id >= fingers.length)
                    break;
                Finger finger = new Finger();
                finger.x = finger.lastX = finger.startX = e.getX(index);
                finger.y = finger.lastY = finger.startY = e.getY(index);
                finger.down = e.getEventTime();
                fingers[id] = finger;
                count++;
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) {
                    int pointer = e.getPointerId(i);
                    Finger finger = pointer < fingers.length ? fingers[pointer] : null;
                    if (finger == null)
                        continue;
                    finger.lastX = finger.x;
                    finger.lastY = finger.y;
                    finger.x = e.getX(i);
                    finger.y = e.getY(i);
                    move(view, finger);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (id < fingers.length && fingers[id] != null) {
                    up(view, fingers[id], e.getEventTime());
                    fingers[id] = null;
                    count--;
                }
                if (action == MotionEvent.ACTION_UP)
                    release();
                break;
            case MotionEvent.ACTION_CANCEL:
                release();
                break;
        }
        return true;
    }

    private Finger other(Finger finger) {
        for (Finger f : fingers)
            if (f != null && f != finger)
                return f;
        return null;
    }

    private void move(View view, Finger finger) {
        if (fromEdge || (finger.x == finger.lastX && finger.y == finger.lastY))
            return;

        Finger second = count == 2 ? other(finger) : null;
        if (second != null) {
            float scale = 1000f / Math.max(1, Math.min(view.getWidth(), view.getHeight()));
            float distance = (float) Math.hypot(finger.x - second.x, finger.y - second.y) * scale;
            if (distance < SCROLL_FINGERS && !dragging) {
                // Both fingers report, so each one contributes half of the movement.
                scroll += (finger.y - finger.lastY) / 2;
                if (Math.abs(scroll) > SCROLL_STEP / 2) {
                    activity.getLorieView().sendMouseWheelEvent(0, scroll < 0 ? 120 : -120);
                    scroll = 0;
                    scrolling = true;
                }
                return;
            }
            if (distance >= SCROLL_FINGERS && !dragging && second.travel() < TAP_TRAVEL) {
                dragging = true;
                button(InputStub.BUTTON_LEFT, true);
                return;
            }
        }
        if (scrolling || count > 2)
            return;

        float speed = overlay.sensitivity();
        float dx = (finger.x - finger.lastX) * speed, dy = (finger.y - finger.lastY) * speed;
        if (Math.abs(dx) > ACCELERATION_THRESHOLD)
            dx *= ACCELERATION;
        if (Math.abs(dy) > ACCELERATION_THRESHOLD)
            dy *= ACCELERATION;
        dx += remainderX;
        dy += remainderY;
        remainderX = dx - (int) dx;
        remainderY = dy - (int) dy;
        if ((int) dx != 0 || (int) dy != 0)
            activity.getLorieView().sendMouseEvent((int) dx, (int) dy, InputStub.BUTTON_UNDEFINED, false, true);
    }

    private void up(View view, Finger finger, long time) {
        if (fromEdge) {
            if (finger.x - finger.startX > 60 * density && Math.abs(finger.y - finger.startY) < finger.x - finger.startX)
                overlay.showMenu();
            return;
        }
        boolean tap = time - finger.down < TAP_MS && finger.travel() < TAP_TRAVEL;
        if (count == 2 && tap && !scrolling && !dragging) {
            click(view, InputStub.BUTTON_RIGHT);
            skipTap = true;
            lastTapTime = 0;
        } else if (count == 1 && tap && !skipTap && !scrolling) {
            boolean second = overlay.doubleTapRight() && lastTapTime != 0 && finger.down - lastTapTime < DOUBLE_TAP_MS;
            lastTapTime = second ? 0 : time;
            click(view, second ? InputStub.BUTTON_RIGHT : InputStub.BUTTON_LEFT);
        }
    }

    void release() {
        if (dragging)
            button(InputStub.BUTTON_LEFT, false);
        dragging = scrolling = skipTap = false;
        scroll = remainderX = remainderY = 0;
        java.util.Arrays.fill(fingers, null);
        count = 0;
    }

    private void click(View view, int code) {
        button(code, true);
        view.postDelayed(() -> button(code, false), CLICK_MS);
    }

    private void button(int code, boolean down) {
        activity.getLorieView().sendMouseEvent(0, 0, code, down, true);
    }
}
