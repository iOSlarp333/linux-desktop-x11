package com.termux.x11;

import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import com.termux.x11.input.InputStub;

/**
 * Winlator-like touchpad: move one finger to move the cursor, tap for left click,
 * double tap for right click, two-finger drag to scroll, hold to drag.
 */
final class Touchpad {
    private static final float SENSITIVITY = 1.3f;
    private static final long TAP_MS = 300, DOUBLE_TAP_MS = 300, HOLD_MS = 450, CLICK_MS = 30;

    private final MainActivity activity;
    private final OverlayControls overlay;
    private final float density, slop;
    private float anchorX, anchorY, lastX, lastY, downX, downY;
    private long downTime, lastTapTime;
    private int fingers;
    private boolean moved, dragging, fromEdge;
    private Runnable hold;
    private View view;

    Touchpad(MainActivity activity, OverlayControls overlay) {
        this.activity = activity;
        this.overlay = overlay;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.slop = ViewConfiguration.get(activity).getScaledTouchSlop();
    }

    /** Returns false for mouse and stylus input, which keeps the original handling. */
    boolean handle(View v, MotionEvent e) {
        if (!e.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) || e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER)
            return false;

        int action = e.getActionMasked();
        int skip = action == MotionEvent.ACTION_POINTER_UP ? e.getActionIndex() : -1;
        float x = 0, y = 0;
        int count = 0;
        for (int i = 0; i < e.getPointerCount(); i++) {
            if (i == skip)
                continue;
            x += e.getX(i);
            y += e.getY(i);
            count++;
        }
        x /= count;
        y /= count;

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                release();
                view = v;
                downX = anchorX = lastX = x;
                downY = anchorY = lastY = y;
                downTime = e.getEventTime();
                fingers = 1;
                moved = false;
                fromEdge = x < 24 * density;
                if (!fromEdge) {
                    hold = () -> {
                        hold = null;
                        dragging = true;
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        button(InputStub.BUTTON_LEFT, true);
                    };
                    v.postDelayed(hold, HOLD_MS);
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                fingers = Math.max(fingers, count);
                cancelHold();
                anchorX = lastX = x;
                anchorY = lastY = y;
                break;
            case MotionEvent.ACTION_POINTER_UP:
                anchorX = lastX = x;
                anchorY = lastY = y;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!moved && Math.hypot(x - anchorX, y - anchorY) > slop) {
                    moved = true;
                    cancelHold();
                    lastX = x;
                    lastY = y;
                }
                if (moved || dragging) {
                    if (count == 1 && fingers == 1 && !fromEdge)
                        activity.getLorieView().sendMouseEvent((x - lastX) * SENSITIVITY, (y - lastY) * SENSITIVITY,
                                InputStub.BUTTON_UNDEFINED, false, true);
                    else if (count == 2)
                        activity.getLorieView().sendMouseWheelEvent(lastX - x, lastY - y);
                    lastX = x;
                    lastY = y;
                }
                break;
            case MotionEvent.ACTION_UP:
                boolean wasDragging = dragging;
                release();
                if (wasDragging)
                    break;
                if (fromEdge && x - downX > 60 * density && Math.abs(y - downY) < x - downX)
                    overlay.showMenu();
                else if (!moved && e.getEventTime() - downTime < TAP_MS)
                {
                    if (fingers != 1)
                        break;
                    boolean second = lastTapTime != 0 && downTime - lastTapTime < DOUBLE_TAP_MS;
                    lastTapTime = second ? 0 : e.getEventTime();
                    click(second ? InputStub.BUTTON_RIGHT : InputStub.BUTTON_LEFT);
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                release();
                break;
        }
        return true;
    }

    void release() {
        cancelHold();
        if (dragging) {
            dragging = false;
            button(InputStub.BUTTON_LEFT, false);
        }
    }

    private void cancelHold() {
        if (hold != null) {
            view.removeCallbacks(hold);
            hold = null;
        }
    }

    private void click(int code) {
        button(code, true);
        view.postDelayed(() -> button(code, false), CLICK_MS);
    }

    private void button(int code, boolean down) {
        activity.getLorieView().sendMouseEvent(0, 0, code, down, true);
    }
}
