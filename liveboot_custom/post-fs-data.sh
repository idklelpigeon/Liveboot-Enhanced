#!/system/bin/sh
# Start LiveBoot at the same early KernelSU/Magisk stage used by the original
# LiveBoot installer. Do not do slow asset reads before launch: boot display is
# the priority. Asset page-cache warm-up runs separately in the background.
MODDIR=/data/adb/modules/liveboot_custom
LOG=/data/local/tmp/liveboot_debug.log
CONFIG="$MODDIR/config/settings.conf"

# ZIP tools and module managers may normalize mode bits; fix executable paths.
/system/bin/chmod 0755 "$MODDIR/post-fs-data.sh" "$MODDIR/service.sh" \
    "$MODDIR/files/liveboot" "$MODDIR/files/libdaemonize.so" 2>/dev/null

echo "===== LIVEBOOT POST-FS-DATA START =====" >> "$LOG"

# Match the original LiveBoot KernelSU/Magisk startup pattern: launch in the
# background during post-fs-data. files/liveboot uses libdaemonize.so to detach
# app_process. Redirect every descriptor so this hook never holds boot open.
(
    "$MODDIR/files/liveboot"
    result=$?
    echo "[+] Early launcher wrapper exited: $result" >> "$LOG"
) >> "$LOG" 2>&1 < /dev/null &

{
    date
    echo "[+] UID / SELinux:"
    id
    /system/bin/getenforce 2>&1
    echo "[+] Early boot properties:"
    /system/bin/getprop init.svc.surfaceflinger 2>&1
    /system/bin/getprop init.svc.bootanim 2>&1
    echo "[+] Asynchronously launched: $MODDIR/files/liveboot"
} >> "$LOG" 2>&1

# Best-effort cache warm-up runs concurrently with the renderer, never delaying
# its first frame. Do not scan message files here: a shell read loop would load an
# entire long line into shell memory and duplicate the runtime's streaming read
# of files that may now be as large as 100 MiB. Messages and images are opened on demand.
(
    FONTS="$MODDIR/fonts"
    APK="$MODDIR/files/liveboot.apk"
    HELPER="$MODDIR/files/libdaemonize.so"
    FONT_DEFAULT=LiveBootMono.ttf
    font_name=

    if [ -r "$CONFIG" ]; then
        while IFS='=' read -r key value; do
            key=$(echo "$key" | /system/bin/sed 's/^[[:space:]]*//;s/[[:space:]]*$//')
            value=$(echo "$value" | /system/bin/sed 's/^[[:space:]]*//;s/[[:space:]]*$//')
            key=$(echo "$key" | /system/bin/tr '[:upper:]' '[:lower:]')
            case "$key" in
                font)
                    case "$value" in *[!A-Za-z0-9._-]*|'') font_name= ;; *) font_name=$value ;;
                    esac
                    ;;
            esac
        done < "$CONFIG"
    fi

    prewarm() {
        [ -f "$1" ] && [ -r "$1" ] && /system/bin/cat "$1" >/dev/null 2>&1
    }
    prewarm "$APK"
    prewarm "$HELPER"
    prewarm "$FONTS/$FONT_DEFAULT"
    case "$font_name" in
        *.ttf|*.TTF|*.otf|*.OTF)
            [ "$font_name" = "$FONT_DEFAULT" ] || prewarm "$FONTS/$font_name"
            ;;
    esac
) >/dev/null 2>&1 < /dev/null &

# Do not wait for either background task; post-fs-data must remain non-blocking.
exit 0
