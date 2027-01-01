package com.termux.x11;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shown while there is no picture yet: a spinner, the current step and a way out. */
public class LoadingView extends LinearLayout {
    private final TextView title, detail;
    private long lastRead;

    static void attach(Activity activity, View stub) {
        ViewGroup group = (ViewGroup) stub;
        group.removeAllViews();
        group.setBackgroundColor(activity.getSharedPreferences("look", 0).getInt("surface", 0xff10131c));
        group.addView(new LoadingView(activity), new LayoutParams(-1, -1));
    }

    private LoadingView(Activity activity) {
        super(activity);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setPadding(dp(32), dp(16), dp(32), dp(16));

        addView(new Spinner(activity), new LayoutParams(dp(96), dp(96)));
        title = label(20, look("on_surface", 0xffe4e6f4));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        detail = label(13, look("muted", 0xffa8adc4));
        detail.setMaxLines(2);

        LinearLayout buttons = new LinearLayout(activity);
        buttons.setGravity(Gravity.CENTER);
        buttons.addView(link("Логи", "com.termux.app.TerminalActivity"));
        buttons.addView(link("Главная", "com.termux.app.HomeActivity"));
        LayoutParams below = new LayoutParams(-2, -2);
        below.topMargin = dp(16);
        addView(buttons, below);
    }

    private TextView label(int size, int color) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        LayoutParams params = new LayoutParams(-1, -2);
        params.topMargin = dp(12);
        addView(view, params);
        return view;
    }

    private TextView link(String text, String activity) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextColor(look("accent", 0xffb4c5ff));
        view.setTextSize(15);
        view.setPadding(dp(24), dp(12), dp(24), dp(12));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(look("hero", 0xff252c46));
        pill.setCornerRadius(dp(24));
        view.setBackground(pill);
        LayoutParams params = new LayoutParams(-2, -2);
        params.setMargins(dp(6), 0, dp(6), 0);
        view.setLayoutParams(params);
        view.setOnClickListener(v -> getContext().startActivity(
                new Intent().setClassName(getContext(), activity)));
        return view;
    }

    /** Takes the step names printed by the start script out of the log. */
    private void refresh() {
        String log = OverlayControls.logSource == null ? "" : OverlayControls.logSource.get();
        String step = "Запускаю Linux…", last = "";
        for (String line : log.split("\n")) {
            line = line.trim();
            if (line.isEmpty())
                continue;
            if (line.startsWith("== "))
                step = line.substring(3) + "…";
            else if (line.startsWith("ОШИБКА"))
                step = "Ошибка запуска, открой логи";
            else if (line.startsWith("[Process completed") && !step.startsWith("Ошибка"))
                step = "Система остановлена";
            last = line;
        }
        if (!step.contentEquals(title.getText()))
            title.setText(step);
        if (!last.contentEquals(detail.getText()))
            detail.setText(last);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Two arcs turning against each other. It only animates while it is on screen. */
    private class Spinner extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        Spinner(Activity activity) {
            super(activity);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            long now = SystemClock.uptimeMillis();
            if (now - lastRead > 500) {
                lastRead = now;
                post(LoadingView.this::refresh);
            }
            float stroke = dp(7);
            paint.setStrokeWidth(stroke);
            float angle = (now % 1400) * 360f / 1400;
            float sweep = 180 + 100 * (float) Math.sin(now / 450.0);
            oval.set(stroke, stroke, getWidth() - stroke, getHeight() - stroke);
            paint.setColor(look("accent", 0xffb4c5ff));
            canvas.drawArc(oval, angle, sweep, false, paint);
            oval.inset(dp(17), dp(17));
            paint.setColor(0xff7fdca0);
            canvas.drawArc(oval, -angle * 2, 110, false, paint);
            postInvalidateOnAnimation();
        }
    }

    private int look(String key, int fallback) {
        return getContext().getSharedPreferences("look", 0).getInt(key, fallback);
    }
}
