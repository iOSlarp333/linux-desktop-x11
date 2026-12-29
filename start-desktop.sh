#!/data/data/com.termux/files/usr/bin/bash
# Ставит всё нужное при первом запуске и поднимает рабочий стол.
set -e -o pipefail
BACKUP="$HOME/storage/downloads/debian-backup.tar.gz"
READY="$TMPDIR/desktop-ready"
trap 'echo; echo "ОШИБКА: запуск остановлен, смотри строки выше"' ERR

if ! command -v proot-distro >/dev/null || { [ ! -d "$PREFIX/share/X11/xkb" ] && [ ! -d "$PREFIX/share/xkeyboard-config-2" ]; }; then
    echo "== Ставлю пакеты Termux"
    pkg update -y -o Dpkg::Options::="--force-confold"
    pkg upgrade -y -o Dpkg::Options::="--force-confold"
    pkg install -y x11-repo
    pkg install -y xkeyboard-config proot-distro
fi

if ! proot-distro login debian -- true >/dev/null 2>&1; then
    if [ -f "$BACKUP" ]; then
        echo "== Восстанавливаю Debian из копии, это надолго"
        proot-distro restore "$BACKUP"
    else
        echo "== Копия не найдена, ставлю чистый Debian"
        proot-distro install debian
    fi
fi

if ! proot-distro login debian -- sh -c 'command -v startxfce4' >/dev/null 2>&1; then
    echo "== Ставлю XFCE"
    proot-distro login debian -- bash -c "apt update && DEBIAN_FRONTEND=noninteractive apt install -y xfce4 xfce4-terminal dbus-x11"
fi

echo "== Запускаю X-сервер"
pkill -f linux-x11-server || true
rm -f "$TMPDIR/.X11-unix/X0" "$TMPDIR/.X0-lock"
(unset LD_PRELOAD LD_LIBRARY_PATH
 CLASSPATH="$LINUX_APK" exec /system/bin/app_process -Xnoimage-dex2oat /system/bin \
     --nice-name=linux-x11-server com.termux.x11.CmdEntryPoint :0) &
XPID=$!
trap 'kill $XPID 2>/dev/null || true' EXIT

for _ in $(seq 30); do
    [ -S "$TMPDIR/.X11-unix/X0" ] && break
    sleep 1
done
if [ ! -S "$TMPDIR/.X11-unix/X0" ]; then
    echo "ОШИБКА: X-сервер не запустился"
    exit 1
fi

# Драйвер Adreno включаем, только если он установлен в Debian.
GPU=()
if proot-distro login debian -- test -e /usr/lib/aarch64-linux-gnu/dri/kgsl_dri.so >/dev/null 2>&1; then
    GPU=(MESA_LOADER_DRIVER_OVERRIDE=kgsl)
fi

echo "== Запускаю рабочий стол"
touch "$READY"
proot-distro login debian --shared-tmp -- env DISPLAY=:0 "${GPU[@]}" dbus-launch --exit-with-session startxfce4
