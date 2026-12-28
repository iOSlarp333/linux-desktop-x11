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

replace(BASE / "res/xml/preferences.xml", 'app:key="fullscreen" app:defaultValue="false"',
        'app:key="fullscreen" app:defaultValue="true"')

for name in ("OverlayControls.java", "Touchpad.java"):
    shutil.copy(pathlib.Path(__file__).with_name(name), JAVA / name)
print("patched")
