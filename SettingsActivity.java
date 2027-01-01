package com.termux.app;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.termux.x11.app.R;

/** Every setting of the X server and of the overlay on one screen. Nothing is hidden or greyed out. */
public class SettingsActivity extends AppCompatActivity {
    private SharedPreferences x11, overlay;
    private ScrollView scroll;
    private LinearLayout page, card;

    private static SharedPreferences x11Store(Context context) {
        // The file the X server itself reads.
        return context.getSharedPreferences(context.getPackageName() + "_preferences", MODE_PRIVATE);
    }

    /** Once: the extra keys bar used to be forced off, so a stored "on" must not bring it back. */
    static void migrate(Context context) {
        SharedPreferences store = x11Store(context);
        if (!store.getBoolean("ld_bar_migrated", false))
            store.edit().putBoolean("showAdditionalKbd", false).putBoolean("ld_bar_migrated", true).apply();
        // The desktop now opens sideways unless another orientation is picked.
        if (!store.getBoolean("ld_land_migrated", false))
            store.edit().putString("forceOrientation", "landscape").putBoolean("ld_land_migrated", true).apply();
    }

    @Override
    protected void onCreate(Bundle state) {
        setTheme(Look.style(this));
        super.onCreate(state);
        migrate(this);
        x11 = x11Store(this);
        overlay = getSharedPreferences("overlay", MODE_PRIVATE);
        scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(16), dp(16), dp(32));
        scroll.addView(page);
        setContentView(scroll);
        build();
    }

    private void build() {
        page.removeAllViews();
        TextView title = label(page, "Настройки", 28, R.color.ld_on_surface);
        title.setPadding(dp(4), 0, 0, 0);

        section("Внешний вид");
        row("Тема", Look.NAMES[Look.current(this)]).setOnClickListener(v ->
                new MaterialAlertDialogBuilder(this).setTitle("Тема")
                        .setSingleChoiceItems(Look.NAMES, Look.current(this), (dialog, which) -> {
                            Look.choose(this, which);
                            dialog.dismiss();
                            recreate();
                        }).show());

        section("Управление и логи");
        toggle(overlay, "winlatorTouch", "Управление как в Winlator",
                "Выключи, чтобы работали режимы касаний из раздела «Мышь». Смахивание от левого края остаётся.", true);
        toggle(overlay, "doubleTapRight", "Двойной тап — правая кнопка", null, true);
        slider(overlay, "speed", "Скорость мыши (Winlator), %", 100, 10, 400);
        toggle(overlay, "log", "Логи поверх экрана", null, true);

        section("Экран");
        choice("displayResolutionMode", "Режим разрешения", "scaled",
                new String[]{"native", "scaled", "exact", "custom"},
                new String[]{"Родное", "Масштаб", "Из списка", "Своё"});
        slider(x11, "displayScale", "Масштаб, % (режим «Масштаб»; больше — крупнее и быстрее)", 150, 30, 400);
        String[] sizes = {"640x480", "800x600", "1024x768", "1280x720", "1280x1024", "1600x1200", "1920x1080",
                "1920x1200", "2560x1600", "3840x2160"};
        choice("displayResolutionExact", "Разрешение из списка", "1280x1024", sizes, sizes);
        input("displayResolutionCustom", "Своё разрешение (ширинаxвысота)", "1280x1024", "\\d{2,4}x\\d{2,4}");
        choice("displayFilteringMode", "Сглаживание при растяжении", "bilinear",
                new String[]{"bilinear", "nearest"}, new String[]{"Мягкое", "Чёткие пиксели"});
        toggle(x11, "adjustResolution", "Подгонять разрешение под ориентацию", "Для режимов «Из списка» и «Своё»", false);
        toggle(x11, "displayStretch", "Растянуть на весь экран", "Для режимов «Из списка» и «Своё»", false);
        toggle(x11, "Reseed", "Менять размер экрана при открытой клавиатуре", null, false);
        toggle(x11, "PIP", "Картинка в картинке", null, false);
        toggle(x11, "fullscreen", "Полный экран", null, true);
        choice("forceOrientation", "Ориентация", "landscape",
                new String[]{"auto", "portrait", "landscape", "reverse portrait", "reverse landscape"},
                new String[]{"Авто", "Портретная", "Альбомная", "Портретная перевёрнутая", "Альбомная перевёрнутая"});
        toggle(x11, "hideCutout", "Заходить в область выреза камеры", null, false);
        choice("screenIdleTimeout", "Гасить экран", "system",
                new String[]{"never", "1", "5", "10", "20", "60", "system"},
                new String[]{"Никогда", "1 минута", "5 минут", "10 минут", "20 минут", "1 час", "Как в системе"});

        section("Мышь и касания");
        choice("touchMode", "Режим касаний (без Winlator)", "1", new String[]{"1", "2", "3"},
                new String[]{"Тачпад", "Имитация сенсорного экрана", "Прямое касание"});
        toggle(x11, "scaleTouchpad", "Масштабировать движения тачпада", null, true);
        toggle(x11, "tapToMove", "Тап перемещает курсор", null, true);
        toggle(x11, "invertScrolling", "Обратная прокрутка", null, false);
        toggle(x11, "showMouseHelper", "Кнопки мыши на экране", null, false);
        toggle(x11, "pointerCapture", "Захватывать физическую мышь", null, false);
        choice("transformCapturedPointer", "Поворот захваченной мыши", "no",
                new String[]{"no", "c", "cc", "ud", "at"},
                new String[]{"Нет", "По часовой", "Против часовой", "Вверх ногами", "Авто (тачпад)"});
        slider(x11, "capturedPointerSpeedFactor", "Скорость захваченной мыши, %", 100, 1, 500);
        toggle(x11, "showStylusClickOverride", "Кнопки нажатий для стилуса", null, false);
        toggle(x11, "stylusIsMouse", "Стилус работает как мышь", null, false);
        toggle(x11, "stylusButtonContactModifierMode", "Кнопка стилуса меняет тип касания", null, false);
        toggle(x11, "ignoreGamepadEvents", "Не принимать события геймпада", null, false);
        toggle(x11, "zoomFollowsCursor", "Увеличенный экран следует за курсором", null, true);

        section("Клавиатура");
        toggle(x11, "showIMEWhileExternalConnected", "Экранная клавиатура при подключённой физической", null, true);
        toggle(x11, "preferScancodes", "Передавать скан-коды", null, false);
        toggle(x11, "hardwareKbdScancodesWorkaround", "Обход ошибок физической клавиатуры", null, true);
        toggle(x11, "dexMetaKeyCapture", "Перехватывать клавишу Meta в DeX", "Только Samsung DeX", false);
        toggle(x11, "pauseKeyInterceptingWithEsc", "Esc приостанавливает перехват клавиш", null, false);
        toggle(x11, "filterOutWinkey", "Не передавать клавишу Win", null, false);
        toggle(x11, "enforceCharBasedInput", "Ввод символами, а не клавишами", null, false);
        action("Служба специальных возможностей", () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        accessibilityToggle();

        section("Панель клавиш");
        toggle(x11, "showAdditionalKbd", "Панель дополнительных клавиш", "По умолчанию скрыта", false);
        toggle(x11, "adjustHeightForEK", "Уменьшать экран под панель", null, true);
        toggle(x11, "hideEKBarWithoutIme", "Скрывать без экранной клавиатуры", null, false);
        toggle(x11, "useTermuxEKBarBehaviour", "Поведение как в Termux", null, true);
        choice("ekbarPosition", "Положение", "bottom", new String[]{"top", "bottom", "left", "right"},
                new String[]{"Сверху", "Снизу", "Слева", "Справа"});
        toggle(x11, "ekbarPositionIgnoreOrientation", "Не менять положение при повороте", null, false);
        slider(x11, "opacityEKBar", "Непрозрачность, %", 100, 1, 100);
        input("extra_keys_config", "Набор клавиш (пусто — стандартный)", "", null);

        section("Жесты и кнопки");
        userAction("swipeUpAction", "Свайп вверх", "no action", null);
        userAction("swipeDownAction", "Свайп вниз", "toggle additional key bar", null);
        userAction("volumeUpAction", "Громкость +", "no action", "send volume up");
        userAction("volumeDownAction", "Громкость −", "no action", "send volume down");
        userAction("backButtonAction", "Кнопка «Назад»", "toggle soft keyboard", null);
        userAction("notificationTapAction", "Тап по уведомлению", "open preferences", null);
        userAction("notificationButton0Action", "Кнопка 1 в уведомлении", "open preferences", null);
        userAction("notificationButton1Action", "Кнопка 2 в уведомлении", "exit", null);
        userAction("mediaKeysAction", "Медиаклавиши", "no action", "send media action");

        section("Прочее");
        toggle(x11, "clipboardEnable", "Общий буфер обмена", null, true);
        toggle(x11, "storeSecondaryDisplayPreferencesSeparately", "Отдельные настройки для второго экрана", null, false);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            action("Разрешить уведомления", () ->
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1));
        action("Сбросить настройки экрана и ввода", () -> new MaterialAlertDialogBuilder(this)
                .setMessage("Вернуть все настройки X11 к стандартным?")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сбросить", (d, w) -> {
                    x11.edit().clear().putBoolean("ld_bar_migrated", true).putBoolean("ld_land_migrated", true).apply();
                    rebuild();
                }).show());
    }

    /** Draws the page again without losing the place. */
    private void rebuild() {
        int y = scroll.getScrollY();
        build();
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void section(String name) {
        TextView title = label(page, name, 15, R.color.ld_accent);
        title.setPadding(dp(4), dp(20), 0, dp(8));
        MaterialCardView view = new MaterialCardView(this);
        view.setRadius(dp(24));
        view.setStrokeWidth(0);
        view.setCardElevation(0);
        view.setCardBackgroundColor(Look.color(this, R.color.ld_card));
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(8), dp(16), dp(8));
        view.addView(card);
        page.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private TextView label(ViewGroup parent, String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(Look.color(this, color));
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private void toggle(SharedPreferences store, String key, String name, String hint, boolean fallback) {
        MaterialSwitch view = new MaterialSwitch(this);
        view.setText(name);
        view.setTextColor(Look.color(this, R.color.ld_on_surface));
        view.setChecked(store.getBoolean(key, fallback));
        view.setMinHeight(dp(52));
        view.setOnCheckedChangeListener((v, checked) -> {
            store.edit().putBoolean(key, checked).apply();
            if (key.equals("showAdditionalKbd") && checked)
                store.edit().putBoolean("additionalKbdVisible", true).apply();
        });
        card.addView(view, new LinearLayout.LayoutParams(-1, -2));
        if (hint != null)
            label(card, hint, 12, R.color.ld_muted);
    }

    private void accessibilityToggle() {
        MaterialSwitch view = new MaterialSwitch(this);
        view.setText("Включать службу перехвата автоматически");
        view.setTextColor(Look.color(this, R.color.ld_on_surface));
        view.setChecked(x11.getBoolean("enableAccessibilityServiceAutomatically", false));
        view.setOnCheckedChangeListener((v, checked) -> {
            // Android itself demands this permission; it can only be granted from a computer.
            if (checked && checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    != PackageManager.PERMISSION_GRANTED) {
                view.setChecked(false);
                new MaterialAlertDialogBuilder(this)
                        .setMessage("Android требует разрешение, которое выдаётся с компьютера:\n\nadb shell pm grant "
                                + getPackageName() + " android.permission.WRITE_SECURE_SETTINGS")
                        .setPositiveButton("Понятно", null).show();
                return;
            }
            x11.edit().putBoolean("enableAccessibilityServiceAutomatically", checked).apply();
        });
        card.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private TextView row(String name, String value) {
        TextView view = label(card, name + "\n" + value, 15, R.color.ld_on_surface);
        view.setPadding(0, dp(12), 0, dp(12));
        return view;
    }

    private void choice(String key, String name, String fallback, String[] values, String[] names) {
        String stored = x11.getString(key, fallback);
        int selected = -1;
        for (int i = 0; i < values.length; i++)
            if (values[i].equals(stored))
                selected = i;
        int current = selected;
        row(name, current < 0 ? stored : names[current]).setOnClickListener(v ->
                new MaterialAlertDialogBuilder(this).setTitle(name)
                        .setSingleChoiceItems(names, current, (dialog, which) -> {
                            x11.edit().putString(key, values[which]).apply();
                            dialog.dismiss();
                            rebuild();
                        }).show());
    }

    private void userAction(String key, String name, String fallback, String extra) {
        String[] values = {"no action", "toggle soft keyboard", "toggle additional key bar", "open preferences",
                "release pointer and keyboard capture", "toggle fullscreen", "restart activity", "exit"};
        String[] names = {"Ничего (стандартное поведение)", "Клавиатура", "Панель клавиш", "Настройки",
                "Отпустить мышь и клавиатуру", "Полный экран", "Перезапустить экран", "Выход"};
        if (extra != null) {
            values = java.util.Arrays.copyOf(values, values.length + 1);
            names = java.util.Arrays.copyOf(names, names.length + 1);
            values[values.length - 1] = extra;
            names[names.length - 1] = "Передать в Linux";
        }
        choice(key, name, fallback, values, names);
    }

    private void slider(SharedPreferences store, String key, String name, int fallback, int min, int max) {
        int value = store.getInt(key, fallback);
        TextView text = row(name, String.valueOf(value));
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(value - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar view, int progress, boolean fromUser) {
                if (fromUser)
                    text.setText(name + "\n" + (min + progress));
            }
            @Override public void onStartTrackingTouch(SeekBar view) {}
            @Override public void onStopTrackingTouch(SeekBar view) {
                store.edit().putInt(key, min + view.getProgress()).apply();
            }
        });
        card.addView(bar, new LinearLayout.LayoutParams(-1, dp(40)));
    }

    private void input(String key, String name, String fallback, String pattern) {
        String value = x11.getString(key, fallback);
        row(name, value.isEmpty() ? "Стандартный" : value.length() > 80 ? value.substring(0, 80) + "…" : value)
                .setOnClickListener(v -> {
                    EditText edit = new EditText(this);
                    edit.setText(value);
                    edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                    new MaterialAlertDialogBuilder(this).setTitle(name).setView(edit)
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Сохранить", (d, w) -> {
                                String typed = edit.getText().toString().trim();
                                // A malformed resolution would crash the screen.
                                if (pattern != null && !typed.matches(pattern)) {
                                    Toast.makeText(this, "Нужен формат 1280x720", Toast.LENGTH_LONG).show();
                                    return;
                                }
                                if (typed.isEmpty())
                                    x11.edit().remove(key).apply();
                                else
                                    x11.edit().putString(key, typed).apply();
                                rebuild();
                            }).show();
                });
    }

    private void action(String name, Runnable run) {
        MaterialButton button = new MaterialButton(this);
        button.setText(name);
        button.setOnClickListener(v -> run.run());
        card.addView(button, new LinearLayout.LayoutParams(-1, -2));
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Этот экран недоступен на устройстве", Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
