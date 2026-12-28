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

# Bottom extra keys bar is never shown.
replace(main, "boolean showNow = !isInPictureInPictureMode &&",
        "boolean showNow = false && !isInPictureInPictureMode &&")

# Overlay controls and the left edge swipe menu.
replace(main, "    TouchInputHandler mInputHandler;",
        "    TouchInputHandler mInputHandler;\n    private OverlayControls mOverlay;")
replace(main, "            return mInputHandler.handleTouchEvent(lorieParent, lorieView, e);\n        });",
        "            if (mOverlay != null && mOverlay.handleEdgeSwipe(e))\n"
        "                return true;\n"
        "            return mInputHandler.handleTouchEvent(lorieParent, lorieView, e);\n        });\n"
        "        mOverlay = new OverlayControls(this, (android.view.ViewGroup) lorieParent.getParent());")
replace(main, "        getLorieView().setKeyboardVisible(false);\n\n        handler.removeCallbacks(serverWatchdog);",
        "        getLorieView().setKeyboardVisible(false);\n        if (mOverlay != null)\n"
        "            mOverlay.releaseAll();\n\n        handler.removeCallbacks(serverWatchdog);")

replace(BASE / "res/xml/preferences.xml", 'app:key="fullscreen" app:defaultValue="false"',
        'app:key="fullscreen" app:defaultValue="true"')

shutil.copy(pathlib.Path(__file__).with_name("OverlayControls.java"), JAVA / "OverlayControls.java")
print("patched")
