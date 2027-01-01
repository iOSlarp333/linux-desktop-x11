#!/data/data/com.termux/files/usr/bin/bash
# Аргументы: имя контейнера, образ, оболочка, ускорение GPU (0/1), общая папка.
set -e -o pipefail
ID=$1 IMAGE=$2 DESKTOP=$3 WANT_GPU=$4 SHARED=$5 FX=${6:-0}
BACKUP="$HOME/storage/downloads/debian-backup.tar.gz"
ROOTFS="$PREFIX/var/lib/proot-distro/containers/$ID/rootfs"
trap 'echo; echo "ОШИБКА: запуск остановлен, смотри строки выше"' ERR

run() { proot-distro login "$ID" -- "$@"; }

case $DESKTOP in
    xfce) SESSION=startxfce4 ;;
    lxqt) SESSION=startlxqt ;;
    mate) SESSION=mate-session ;;
    kde)  SESSION=startplasma-x11 ;;
    openbox) SESSION=openbox-session ;;
    *) echo "Неизвестная оболочка: $DESKTOP"; false ;;
esac

case $IMAGE in
    fedora*) FAMILY=fedora ;;
    *archlinux*) FAMILY=arch ;;
    *) FAMILY=debian ;;
esac

case $FAMILY-$DESKTOP in
    debian-xfce) PACKAGES="xfce4 xfce4-terminal dbus-x11" ;;
    debian-lxqt) PACKAGES="lxqt-core openbox qterminal dbus-x11" ;;
    debian-mate) PACKAGES="mate-desktop-environment-core mate-terminal dbus-x11" ;;
    debian-kde)  PACKAGES="kde-plasma-desktop dbus-x11" ;;
    fedora-xfce) PACKAGES="xfce4-session xfwm4 xfce4-panel xfdesktop xfce4-settings xfce4-terminal Thunar dbus-x11" ;;
    fedora-lxqt) PACKAGES="lxqt-session lxqt-panel lxqt-config openbox pcmanfm-qt qterminal lxqt-qtplugin dbus-x11" ;;
    fedora-mate) PACKAGES="mate-session-manager mate-settings-daemon mate-panel marco caja mate-terminal dbus-x11" ;;
    fedora-kde)  PACKAGES="plasma-desktop plasma-workspace-x11 kwin-x11 konsole dbus-x11" ;;
    debian-openbox|fedora-openbox) PACKAGES="openbox tint2 pcmanfm lxterminal feh dbus-x11" ;;
    arch-openbox) PACKAGES="openbox tint2 pcmanfm-gtk3 lxterminal feh ttf-dejavu dbus" ;;
    arch-xfce) PACKAGES="xfce4 xfce4-terminal dbus" ;;
    arch-lxqt) PACKAGES="lxqt openbox qterminal dbus" ;;
    arch-mate) PACKAGES="mate mate-terminal dbus" ;;
    arch-kde)  PACKAGES="plasma-desktop plasma-x11-session kwin-x11 konsole dbus" ;;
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
    case $FAMILY in
        debian)
            run bash -c "apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y $PACKAGES"
            if [ "$DESKTOP" = kde ]; then
                run bash -c "DEBIAN_FRONTEND=noninteractive apt-get install -y plasma-session-x11 kwin-x11" || true
            fi ;;
        fedora)
            run bash -c "dnf install -y --setopt=install_weak_deps=False $PACKAGES" ;;
        arch)
            # Песочница pacman и проверка места не работают внутри proot.
            run sh -c 'sed -i -e "s/^CheckSpace/#CheckSpace/" -e "s/^DownloadUser/#DownloadUser/" /etc/pacman.conf
                grep -qx DisableSandbox /etc/pacman.conf || sed -i "/^\[options\]/a DisableSandbox" /etc/pacman.conf'
            run bash -c "pacman-key --init && pacman-key --populate archlinuxarm"
            run bash -c "pacman -Syu --noconfirm --needed $PACKAGES" ;;
    esac
    if [ "$DESKTOP" = xfce ]; then
        # Композитор в proot тормозит, выключаем по умолчанию.
        run sh -c 'd=/root/.config/xfce4/xfconf/xfce-perchannel-xml; mkdir -p $d; [ -f $d/xfwm4.xml ] || printf "%s\n" "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" "<channel name=\"xfwm4\" version=\"1.0\"><property name=\"general\" type=\"empty\"><property name=\"use_compositing\" type=\"bool\" value=\"false\"/></property></channel>" > $d/xfwm4.xml'
    fi
fi

# Метка /etc/adreno-driver значит, что драйвер уже стоит (на Debian старых версий метки нет).
has_driver() { run sh -c 'test -e /etc/adreno-driver || test -e /usr/lib/aarch64-linux-gnu/dri/kgsl_dri.so' >/dev/null 2>&1; }

if [ "$WANT_GPU" = 1 ] && ! has_driver; then
    case $IMAGE in
        debian*)     ASSET='debian_trixie_arm64\.tar\.gz' ;;
        ubuntu*)     ASSET='ubuntu_noble_arm64\.tar\.gz' ;;
        fedora*)     ASSET="fedora_$(run sh -c '. /etc/os-release; echo $VERSION_ID' | tr -dc 0-9)_arm64\.tar\.gz" ;;
        *archlinux*) ASSET='archlinux_arm64\.tar' ;;
        *)           ASSET= ;;
    esac
    if [ -n "$ASSET" ]; then
        echo "== Ставлю драйвер Adreno"
        run env ASSET="$ASSET" FAMILY="$FAMILY" bash -c '
            set -e -o pipefail
            case $FAMILY in
                debian) DEBIAN_FRONTEND=noninteractive apt-get install -y curl ca-certificates libgl1-mesa-dri libglx-mesa0 libegl-mesa0 mesa-vulkan-drivers ;;
                fedora) dnf install -y curl tar gzip mesa-dri-drivers mesa-libGL mesa-libEGL mesa-vulkan-drivers ;;
                arch)   pacman -S --noconfirm --needed curl mesa vulkan-freedreno ;;
            esac
            URL=$(curl -fsSL https://api.github.com/repos/lfdevs/mesa-for-android-container/releases/latest | grep -o "https://[^\"]*$ASSET\"" | head -n 1 | tr -d "\"")
            [ -n "$URL" ] || { echo "Нет сборки драйвера для этой версии системы"; exit 1; }
            DIR=$(mktemp -d)
            curl -fL -o "$DIR/driver" "$URL"
            if [ $FAMILY = arch ]; then
                mkdir "$DIR/packages"
                tar -xf "$DIR/driver" -C "$DIR/packages"
                FILES=$(find "$DIR/packages" -name "*.pkg.tar.xz")
                pacman -U --noconfirm $FILES
                # Чтобы обновление системы не заменило драйвер обычным.
                NAMES=$(pacman -Qqp $FILES | tr "\n" " ")
                grep -q "^IgnorePkg = .*mesa" /etc/pacman.conf || sed -i "/^\[options\]/a IgnorePkg = $NAMES" /etc/pacman.conf
            else
                tar -xzf "$DIR/driver" --keep-directory-symlink -C /
                ldconfig
                if [ $FAMILY = fedora ] && ! grep -q "^excludepkgs=" /etc/dnf/dnf.conf; then
                    echo "excludepkgs=mesa*" >> /etc/dnf/dnf.conf
                fi
            fi
            rm -rf "$DIR"
            touch /etc/adreno-driver
        ' || echo "Драйвер не установился, продолжаю без ускорения"
    fi
fi

# Ярлык общей папки на рабочем столе.
run sh -c 'mkdir -p /mnt/shared /root/Desktop; [ -e /root/Desktop/Shared ] || ln -s /mnt/shared /root/Desktop/Shared' || true

# Прозрачность в LXQt рисует отдельный композитор.
if [ "$FX" = 1 ] && { [ "$DESKTOP" = lxqt ] || [ "$DESKTOP" = openbox ]; } && ! run sh -c 'command -v picom' >/dev/null 2>&1; then
    echo "== Ставлю композитор picom"
    case $FAMILY in
        debian) run bash -c "DEBIAN_FRONTEND=noninteractive apt-get install -y picom" || true ;;
        fedora) run bash -c "dnf install -y picom" || true ;;
        arch)   run bash -c "pacman -S --noconfirm --needed picom" || true ;;
    esac
fi

# Openbox сам обои не ставит.
if [ "$DESKTOP" = openbox ] && ! run sh -c 'command -v feh' >/dev/null 2>&1; then
    echo "== Ставлю программу для обоев"
    case $FAMILY in
        debian) run bash -c "DEBIAN_FRONTEND=noninteractive apt-get install -y feh" || true ;;
        fedora) run bash -c "dnf install -y feh" || true ;;
        arch)   run bash -c "pacman -S --noconfirm --needed feh" || true ;;
    esac
fi

# Настройки под телефон применяются внутри сеанса перед стартом оболочки.
mkdir -p "$ROOTFS/usr/local/bin"
cat > "$ROOTFS/usr/local/bin/ld-session" <<'SESSION_SCRIPT'
#!/bin/sh
# Аргумент: команда оболочки. LD_FX=1 включает прозрачность.
COMP=false
[ "$LD_FX" = 1 ] && COMP=true

# Блокировка экрана и управление питанием в телефоне не нужны и дают чёрный экран.
mkdir -p "$HOME/.config/autostart"
for name in light-locker xfce4-screensaver xfce4-power-manager mate-screensaver mate-power-manager org.kde.discover.notifier; do
    printf '[Desktop Entry]\nType=Application\nName=%s\nHidden=true\n' "$name" > "$HOME/.config/autostart/$name.desktop"
done

case $1 in
    startxfce4)
        xf() { xfconf-query -c xfwm4 -p "/general/$1" -n -t "$2" -s "$3" >/dev/null 2>&1 || true; }
        xf vblank_mode string off
        xf show_frame_shadow bool false
        xf show_popup_shadow bool false
        xf show_dock_shadow bool false
        xf zoom_desktop bool false
        xf use_compositing bool $COMP ;;
    mate-session)
        gsettings set org.mate.Marco.general compositing-manager $COMP 2>/dev/null || true
        gsettings set org.mate.interface enable-animations true 2>/dev/null || true ;;
    startplasma-x11)
        for tool in kwriteconfig6 kwriteconfig5; do
            command -v $tool >/dev/null || continue
            $tool --file kwinrc --group Compositing --key Enabled $COMP
            $tool --file kdeglobals --group KDE --key AnimationDurationFactor 1
            $tool --file baloofilerc --group "Basic Settings" --key Indexing-Enabled false
            break
        done ;;
    startlxqt)
        if [ "$COMP" = true ] && command -v picom >/dev/null; then
            (sleep 4; exec picom --backend xrender) &
        fi ;;
    openbox-session)
        conf="$HOME/.config/openbox"
        mkdir -p "$conf"
        [ -e "$conf/autostart" ] || echo 'tint2 &' > "$conf/autostart"
        [ -e "$conf/menu.xml" ] || cat > "$conf/menu.xml" <<'MENU'
<?xml version="1.0" encoding="UTF-8"?>
<openbox_menu xmlns="http://openbox.org/3.4/menu">
  <menu id="root-menu" label="Openbox">
    <item label="Terminal"><action name="Execute"><command>lxterminal</command></action></item>
    <item label="Files"><action name="Execute"><command>pcmanfm</command></action></item>
    <menu id="client-list-menu"/>
    <separator/>
    <item label="Reconfigure"><action name="Reconfigure"/></item>
    <item label="Exit"><action name="Exit"/></item>
  </menu>
</openbox_menu>
MENU
        if [ "$COMP" = true ] && command -v picom >/dev/null; then
            (sleep 4; exec picom --backend xrender) &
        fi ;;
esac

# Обои, выбранные в приложении: файл ~/.ld-wallpaper содержит путь к картинке.
wallpaper() {
    case $1 in
        startxfce4)
            list=$( { xfconf-query -c xfce4-desktop -l 2>/dev/null | grep '/last-image$'
                      echo /backdrop/screen0/monitorscreen/workspace0/last-image; } | sort -u)
            for prop in $list; do
                xfconf-query -c xfce4-desktop -p "$prop" -n -t string -s "$2" || return 1
                xfconf-query -c xfce4-desktop -p "${prop%last-image}image-style" -n -t int -s 5 || true
            done ;;
        mate-session) gsettings set org.mate.background picture-filename "$2" ;;
        startlxqt) pcmanfm-qt --set-wallpaper="$2" --wallpaper-mode=zoom ;;
        startplasma-x11) plasma-apply-wallpaperimage "$2" ;;
        openbox-session) feh --bg-fill "$2" ;;
    esac
}
me=$$
(
    sleep 6
    done_for=
    while kill -0 $me 2>/dev/null; do
        image=$(cat "$HOME/.ld-wallpaper" 2>/dev/null)
        if [ -n "$image" ] && [ "$image" != "$done_for" ] && [ -f "$image" ]; then
            # openbox и lxqt не запоминают обои между запусками, остальные достаточно настроить один раз.
            if [ "$image" = "$(cat "$HOME/.ld-wallpaper.applied" 2>/dev/null)" ] && [ "$1" != openbox-session ]; then
                done_for=$image
            elif wallpaper "$1" "$image" >/dev/null 2>&1; then
                done_for=$image
                echo "$image" > "$HOME/.ld-wallpaper.applied"
            fi
        fi
        sleep 3
    done
) &
exec "$1"
SESSION_SCRIPT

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
if [ "$WANT_GPU" = 1 ] && has_driver; then
    GPU=(MESA_LOADER_DRIVER_OVERRIDE=kgsl MESA_VK_WSI_PRESENT_MODE=mailbox)
fi

echo "== Запускаю рабочий стол"
# Вся память телефона видна в Linux как /mnt/sdcard.
BINDS=(--bind "$SHARED:/mnt/shared")
if [ -r /storage/emulated/0 ]; then
    BINDS+=(--bind /storage/emulated/0:/mnt/sdcard)
    mkdir -p "$ROOTFS/root/Desktop"
    [ -e "$ROOTFS/root/Desktop/Sdcard" ] || [ -L "$ROOTFS/root/Desktop/Sdcard" ] || ln -s /mnt/sdcard "$ROOTFS/root/Desktop/Sdcard"
fi
proot-distro login "$ID" --shared-tmp "${BINDS[@]}" -- \
    env DISPLAY=:0 LD_FX="$FX" "${GPU[@]}" dbus-launch --exit-with-session sh /usr/local/bin/ld-session "$SESSION"
