package com.termux.app;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.system.ErrnoException;
import android.system.Os;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipDrawable;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.termux.terminal.TerminalSession;
import com.termux.x11.MainActivity;
import com.termux.x11.OverlayControls;
import com.termux.x11.app.R;

import java.io.File;

/** The launcher: pick a system, create new ones, start and stop them. */
public class HomeActivity extends AppCompatActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Distros distros;
    private LinearLayout content;
    private boolean installed, wasRunning;
    private String error;

    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (installed && running() != wasRunning)
                render();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        look = Look.current(this);
        setTheme(Look.style(this));
        super.onCreate(state);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);

        FrameLayout body = new FrameLayout(this);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(96));
        scroll.addView(content);
        body.addView(scroll);

        ExtendedFloatingActionButton add = new ExtendedFloatingActionButton(this);
        add.setText("Новая система");
        add.setIconResource(R.drawable.ic_add);
        add.setOnClickListener(v -> createSystem());
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        corner.setMargins(dp(16), dp(16), dp(16), dp(16));
        body.addView(add, corner);

        BottomNavigationView navigation = new BottomNavigationView(this);
        navigation.getMenu().add(0, 1, 0, "Системы").setIcon(R.drawable.ic_systems);
        navigation.getMenu().add(0, 2, 1, "Терминал").setIcon(R.drawable.ic_terminal);
        navigation.getMenu().add(0, 3, 2, "Настройки").setIcon(R.drawable.ic_tune);
        navigation.setOnItemSelectedListener(item -> {
            if (item.getItemId() == 2 && installed)
                startActivity(new Intent(this, TerminalActivity.class));
            else if (item.getItemId() == 3)
                startActivity(new Intent(this, SettingsActivity.class));
            // "Systems" is the only page that lives here.
            return item.getItemId() == 1;
        });
        root.addView(navigation, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        OverlayControls.logSource = () -> {
            TerminalSession session = TerminalService.logs;
            return session == null || session.getEmulator() == null ? ""
                    : session.getEmulator().getScreen().getTranscriptText();
        };

        SettingsActivity.migrate(this);
        requestStorage();
        render();
        new Thread(() -> {
            try {
                Bootstrap.install(getApplicationContext());
                Bootstrap.copyScript(getApplicationContext());
                handler.post(this::onInstalled);
            } catch (Exception e) {
                handler.post(() -> {
                    error = e.getMessage();
                    render();
                });
            }
        }).start();
    }

    private void onInstalled() {
        if (isDestroyed())
            return;
        installed = true;
        distros = new Distros(this);
        Intent service = new Intent(this, TerminalService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            startForegroundService(service);
        else
            startService(service);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The theme was changed on the settings screen.
        if (look != Look.current(this)) {
            recreate();
            return;
        }
        if (installed)
            render();
        handler.post(watch);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(watch);
        super.onPause();
    }

    private static boolean running() {
        return TerminalService.logs != null && TerminalService.logs.isRunning();
    }

    private int look;

    private void render() {
        content.removeAllViews();
        wasRunning = running();
        StatFs disk = new StatFs(Environment.getDataDirectory().getPath());
        text(content, "Linux Desktop", 28, true, R.color.ld_on_surface);
        text(content, "Свободно " + disk.getAvailableBytes() / (1L << 30) + " ГБ", 14, false, R.color.ld_muted);
        if (error != null) {
            text(content, "Ошибка установки: " + error, 16, false, R.color.ld_error);
            return;
        }
        if (!installed) {
            text(content, "Готовлю приложение…", 16, false, R.color.ld_muted);
            return;
        }

        Distros.System selected = distros.selected();
        if (selected == null) {
            LinearLayout card = card(R.color.ld_card);
            text(card, "Пока нет ни одной системы", 20, true, R.color.ld_on_surface);
            text(card, "Нажми «Новая система», выбери дистрибутив и оболочку.", 14, false, R.color.ld_muted);
            return;
        }

        boolean installedSystem = selected.rootfs().isDirectory();
        LinearLayout hero = card(R.color.ld_hero);
        header(hero, selected, 60, 24);
        text(hero, running() ? "●  Запущена" : installedSystem ? "●  Готова к запуску" : "○  Ещё не скачана",
                14, true, running() ? R.color.ld_ok : R.color.ld_accent);
        text(hero, "Обмен файлами: LinuxDesktop/" + selected.id, 13, false, R.color.ld_muted);
        MaterialSwitch fx = new MaterialSwitch(this);
        fx.setText("Прозрачность и тени (может тормозить)");
        fx.setTextColor(Look.color(this, R.color.ld_on_surface));
        fx.setChecked(selected.fx);
        // Applied when the desktop starts.
        fx.setEnabled(!running());
        fx.setOnCheckedChangeListener((view, checked) -> {
            distros.setFx(selected.id, checked);
            selected.fx = checked;
        });
        hero.addView(fx, new LinearLayout.LayoutParams(-1, -2));
        String[] turns = {"landscape", "portrait", "auto"};
        String[] turnNames = {"Горизонтально", "Вертикально", "Авто"};
        SharedPreferences x11 = getSharedPreferences(getPackageName() + "_preferences", MODE_PRIVATE);
        int turn = Math.max(0, java.util.Arrays.asList(turns).indexOf(x11.getString("forceOrientation", "landscape")));
        hero.addView(button("Экран: " + turnNames[turn], R.color.ld_card, R.color.ld_on_surface, () -> {
            x11.edit().putString("forceOrientation", turns[(turn + 1) % turns.length]).apply();
            render();
        }), new LinearLayout.LayoutParams(-1, dp(52)));
        hero.addView(button("Файлы и обои", R.color.ld_card, R.color.ld_on_surface,
                () -> startActivity(new Intent(this, FilesActivity.class).putExtra("id", selected.id))),
                new LinearLayout.LayoutParams(-1, dp(52)));
        MaterialButton play = button(running() ? "Открыть" : installedSystem ? "Запустить" : "Установить и запустить",
                R.color.ld_accent, R.color.ld_on_accent, () -> launch(selected));
        play.setTextSize(18);
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(-1, dp(64));
        wide.topMargin = dp(16);
        hero.addView(play, wide);
        hero.addView(running()
                        ? button("Остановить", R.color.ld_card, R.color.ld_error, this::stop)
                        : button("Удалить", R.color.ld_card, R.color.ld_muted, () -> confirmRemove(selected)),
                new LinearLayout.LayoutParams(-1, dp(52)));

        if (distros.all().size() > 1) {
            text(content, "Другие системы", 16, true, R.color.ld_muted);
            ((LinearLayout.LayoutParams) content.getChildAt(content.getChildCount() - 1).getLayoutParams()).topMargin = dp(16);
        }
        for (Distros.System system : distros.all()) {
            if (system.id.equals(selected.id))
                continue;
            LinearLayout card = card(R.color.ld_card);
            header(card, system, 44, 17);
            ((View) card.getParent()).setOnClickListener(v -> {
                if (running()) {
                    toast("Сначала останови запущенную систему");
                    return;
                }
                distros.select(system.id);
                render();
            });
        }
    }

    /** A round badge with the distribution's letter, next to the name of the system. */
    private void header(LinearLayout parent, Distros.System system, int size, int nameSize) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(this);
        badge.setText(system.imageName().substring(0, 1));
        badge.setTextSize(size / 2.6f);
        badge.setTextColor(0xffffffff);
        badge.setTypeface(badge.getTypeface(), android.graphics.Typeface.BOLD);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(badgeColor(system.image));
        badge.setBackground(circle);
        row.addView(badge, new LinearLayout.LayoutParams(dp(size), dp(size)));

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(16), 0, 0, 0);
        text(names, system.name, nameSize, true, R.color.ld_on_surface);
        text(names, system.imageName() + " · " + system.desktopName(), 13, false, R.color.ld_muted);
        row.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        parent.addView(row);
    }

    private static int badgeColor(String image) {
        if (image.startsWith("debian")) return 0xffc2335b;
        if (image.startsWith("ubuntu")) return 0xffd95d27;
        if (image.startsWith("kali")) return 0xff2f6fd0;
        if (image.startsWith("fedora")) return 0xff3c5a99;
        return 0xff1b87b9;
    }

    private void createSystem() {
        if (!installed)
            return;
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(24), dp(24), dp(32));
        scroll.addView(form);

        text(form, "Новая система", 24, true, R.color.ld_on_surface);
        TextInputLayout nameBox = new TextInputLayout(this);
        nameBox.setHint("Название");
        TextInputEditText name = new TextInputEditText(nameBox.getContext());
        nameBox.addView(name);
        form.addView(nameBox);

        text(form, "Дистрибутив", 16, true, R.color.ld_on_surface);
        ChipGroup images = chips(form, Distros.IMAGES);
        text(form, "Оболочка", 16, true, R.color.ld_on_surface);
        ChipGroup desktops = chips(form, Distros.DESKTOPS);
        text(form, "KDE Plasma тяжёлая и в proot может работать нестабильно.", 12, false, R.color.ld_muted);

        MaterialSwitch gpu = new MaterialSwitch(this);
        gpu.setText("Ускорение GPU Adreno (кроме Kali)");
        gpu.setChecked(true);
        form.addView(gpu);

        MaterialButton create = new MaterialButton(this);
        create.setText("Создать");
        create.setOnClickListener(v -> {
            Distros.System system = new Distros.System();
            system.image = (String) images.findViewById(images.getCheckedChipId()).getTag();
            system.desktop = (String) desktops.findViewById(desktops.getCheckedChipId()).getTag();
            system.id = distros.freeId(system.image);
            String typed = name.getText() == null ? "" : name.getText().toString().trim();
            system.name = typed.isEmpty() ? system.imageName() : typed;
            system.gpu = gpu.isChecked()
                    && !system.image.startsWith("kali");
            distros.add(system);
            if (running())
                toast("Система добавлена. Выбрать её можно после остановки текущей.");
            sheet.dismiss();
            render();
        });
        form.addView(create, new LinearLayout.LayoutParams(-1, dp(56)));

        sheet.setContentView(scroll);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
    }

    private ChipGroup chips(LinearLayout parent, String[][] options) {
        ChipGroup group = new ChipGroup(this);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        for (String[] option : options) {
            Chip chip = new Chip(this);
            chip.setChipDrawable(ChipDrawable.createFromAttributes(this, null, 0,
                    com.google.android.material.R.style.Widget_Material3_Chip_Filter));
            chip.setId(View.generateViewId());
            chip.setText(option[1]);
            chip.setTag(option[0]);
            chip.setCheckable(true);
            group.addView(chip);
        }
        group.check(group.getChildAt(0).getId());
        parent.addView(group);
        return group;
    }

    private void launch(Distros.System system) {
        if (running()) {
            startActivity(new Intent(this, MainActivity.class));
            return;
        }
        if (!requestStorage()) {
            toast("Разреши доступ к файлам и нажми ещё раз");
            return;
        }
        linkDownloads();
        if (!system.folder().isDirectory() && !system.folder().mkdirs()) {
            toast("Не удалось создать папку " + system.folder());
            return;
        }
        // The id comes from freeId(), so every argument is safe inside the quotes.
        TerminalService.logs = shell("bash \"$HOME/.desktop/start.sh\" '" + system.id + "' '" + system.image
                + "' '" + system.desktop + "' '" + (system.gpu ? 1 : 0) + "' '" + system.folder().getPath()
                + "' '" + (system.fx ? 1 : 0) + "'");
        startActivity(new Intent(this, MainActivity.class));
        render();
    }

    private void linkDownloads() {
        File storage = new File(Bootstrap.HOME, "storage");
        storage.mkdirs();
        File link = new File(storage, "downloads");
        if (link.exists())
            return;
        try {
            Os.symlink(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getPath(),
                    link.getPath());
        } catch (ErrnoException e) {
            toast("Нет доступа к Загрузкам: " + e.getMessage());
        }
    }

    /** Runs a command in a session that does not need to be on screen. */
    private TerminalSession shell(String command) {
        TerminalSession session = TerminalService.create(this, "-c", command);
        session.updateSize(80, 24, 10, 20);
        return session;
    }

    private void stop() {
        Distros.System system = distros.selected();
        TerminalSession old = TerminalService.logs;
        shell("pkill -f 'linux-x11-serve[r]'; proot-distro kill --signal KILL '" + system.id + "'");
        if (old != null)
            old.finishIfRunning();
        handler.postDelayed(this::render, 1500);
    }

    private void confirmRemove(Distros.System system) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Удалить «" + system.name + "»?")
                .setMessage("Все файлы внутри системы пропадут. Папка LinuxDesktop/" + system.id + " останется.")
                .setPositiveButton("Удалить", (d, w) -> {
                    if (system.rootfs().exists())
                        TerminalService.logs = shell("proot-distro remove '" + system.id + "'");
                    distros.remove(system.id);
                    render();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private boolean requestStorage() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED)
            return true;
        requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        return false;
    }

    private LinearLayout card(int color) {
        MaterialCardView card = new MaterialCardView(this);
        card.setRadius(dp(28));
        card.setStrokeWidth(0);
        card.setCardElevation(0);
        card.setCardBackgroundColor(Look.color(this, color));
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(20), dp(20), dp(20), dp(20));
        card.addView(inner);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(14);
        content.addView(card, params);
        return inner;
    }

    private void text(ViewGroup parent, String value, int size, boolean bold, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(Look.color(this, color));
        if (bold)
            view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        view.setPadding(0, dp(3), 0, dp(3));
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private MaterialButton button(String value, int background, int foreground, Runnable action) {
        MaterialButton button = new MaterialButton(this);
        button.setText(value);
        button.setBackgroundTintList(ColorStateList.valueOf(Look.color(this, background)));
        button.setTextColor(Look.color(this, foreground));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private void toast(String value) {
        Toast.makeText(this, value, Toast.LENGTH_LONG).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
