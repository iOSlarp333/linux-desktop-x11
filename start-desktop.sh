#!/data/data/com.termux/files/usr/bin/bash
# Аргументы: имя контейнера, образ, оболочка, ускорение GPU (0/1), общая папка.
set -e -o pipefail
ID=$1 IMAGE=$2 DESKTOP=$3 WANT_GPU=$4 SHARED=$5
BACKUP="$HOME/storage/downloads/debian-backup.tar.gz"
ROOTFS="$PREFIX/var/lib/proot-distro/containers/$ID/rootfs"
trap 'echo; echo "ОШИБКА: запуск остановлен, смотри строки выше"' ERR

run() { proot-distro login "$ID" -- "$@"; }

case $DESKTOP in
    xfce) PACKAGES="xfce4 xfce4-terminal" SESSION=startxfce4 ;;
    lxqt) PACKAGES="lxqt-core openbox qterminal" SESSION=startlxqt ;;
    mate) PACKAGES="mate-desktop-environment-core mate-terminal" SESSION=mate-session ;;
    kde)  PACKAGES="kde-plasma-desktop" SESSION=startplasma-x11 ;;
    *) echo "Неизвестная оболочка: $DESKTOP"; false ;;
esac

if ! command -v proot-distro >/dev/null || { [ ! -d "$PREFIX/share/X11/xkb" ] && [ ! -d "$PREFIX/share/xkeyboard-config-2" ]; }; then
    echo "== Ставлю пакеты Termux"
    pkg update -y -o Dpkg::Options::="--force-confold"
    pkg upgrade -y -o Dpkg::Options::="--force-confold"
    pkg install -y x11-repo
    pkg install -y xkeyboard-config proot-distro
fi

if [ ! -d "$ROOTFS" ]; then
    if [ "$ID" = debian ] && [ -f "$BACKUP" ]; then
        echo "== Восстанавливаю Debian из копии"
        proot-distro restore "$BACKUP"
    else
        echo "== Скачиваю $IMAGE"
        proot-distro install "$IMAGE" --name "$ID"
    fi
fi

if ! run sh -c "command -v $SESSION" >/dev/null 2>&1; then
    echo "== Ставлю оболочку, это надолго"
    run bash -c "apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y $PACKAGES dbus-x11"
    if [ "$DESKTOP" = kde ]; then
        run bash -c "DEBIAN_FRONTEND=noninteractive apt-get install -y plasma-session-x11 kwin-x11" || true
    fi
    if [ "$DESKTOP" = xfce ]; then
        # Композитор в proot тормозит, выключаем по умолчанию.
        run sh -c 'd=/root/.config/xfce4/xfconf/xfce-perchannel-xml; mkdir -p $d; [ -f $d/xfwm4.xml ] || printf "%s\n" "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" "<channel name=\"xfwm4\" version=\"1.0\"><property name=\"general\" type=\"empty\"><property name=\"use_compositing\" type=\"bool\" value=\"false\"/></property></channel>" > $d/xfwm4.xml'
    fi
fi

if [ "$WANT_GPU" = 1 ] && ! run test -e /usr/lib/aarch64-linux-gnu/dri/kgsl_dri.so >/dev/null 2>&1; then
    echo "== Ставлю драйвер Adreno"
    case $IMAGE in
        debian*) BUILD=debian_trixie ;;
        ubuntu*) BUILD=ubuntu_noble ;;
        *) BUILD= ;;
    esac
    [ -z "$BUILD" ] || run bash -c "set -e -o pipefail
        DEBIAN_FRONTEND=noninteractive apt-get install -y curl ca-certificates libgl1-mesa-dri libglx-mesa0 libegl-mesa0 mesa-vulkan-drivers
        URL=\$(curl -fsSL https://api.github.com/repos/lfdevs/mesa-for-android-container/releases/latest | grep -o 'https://[^\"]*${BUILD}_arm64\.tar\.gz' | head -n 1)
        curl -fL -o /tmp/mesa.tar.gz \"\$URL\"
        tar -xzf /tmp/mesa.tar.gz -C /
        ldconfig
        rm /tmp/mesa.tar.gz" || echo "Драйвер не установился, продолжаю без ускорения"
fi

# Ярлык общей папки на рабочем столе.
run sh -c 'mkdir -p /mnt/shared /root/Desktop; [ -e /root/Desktop/Shared ] || ln -s /mnt/shared /root/Desktop/Shared' || true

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
[ -S "$TMPDIR/.X11-unix/X0" ] || { echo "X-сервер не запустился"; false; }

GPU=()
if [ "$WANT_GPU" = 1 ] && run test -e /usr/lib/aarch64-linux-gnu/dri/kgsl_dri.so >/dev/null 2>&1; then
    GPU=(MESA_LOADER_DRIVER_OVERRIDE=kgsl)
fi

echo "== Запускаю рабочий стол"
proot-distro login "$ID" --shared-tmp --bind "$SHARED:/mnt/shared" -- \
    env DISPLAY=:0 "${GPU[@]}" dbus-launch --exit-with-session "$SESSION"
