package com.termux.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Keeps the shell sessions alive while the desktop is on screen. */
public class TerminalService extends Service {
    static TerminalSession terminal, logs;
    static TerminalActivity activity;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(new NotificationChannel("shell", "Linux", NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(this, "shell");
        } else {
            builder = new Notification.Builder(this);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, TerminalActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        startForeground(2001, builder.setContentTitle("Linux Desktop работает")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(open)
                .build());
        return START_NOT_STICKY;
    }

    static TerminalSession create(android.content.Context context, String... command) {
        List<String> env = new ArrayList<>();
        for (Map.Entry<String, String> entry : System.getenv().entrySet()) {
            String key = entry.getKey();
            if (!key.equals("HOME") && !key.equals("PATH") && !key.equals("TMPDIR"))
                env.add(key + "=" + entry.getValue());
        }
        env.add("HOME=" + Bootstrap.HOME);
        env.add("PREFIX=" + Bootstrap.PREFIX);
        env.add("PATH=" + Bootstrap.PREFIX + "/bin");
        env.add("TMPDIR=" + Bootstrap.PREFIX + "/tmp");
        env.add("LANG=en_US.UTF-8");
        env.add("TERM=xterm-256color");
        env.add("COLORTERM=truecolor");
        env.add("TERMUX_VERSION=0.118.3");
        env.add("LINUX_APK=" + context.getPackageCodePath());

        String[] args = new String[command.length + 1];
        args[0] = "login";
        System.arraycopy(command, 0, args, 1, command.length);
        return new TerminalSession(Bootstrap.PREFIX + "/bin/login", Bootstrap.HOME, args,
                env.toArray(new String[0]), 4000, new Client());
    }

    /** Forwards session events to whatever activity is currently alive. */
    private static final class Client implements TerminalSessionClient {
        @Override public void onTextChanged(TerminalSession session) {
            if (activity != null) activity.refresh(session);
        }
        @Override public void onTitleChanged(TerminalSession session) {}
        @Override public void onSessionFinished(TerminalSession session) {
            if (activity != null) activity.refresh(session);
        }
        @Override public void onCopyTextToClipboard(TerminalSession session, String text) {
            if (activity != null) activity.copy(text);
        }
        @Override public void onPasteTextFromClipboard(TerminalSession session) {
            if (activity != null) activity.paste(session);
        }
        @Override public void onBell(TerminalSession session) {}
        @Override public void onColorsChanged(TerminalSession session) {}
        @Override public void onTerminalCursorStateChange(boolean state) {}
        @Override public void setTerminalShellPid(TerminalSession session, int pid) {}
        @Override public Integer getTerminalCursorStyle() { return null; }
        @Override public void logError(String tag, String message) {}
        @Override public void logWarn(String tag, String message) {}
        @Override public void logInfo(String tag, String message) {}
        @Override public void logDebug(String tag, String message) {}
        @Override public void logVerbose(String tag, String message) {}
        @Override public void logStackTraceWithMessage(String tag, String message, Exception e) {}
        @Override public void logStackTrace(String tag, Exception e) {}
        @Override public boolean hasLogLevelDebug() { return false; }
        @Override public boolean hasLogLevelVerbose() { return false; }
    }
}
