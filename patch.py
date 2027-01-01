import pathlib
import shutil

BASE = pathlib.Path("lorie/src/main")
JAVA = BASE / "java/com/termux/x11"


def replace(path, old, new):
    text = path.read_text()
    if text.count(old) != 1:
        raise SystemExit(f"{path}: expected one match for {old!r}, got {text.count(old)}")
    path.write_text(text.replace(old, new))


main = JAVA / "MainActivity.java"

# The extra keys bar is off by default, the settings screen can turn it on.
replace(BASE / "res/xml/preferences.xml", 'app:key="showAdditionalKbd" app:defaultValue="true"',
        'app:key="showAdditionalKbd" app:defaultValue="false"')

# Overlay controls and the left edge swipe menu.
replace(main, "    TouchInputHandler mInputHandler;",
        "    TouchInputHandler mInputHandler;\n    private OverlayControls mOverlay;\n    private Touchpad mTouchpad;")
replace(main, "            return mInputHandler.handleTouchEvent(lorieParent, lorieView, e);\n        });",
        "            if (mTouchpad != null && mTouchpad.handle(lorieParent, e))\n"
        "                return true;\n"
        "            return mInputHandler.handleTouchEvent(lorieParent, lorieView, e);\n        });\n"
        "        mOverlay = new OverlayControls(this, (android.view.ViewGroup) lorieParent.getParent());\n"
        "        mTouchpad = new Touchpad(this, mOverlay);")
replace(main, "        getLorieView().setKeyboardVisible(false);\n\n        handler.removeCallbacks(serverWatchdog);",
        "        getLorieView().setKeyboardVisible(false);\n        if (mOverlay != null)\n"
        "            mOverlay.releaseAll();\n        if (mTouchpad != null)\n            mTouchpad.release();\n\n        handler.removeCallbacks(serverWatchdog);")

# Do not cut off the picture while the keyboard is still sliding in.
replace(main, "getLorieView().setObscuredBottom(imeHeight - imeContentInset);",
        "getLorieView().setObscuredBottom(imeAnimating ? 0 : imeHeight - imeContentInset);")
replace(main, "        imeAnimating = false;\n        getTerminalToolbarViewPager().setTranslationY(0);",
        "        imeAnimating = false;\n        applyContentInsets();\n        getTerminalToolbarViewPager().setTranslationY(0);")

# A loading animation instead of the "not connected" screen with its buttons.
replace(main, "findViewById(R.id.displays_button).setOnClickListener((l) -> showDisplaysDialog());",
        "findViewById(R.id.displays_button).setOnClickListener((l) -> showDisplaysDialog());\n"
        "        LoadingView.attach(this, findViewById(R.id.stub));")

# Fewer pixels to draw: the picture is rendered at 2/3 of the screen and scaled up.
replace(BASE / "res/xml/preferences.xml", 'app:key="displayResolutionMode" app:defaultValue="native"',
        'app:key="displayResolutionMode" app:defaultValue="scaled"')
replace(BASE / "res/xml/preferences.xml", 'app:key="displayScale" app:defaultValue="100"',
        'app:key="displayScale" app:defaultValue="150"')

replace(BASE / "res/xml/preferences.xml", 'app:key="fullscreen" app:defaultValue="false"',
        'app:key="fullscreen" app:defaultValue="true"')

# Every "open preferences" entry of the X server leads to the application's own settings screen.
import re
links = 0
for source in (main, JAVA / "input/TouchInputHandler.java", JAVA / "utils/TermuxX11ExtraKeys.java"):
    text, count = re.subn(r"new Intent\((\w+), LoriePreferences\.class\)(\s*\{\{.*?\}\})?",
                          r'new Intent().setClassName(\1, "com.termux.app.SettingsActivity")', source.read_text(), flags=re.S)
    source.write_text(text)
    links += count
if links != 4:
    raise SystemExit(f"expected 4 settings links, got {links}")

for name in ("OverlayControls.java", "Touchpad.java", "LoadingView.java"):
    shutil.copy(pathlib.Path(__file__).with_name(name), JAVA / name)

# One application: the Termux terminal plus the X server, installed as com.termux.
here = pathlib.Path(__file__).resolve().parent
termux = here / "termux-app"
root = pathlib.Path(".")

for module, namespace in (("terminal-emulator", "com.termux.emulator"), ("terminal-view", "com.termux.view")):
    shutil.copytree(termux / module / "src/main", root / module / "src/main")
    native = ""
    deps = "    implementation 'androidx.annotation:annotation:1.9.0'\n"
    if module == "terminal-emulator":
        native = """    ndkVersion termuxX11NdkVersion
    defaultConfig.ndk.abiFilters 'arm64-v8a'
    externalNativeBuild.ndkBuild.path 'src/main/jni/Android.mk'
"""
    else:
        deps += "    api project(':terminal-emulator')\n"
    (root / module / "build.gradle").write_text(f"""apply plugin: 'com.android.library'
apply from: '../lorie/version.gradle'

android {{
    namespace '{namespace}'
    compileSdkVersion 36
{native}    defaultConfig.minSdkVersion 24
    compileOptions.sourceCompatibility JavaVersion.VERSION_1_9
    compileOptions.targetCompatibility JavaVersion.VERSION_1_9
}}

dependencies {{
{deps}}}
""")

replace(root / "settings.gradle", "include ':lorie-app'",
        "include ':lorie-app'\ninclude ':terminal-emulator'\ninclude ':terminal-view'")

app = root / "lorie-app/build.gradle"
replace(app, 'compileSdkVersion 34', 'compileSdkVersion 36')
replace(app, 'applicationId "com.termux.x11"', 'applicationId "com.termux"\n        ndk.abiFilters "arm64-v8a"')
# Android only lets apps targeting 28 or lower run programs from their own data directory.
replace(app, "minSdkVersion 24\n        targetSdkVersion 34", "minSdkVersion 24\n        targetSdkVersion 28")
replace(app, "implementation project(':lorie')",
        "implementation project(':lorie')\n    implementation project(':terminal-view')\n"
        "    implementation 'androidx.appcompat:appcompat:1.7.0'\n"
        "    implementation 'com.google.android.material:material:1.12.0'")

(root / "lorie-app/src/main/java/com/termux/app").mkdir(parents=True, exist_ok=True)
for name in ("Bootstrap.java", "TerminalService.java", "TerminalActivity.java", "HomeActivity.java", "Distros.java", "SettingsActivity.java", "FilesActivity.java", "Look.java"):
    shutil.copy(here / name, root / "lorie-app/src/main/java/com/termux/app" / name)
(root / "lorie-app/src/main/assets").mkdir(parents=True, exist_ok=True)
shutil.copy(here / "start-desktop.sh", root / "lorie-app/src/main/assets/start-desktop.sh")
shutil.copy(here / "bootstrap.zip", root / "lorie-app/src/main/assets/bootstrap.zip")
shutil.copytree(here / "launcher-res", root / "lorie-app/src/main/res", dirs_exist_ok=True)
with (root / "lorie-app/proguard-rules.pro").open("a") as rules:
    rules.write("\n-keep class com.termux.terminal.** { *; }\n")

(root / "lorie-app/src/main/AndroidManifest.xml").write_text("""<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">
    <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" />
    <uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" />
    <application
        android:icon="@mipmap/lorie_ic_launcher"
        android:label="Linux Desktop"
        android:roundIcon="@mipmap/lorie_ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/LorieAppTheme"
        android:hardwareAccelerated="true"
        android:requestLegacyExternalStorage="true">
        <meta-data android:name="com.samsung.android.multidisplay.keep_process_alive" android:value="false" />
        <activity
            android:name="com.termux.app.HomeActivity"
            android:exported="true"
            android:launchMode="singleTask"
            android:theme="@style/LauncherTheme"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <activity
            android:name="com.termux.app.TerminalActivity"
            android:exported="false"
            android:launchMode="singleTask"
            android:theme="@android:style/Theme.DeviceDefault.NoActionBar"
            android:configChanges="orientation|screenSize|keyboard|keyboardHidden|screenLayout|smallestScreenSize|density|uiMode" />
        <activity
            android:name="com.termux.app.SettingsActivity"
            android:exported="false"
            android:theme="@style/LauncherTheme" />
        <activity
            android:name="com.termux.app.FilesActivity"
            android:exported="false"
            android:theme="@style/LauncherTheme" />
        <service android:name="com.termux.app.TerminalService" android:exported="false" />
    </application>
</manifest>
""")

# The terminal is now the only launcher entry.
library = BASE / "AndroidManifest.xml"
replace(library, """            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
            <intent-filter>
                <category android:name="android.intent.category.SECONDARY_HOME" />
            </intent-filter>
            <meta-data android:name="android.app.shortcuts" android:resource="@xml/lorie_shortcuts" />
""", "")
# The desktop opens sideways by default.
replace(BASE / "res/xml/preferences.xml", 'app:key="forceOrientation" app:defaultValue="auto"',
        'app:key="forceOrientation" app:defaultValue="landscape"')

# The name and the icon of the X server are not shown anywhere. Its licence file stays in the sources.
strings = BASE / "res/values/strings.xml"
replace(strings, '<!ENTITY TERMUX_X11_APP_NAME "Termux:X11">', '<!ENTITY TERMUX_X11_APP_NAME "Linux Desktop">')
replace(strings, '<!ENTITY TERMUX_APP_NAME "Termux">', '<!ENTITY TERMUX_APP_NAME "Linux Desktop">')
for translated in (BASE / "res").glob("values*/strings.xml"):
    translated.write_text(translated.read_text().replace("Termux:X11", "Linux Desktop"))
replace(JAVA / "LorieApp.java", '.setContentTitle("Termux:X11")', '.setContentTitle("Linux Desktop")')
replace(JAVA / "LorieApp.java", '"Termux:X11 already has', '"Linux Desktop already has')
replace(library, 'android:label="Termux:X11 KeyInterceptor"', 'android:label="Linux Desktop: клавиатура"')

foreground = (root / "lorie-app/src/main/res/drawable/ic_ld_foreground.xml").read_text()
shutil.copy(root / "lorie-app/src/main/res/drawable/ic_ld_foreground.xml", BASE / "res/drawable/ic_ld_foreground.xml")
(BASE / "res/drawable/ic_ld_background.xml").write_text(
    '<shape xmlns:android="http://schemas.android.com/apk/res/android"><solid android:color="#ff252c46" /></shape>\n')
for icon in ("lorie_ic_launcher.xml", "lorie_ic_launcher_round.xml"):
    (BASE / "res/mipmap-anydpi-v26" / icon).write_text(
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@drawable/ic_ld_background" />\n'
        '    <foreground android:drawable="@drawable/ic_ld_foreground" />\n'
        '</adaptive-icon>\n')
(BASE / "res/drawable/ic_x11_icon.xml").write_text(
    foreground.replace('android:width="108dp" android:height="108dp"', 'android:width="24dp" android:height="24dp"')
    .replace("#ffe4e6f4", "#ffffffff").replace("#ff7fdca0", "#ffffffff"))
print("patched")
