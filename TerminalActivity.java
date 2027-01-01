package com.termux.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.view.Gravity;
import android.view.animation.DecelerateInterpolator;
import android.widget.HorizontalScrollView;
import android.widget.TextView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;
import com.termux.x11.app.R;

import java.util.Properties;


public class TerminalActivity extends Activity implements TerminalViewClient {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TerminalView terminalView, logsView;
    private TextView terminalTab, logsTab, ctrlKey;
    private boolean showLogs, ctrl, installed;
    private int look;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        look = Look.current(this);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        applyColors();
        if (Look.current(this) == Look.NAMES.length - 1)
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        getWindow().setStatusBarColor(Look.color(this, R.color.ld_surface));
        getWindow().setNavigationBarColor(Look.color(this, R.color.ld_surface));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Look.color(this, R.color.ld_surface));
        root.setFitsSystemWindows(true);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(12), dp(4));
        TextView title = new TextView(this);
        title.setText("Терминал");
        title.setTextSize(24);
        title.setTextColor(Look.color(this, R.color.ld_on_surface));
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(pill("Главная", () -> startActivity(new Intent(this, HomeActivity.class))));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabs.setBackground(round(R.color.ld_nav, 26));
        terminalTab = pill("Оболочка", () -> select(false));
        logsTab = pill("Логи", () -> select(true));
        tabs.addView(terminalTab, new LinearLayout.LayoutParams(0, dp(44), 1));
        tabs.addView(logsTab, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams tabsAt = new LinearLayout.LayoutParams(-1, -2);
        tabsAt.setMargins(dp(12), dp(8), dp(12), dp(8));
        root.addView(tabs, tabsAt);

        FrameLayout pages = new FrameLayout(this);
        pages.setBackground(round(R.color.ld_card, 20));
        pages.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams pagesAt = new LinearLayout.LayoutParams(-1, 0, 1);
        pagesAt.setMargins(dp(12), 0, dp(12), 0);
        root.addView(pages, pagesAt);
        terminalView = view(pages);
        logsView = view(pages);

        HorizontalScrollView keyScroll = new HorizontalScrollView(this);
        keyScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout keys = new LinearLayout(this);
        keys.setPadding(dp(8), dp(8), dp(8), dp(8));
        keyScroll.addView(keys);
        key(keys, "Esc", () -> send("\u001b"));
        key(keys, "Tab", () -> send("\t"));
        ctrlKey = key(keys, "Ctrl", () -> setCtrl(!ctrl));
        key(keys, "↑", () -> send("\u001b[A"));
        key(keys, "↓", () -> send("\u001b[B"));
        key(keys, "←", () -> send("\u001b[D"));
        key(keys, "→", () -> send("\u001b[C"));
        key(keys, "/", () -> send("/"));
        key(keys, "-", () -> send("-"));
        key(keys, "|", () -> send("|"));
        key(keys, "Вставить", () -> paste(current().getCurrentSession()));
        root.addView(keyScroll, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        // The page slides up softly when the screen opens.
        pages.setAlpha(0);
        pages.setTranslationY(dp(24));
        pages.animate().alpha(1).translationY(0).setDuration(280).setInterpolator(new DecelerateInterpolator()).start();

        TerminalService.activity = this;
        select(false);
        toast("Готовлю систему…");
        new Thread(() -> {
            try {
                Bootstrap.install(getApplicationContext());
                Bootstrap.copyScript(getApplicationContext());
                handler.post(this::onInstalled);
            } catch (Exception e) {
                handler.post(() -> toast("Ошибка установки: " + e.getMessage()));
            }
        }).start();
    }

    private void onInstalled() {
        if (isDestroyed())
            return;
        installed = true;
        Intent service = new Intent(this, TerminalService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            startForegroundService(service);
        else
            startService(service);
        if (TerminalService.terminal == null)
            TerminalService.terminal = TerminalService.create(this);
        terminalView.attachSession(TerminalService.terminal);
        if (TerminalService.logs != null)
            logsView.attachSession(TerminalService.logs);
    }

    private void select(boolean logs) {
        showLogs = logs;
        TerminalSession session = TerminalService.terminal;
        if (!logs && installed && session != null && !session.isRunning()) {
            TerminalService.terminal = TerminalService.create(this);
            terminalView.attachSession(TerminalService.terminal);
        }
        // INVISIBLE, not GONE: a session only starts once its view has a size.
        terminalView.setVisibility(logs ? View.INVISIBLE : View.VISIBLE);
        logsView.setVisibility(logs ? View.VISIBLE : View.INVISIBLE);
        highlight(terminalTab, !logs);
        highlight(logsTab, logs);
        current().setAlpha(0.2f);
        current().animate().alpha(1).setDuration(180).start();
        current().requestFocus();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra("logs", false))
            select(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (look != Look.current(this)) {
            recreate();
            return;
        }
        TerminalService.activity = this;
        if (installed && TerminalService.logs != null)
            logsView.attachSession(TerminalService.logs);
    }

    @Override
    protected void onDestroy() {
        if (TerminalService.activity == this)
            TerminalService.activity = null;
        super.onDestroy();
    }

    private TerminalView current() {
        return showLogs ? logsView : terminalView;
    }

    void refresh(TerminalSession session) {
        if (session == TerminalService.terminal)
            terminalView.onScreenUpdated();
        else if (session == TerminalService.logs)
            logsView.onScreenUpdated();
    }

    void copy(String text) {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("terminal", text));
    }

    void paste(TerminalSession session) {
        ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
        if (session != null && session.getEmulator() != null && clip != null && clip.getItemCount() > 0)
            session.getEmulator().paste(clip.getItemAt(0).coerceToText(this).toString());
    }

    private void send(String text) {
        TerminalSession session = current().getCurrentSession();
        if (session != null)
            session.write(text);
    }

    private void setCtrl(boolean value) {
        ctrl = value;
        highlight(ctrlKey, value);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private void hideKeyboard() {
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(current().getWindowToken(), 0);
    }

    /** The terminal takes the launcher's colours. */
    private void applyColors() {
        Properties colors = new Properties();
        String[][] scheme = {{"background", hex(R.color.ld_card)}, {"foreground", hex(R.color.ld_on_surface)}, {"cursor", hex(R.color.ld_accent)},
                {"color0", "#2a2f45"}, {"color1", "#ffb4ab"}, {"color2", "#7fdca0"}, {"color3", "#f2d58a"},
                {"color4", "#9fb4ff"}, {"color5", "#d7b4ff"}, {"color6", "#8ad8e6"}, {"color7", hex(R.color.ld_on_surface)},
                {"color8", "#777d99"}};
        for (String[] color : scheme)
            colors.put(color[0], color[1]);
        TerminalColors.COLOR_SCHEME.updateWith(colors);
        for (TerminalSession session : new TerminalSession[]{TerminalService.terminal, TerminalService.logs})
            if (session != null && session.getEmulator() != null)
                session.getEmulator().mColors.reset();
    }

    private String hex(int color) {
        return String.format("#%06x", Look.color(this, color) & 0xffffff);
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Look.color(this, color));
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private TextView pill(String text, Runnable action) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(15);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(18), dp(10), dp(18), dp(10));
        view.setFocusable(false);
        highlight(view, false);
        view.setOnClickListener(v -> {
            v.animate().cancel();
            v.setScaleX(0.92f);
            v.setScaleY(0.92f);
            v.animate().scaleX(1).scaleY(1).setDuration(160).start();
            action.run();
        });
        return view;
    }

    private TextView key(LinearLayout row, String text, Runnable action) {
        TextView view = pill(text, action);
        view.setMinWidth(dp(52));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(44));
        params.setMargins(dp(3), 0, dp(3), 0);
        row.addView(view, params);
        return view;
    }

    private void highlight(TextView view, boolean on) {
        view.setBackground(round(on ? R.color.ld_accent : R.color.ld_hero, 22));
        view.setTextColor(Look.color(this, on ? R.color.ld_on_accent : R.color.ld_on_surface));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TerminalView view(FrameLayout pages) {
        TerminalView view = new TerminalView(this, null);
        view.setTerminalViewClient(this);
        view.setBackgroundColor(Look.color(this, R.color.ld_card));
        view.setTextSize(Math.round(13 * getResources().getDisplayMetrics().scaledDensity));
        view.setFocusable(true);
        view.setFocusableInTouchMode(true);
        pages.addView(view, new FrameLayout.LayoutParams(-1, -1));
        return view;
    }

    @Override public float onScale(float scale) { return 1f; }
    @Override public void onSingleTapUp(MotionEvent e) {
        current().requestFocus();
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(current(), 0);
    }
    @Override public boolean shouldBackButtonBeMappedToEscape() { return false; }
    @Override public boolean shouldEnforceCharBasedInput() { return true; }
    @Override public boolean shouldUseCtrlSpaceWorkaround() { return false; }
    @Override public boolean isTerminalViewSelected() { return true; }
    @Override public void copyModeChanged(boolean copyMode) {}
    @Override public boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession session) { return false; }
    @Override public boolean onKeyUp(int keyCode, KeyEvent e) { return keyCode == KeyEvent.KEYCODE_BACK && super.onKeyUp(keyCode, e); }
    @Override public boolean onLongPress(MotionEvent event) { return false; }
    @Override public boolean readControlKey() {
        boolean value = ctrl;
        if (value) setCtrl(false);
        return value;
    }
    @Override public boolean readAltKey() { return false; }
    @Override public boolean readShiftKey() { return false; }
    @Override public boolean readFnKey() { return false; }
    @Override public boolean onCodePoint(int codePoint, boolean ctrlDown, TerminalSession session) { return false; }
    @Override public void onEmulatorSet() {}
    @Override public void logError(String tag, String message) {}
    @Override public void logWarn(String tag, String message) {}
    @Override public void logInfo(String tag, String message) {}
    @Override public void logDebug(String tag, String message) {}
    @Override public void logVerbose(String tag, String message) {}
    @Override public void logStackTraceWithMessage(String tag, String message, Exception e) {}
    @Override public void logStackTrace(String tag, Exception e) {}
}
