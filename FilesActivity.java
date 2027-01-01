package com.termux.app;

import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.x11.app.R;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;

/**
 * Files of the phone and of one Linux system side by side: copy, move, rename, delete, set wallpaper.
 * Links are never followed by copy and delete, otherwise deleting a link could empty what it points to.
 */
public class FilesActivity extends AppCompatActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Distros.System system;
    private File phone, rootfs, dir;
    private File clipboard;
    private boolean move, busy;
    private LinearLayout list, actions;
    private ScrollView scroll;
    private TextView path;

    @Override
    protected void onCreate(Bundle state) {
        setTheme(Look.style(this));
        super.onCreate(state);
        String id = getIntent().getStringExtra("id");
        for (Distros.System s : new Distros(this).all())
            if (s.id.equals(id))
                system = s;
        if (system == null) {
            finish();
            return;
        }
        phone = Environment.getExternalStorageDirectory();
        rootfs = system.rootfs();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setPadding(dp(12), dp(8), dp(12), dp(8));

        LinearLayout places = new LinearLayout(this);
        place(places, "Телефон", phone);
        place(places, "Linux", new File(rootfs, "root"));
        place(places, "Корень Linux", rootfs);
        root.addView(places);

        path = new TextView(this);
        path.setTextSize(13);
        path.setTextColor(Look.color(this, R.color.ld_muted));
        path.setPadding(dp(4), dp(6), dp(4), dp(6));
        root.addView(path);

        scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        actions = new LinearLayout(this);
        root.addView(actions);
        setContentView(root);
        open(phone);
    }

    private void place(LinearLayout row, String name, File target) {
        MaterialButton button = new MaterialButton(this);
        button.setText(name);
        button.setOnClickListener(v -> open(target));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(dp(2), 0, dp(2), 0);
        row.addView(button, params);
    }

    private void open(File target) {
        if (!target.isDirectory()) {
            toast("Папка недоступна. Возможно, система ещё не установлена.");
            return;
        }
        dir = target;
        show();
        scroll.scrollTo(0, 0);
    }

    private boolean inLinux(File file) {
        return file.getPath().equals(rootfs.getPath()) || file.getPath().startsWith(rootfs.getPath() + "/");
    }

    private void show() {
        path.setText(inLinux(dir) ? "Linux: " + (dir.equals(rootfs) ? "/" : dir.getPath().substring(rootfs.getPath().length()))
                : dir.getPath().replace(phone.getPath(), "Память телефона"));
        list.removeAllViews();
        if (!dir.equals(rootfs) && !dir.equals(phone))
            row("⬆  Наверх", "", () -> open(dir.getParentFile()), null);
        File[] files = dir.listFiles();
        if (files == null) {
            row("Нет доступа к этой папке", "Проверь разрешение на файлы в настройках телефона", null, null);
        } else {
            Arrays.sort(files, (a, b) -> a.isDirectory() != b.isDirectory() ? (a.isDirectory() ? -1 : 1)
                    : a.getName().compareToIgnoreCase(b.getName()));
            int shown = Math.min(files.length, 500);
            for (int i = 0; i < shown; i++) {
                File file = files[i];
                boolean link = isLink(file);
                File target = link ? follow(file) : file;
                boolean folder = target.isDirectory();
                row((folder ? "📁  " : isImage(file) ? "🖼  " : "📄  ") + file.getName(),
                        link ? "ссылка" : folder ? "" : size(file.length()),
                        folder ? () -> open(target) : () -> menu(file), () -> menu(file));
            }
            if (files.length > shown)
                row("Показаны первые 500 из " + files.length, "", null, null);
        }

        actions.removeAllViews();
        action("Новая папка", this::newFolder);
        if (clipboard != null) {
            action(move ? "Переместить сюда" : "Вставить", this::paste);
            action("Отмена", () -> {
                clipboard = null;
                show();
            });
        }
    }

    private void row(String name, String detail, Runnable tap, Runnable hold) {
        TextView view = new TextView(this);
        view.setText(detail.isEmpty() ? name : name + "\n" + detail);
        view.setTextSize(15);
        view.setTextColor(Look.color(this, R.color.ld_on_surface));
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setMinHeight(dp(52));
        view.setPadding(dp(8), dp(6), dp(8), dp(6));
        if (tap != null)
            view.setOnClickListener(v -> tap.run());
        if (hold != null)
            view.setOnLongClickListener(v -> {
                hold.run();
                return true;
            });
        list.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private void action(String name, Runnable run) {
        MaterialButton button = new MaterialButton(this);
        button.setText(name);
        button.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(dp(2), 0, dp(2), 0);
        actions.addView(button, params);
    }

    private void menu(File file) {
        String[] items = isImage(file) && !isLink(file)
                ? new String[]{"Копировать", "Переместить", "Переименовать", "Удалить", "Сделать обоями Linux"}
                : new String[]{"Копировать", "Переместить", "Переименовать", "Удалить"};
        new MaterialAlertDialogBuilder(this).setTitle(file.getName()).setItems(items, (d, which) -> {
            if (which < 2) {
                clipboard = file;
                move = which == 1;
                show();
                toast("Открой нужную папку и нажми «" + (move ? "Переместить сюда" : "Вставить") + "»");
            } else if (which == 2) {
                rename(file);
            } else if (which == 3) {
                confirmDelete(file);
            } else {
                wallpaper(file);
            }
        }).show();
    }

    private void ask(String title, String value, java.util.function.Consumer<String> done) {
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setText(value);
        new MaterialAlertDialogBuilder(this).setTitle(title).setView(name)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("OK", (d, w) -> {
                    String typed = name.getText().toString().trim();
                    if (typed.isEmpty() || typed.contains("/") || typed.equals(".") || typed.equals(".."))
                        toast("Такое имя не подходит");
                    else
                        done.accept(typed);
                }).show();
    }

    private void newFolder() {
        File into = dir;
        ask("Новая папка", "", name -> {
            if (!new File(into, name).mkdir())
                toast("Не удалось создать папку");
            show();
        });
    }

    private void rename(File file) {
        ask("Новое имя", file.getName(), name -> {
            File target = new File(file.getParentFile(), name);
            if (exists(target) || !file.renameTo(target))
                toast("Не удалось переименовать: имя занято или нет доступа");
            show();
        });
    }

    private void confirmDelete(File file) {
        boolean important = inLinux(file) && !file.getPath().startsWith(rootfs.getPath() + "/root/")
                || file.equals(new File(phone, "DCIM")) || file.equals(new File(phone, "Android"));
        new MaterialAlertDialogBuilder(this)
                .setTitle("Удалить «" + file.getName() + "»?")
                .setMessage((important ? "Это важная или системная папка, без неё что-то может перестать работать.\n\n" : "")
                        + "Восстановить будет нельзя.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", (d, w) -> background(() -> delete(file)))
                .show();
    }

    private void paste() {
        File source = clipboard, into = dir;
        boolean moving = move;
        try {
            if (!isLink(source) && source.isDirectory()
                    && (into.getCanonicalPath() + "/").startsWith(source.getCanonicalPath() + "/")) {
                toast("Нельзя скопировать папку саму в себя");
                return;
            }
        } catch (IOException e) {
            toast(e.getMessage());
            return;
        }
        if (moving && source.getParentFile().equals(into)) {
            clipboard = null;
            show();
            return;
        }
        File target = free(into, source.getName());
        clipboard = null;
        background(() -> {
            if (moving && source.renameTo(target))
                return;
            copy(source, target, inLinux(target));
            // The original goes only after the whole copy succeeded.
            if (moving)
                delete(source);
        });
    }

    private void wallpaper(File image) {
        if (!rootfs.isDirectory()) {
            toast("Сначала установи систему");
            return;
        }
        String name = System.currentTimeMillis() + image.getName().substring(image.getName().lastIndexOf('.'));
        background(() -> {
            File folder = new File(rootfs, "usr/share/backgrounds/ld");
            if (!folder.isDirectory() && !folder.mkdirs())
                throw new IOException("Не удалось создать папку для обоев");
            copy(image, new File(folder, name), true);
            try (OutputStream out = new FileOutputStream(new File(rootfs, "root/.ld-wallpaper"))) {
                out.write(("/usr/share/backgrounds/ld/" + name + "\n").getBytes("UTF-8"));
            }
            handler.post(() -> toast("Обои выбраны. Появятся в запущенной системе через несколько секунд."));
        });
    }

    private interface Job {
        void run() throws Exception;
    }

    private void background(Job job) {
        if (busy)
            return;
        busy = true;
        AlertDialog progress = new MaterialAlertDialogBuilder(this).setTitle("Подожди…")
                .setView(new ProgressBar(this)).setCancelable(false).show();
        new Thread(() -> {
            String problem = null;
            try {
                job.run();
            } catch (Exception e) {
                problem = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            String message = problem;
            handler.post(() -> {
                busy = false;
                if (isDestroyed())
                    return;
                progress.dismiss();
                if (message != null)
                    new MaterialAlertDialogBuilder(this).setTitle("Не получилось").setMessage(message)
                            .setPositiveButton("OK", null).show();
                show();
            });
        }).start();
    }

    private static StructStat stat(File file) {
        try {
            return Os.lstat(file.getPath());
        } catch (ErrnoException e) {
            return null;
        }
    }

    private static boolean exists(File file) {
        return stat(file) != null;
    }

    private static boolean isLink(File file) {
        StructStat stat = stat(file);
        return stat != null && OsConstants.S_ISLNK(stat.st_mode);
    }

    /** Where a link leads, for browsing. Absolute links inside Linux start at the Linux root. */
    private File follow(File link) {
        try {
            File current = link;
            for (int i = 0; i < 8 && isLink(current); i++) {
                String to = Os.readlink(current.getPath());
                current = !to.startsWith("/") ? new File(current.getParentFile(), to).getCanonicalFile()
                        : inLinux(link) ? new File(rootfs, to) : new File(to);
            }
            return current;
        } catch (ErrnoException | IOException e) {
            return link;
        }
    }

    private static void copy(File source, File target, boolean keepLinks) throws Exception {
        if (isLink(source)) {
            if (!keepLinks)
                throw new IOException("В памяти телефона нельзя создать ссылку: " + source.getName());
            Os.symlink(Os.readlink(source.getPath()), target.getPath());
        } else if (source.isDirectory()) {
            if (!target.mkdir() && !target.isDirectory())
                throw new IOException("Не удалось создать " + target.getName());
            File[] children = source.listFiles();
            if (children == null)
                throw new IOException("Нет доступа к " + source.getName());
            for (File child : children)
                copy(child, new File(target, child.getName()), keepLinks);
        } else if (source.isFile()) {
            try (InputStream in = new FileInputStream(source); OutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[1 << 16];
                for (int n; (n = in.read(buffer)) > 0; )
                    out.write(buffer, 0, n);
            }
            // Programs stay executable inside Linux.
            if (source.canExecute())
                target.setExecutable(true, false);
        } else {
            throw new IOException("Особый файл нельзя скопировать: " + source.getName());
        }
    }

    private static void delete(File file) throws IOException {
        if (!isLink(file) && file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null)
                throw new IOException("Нет доступа к " + file.getName());
            for (File child : children)
                delete(child);
        }
        if (!file.delete())
            throw new IOException("Не удалось удалить " + file.getName());
    }

    private static File free(File folder, String name) {
        File target = new File(folder, name);
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name, end = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; exists(target); i++)
            target = new File(folder, base + " (" + i + ")" + end);
        return target;
    }

    private static boolean isImage(File file) {
        String name = file.getName().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp")
                || name.endsWith(".bmp") || name.endsWith(".svg");
    }

    private static String size(long bytes) {
        return bytes < 1024 ? bytes + " Б" : bytes < 1 << 20 ? bytes / 1024 + " КБ" : bytes / (1 << 20) + " МБ";
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
