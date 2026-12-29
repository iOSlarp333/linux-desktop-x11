package com.termux.app;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;
import com.termux.x11.MainActivity;
import com.termux.x11.OverlayControls;

import java.io.File;

public class TerminalActivity extends Activity implements TerminalViewClient {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final File ready = new File(Bootstrap.PREFIX, "tmp/desktop-ready");
    private TerminalView terminalView, logsView;
    private Button terminalTab, logsTab, start, ctrlKey;
    private boolean showLogs, ctrl, installed;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            ready.delete();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setFitsSystemWindows(true);

        LinearLayout top = row(root);
        terminalTab = button(top, "Терминал", () -> select(false));
        logsTab = button(top, "Логи", () -> select(true));
        start = button(top, "Запустить", this::startDesktop);

        FrameLayout pages = new FrameLayout(this);
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));
        terminalView = view(pages);
        logsView = view(pages);

        LinearLayout keys = row(root);
        button(keys, "Esc", () -> send("\u001b"));
        button(keys, "Tab", () -> send("\t"));
        ctrlKey = button(keys, "Ctrl", () -> setCtrl(!ctrl));
        button(keys, "↑", () -> send("\u001b[A"));
        button(keys, "↓", () -> send("\u001b[B"));
        setContentView(root);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);

        TerminalService.activity = this;
        OverlayControls.logSource = () -> {
            TerminalSession session = TerminalService.logs;
            return session == null || session.getEmulator() == null ? ""
                    : session.getEmulator().getScreen().getTranscriptText();
        };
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

    private void startDesktop() {
        if (!installed)
            return;
        if (TerminalService.logs != null && TerminalService.logs.isRunning()) {
            openDesktop();
            return;
        }
        if (!linkStorage()) {
            toast("Разреши доступ к файлам и нажми ещё раз");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            return;
        }
        ready.delete();
        TerminalService.logs = TerminalService.create(this, "-c", "bash \"$HOME/.desktop/start.sh\"");
        logsView.attachSession(TerminalService.logs);
        select(true);
        // Give the hidden terminal view a moment to get its size: that starts the script.
        handler.postDelayed(this::openDesktop, 500);
    }

    private boolean linkStorage() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            return false;
        File dir = new File(Bootstrap.HOME, "storage");
        dir.mkdirs();
        File link = new File(dir, "downloads");
        if (!link.exists()) {
            try {
                Os.symlink(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getPath(),
                        link.getPath());
            } catch (Exception e) {
                toast("Нет доступа к Загрузкам: " + e.getMessage());
                return false;
            }
        }
        return true;
    }

    private void openDesktop() {
        hideKeyboard();
        startActivity(new Intent(this, MainActivity.class));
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
        terminalTab.setAlpha(logs ? 0.5f : 1f);
        logsTab.setAlpha(logs ? 1f : 0.5f);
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
        handler.post(poll);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(poll);
        super.onPause();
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
        ctrlKey.setAlpha(value ? 0.5f : 1f);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private void hideKeyboard() {
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(current().getWindowToken(), 0);
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private Button button(LinearLayout row, String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackgroundColor(Color.rgb(32, 32, 32));
        button.setFocusable(false);
        button.setOnClickListener(v -> action.run());
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        return button;
    }

    private TerminalView view(FrameLayout pages) {
        TerminalView view = new TerminalView(this, null);
        view.setTerminalViewClient(this);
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
