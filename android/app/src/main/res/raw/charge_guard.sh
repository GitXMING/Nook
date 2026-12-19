# Executed directly by su -c. The pipe carries only this protocol, never shell code.
PATH=/system/bin
umask 077
trap '' HUP PIPE
[ "$(id -u)" = 0 ] || exit 1
echo root
IFS=' ' read -r -t 8 action expected token || exit 1

fail() {
    echo "$1"
    exit 1
}

finish() {
    echo "$1"
    exit 0
}

released() {
    # Invalidate the receipt before the app can try to clear its own record.
    : > "$claim"
    finish "$1"
}

case "$(getprop ro.board.platform) $(uname -r) $(getprop ro.vendor.build.fingerprint)" in
    "mt6755 3.18.79 T03S/T03S/T03S:8.1.0/O11019/1609328566:user/release-keys") device=tablet ;;
    "pineapple 6.1.138-android14-11-g0c3d559bcd85-ab14529422 Xiaomi/houji/houji:14/UKQ1.240624.001/OS3.0.307.0.WNCCNXM:user/release-keys") device=phone ;;
    *) fail unsupported ;;
esac

# Open without truncation. mksh marks extra descriptors close-on-exec, so
# pass a duplicate of the open file description to toybox flock as stdin.
claim=/dev/.nook-charge
exec 9<> "$claim"
tries=0
until flock -n 0 <&9; do
    [ "$tries" -lt 12 ] || fail busy
    tries=$((tries+1))
    sleep 0.25
done
boot=$(cat /proc/sys/kernel/random/boot_id) || fail unsupported
[ -n "$boot" ] || fail unsupported

# Never open the tablet's write node for reading. Even reading it can stop charging.
read_state() {
    state=unknown
    if [ "$device" = tablet ]; then
        detail=$(cat /proc/mtk_battery_cmd/battery_cmd) || return
        case "$detail" in
            *"=> get_usb_current_unlimited=0,
cmd_discharging = -1") state=clear ;;
            *"=> get_usb_current_unlimited=0,
cmd_discharging = 0") state=releasing ;;
            *"=> get_usb_current_unlimited=0,
cmd_discharging = 1") state=paused ;;
        esac
    else
        suspended=$(cat /sys/class/qcom-battery/input_suspend) || return
        night=$(cat /sys/class/qcom-battery/night_charging) || return
        case "$suspended:$night" in
            0:0) state=clear ;;
            0:1) state=external ;;
            1:0) state=paused ;;
        esac
    fi
}

require_clear() {
    case "$state" in
        clear) ;;
        releasing) fail releasing ;;
        external|paused) fail blocked ;;
        unknown) fail unsupported ;;
    esac
}

may_pause() {
    # The tablet reports mains power separately from a computer's USB port.
    if [ "$(cat /sys/class/power_supply/usb/online)" != 1 ]; then
        [ "$device" = tablet ] && [ "$(cat /sys/class/power_supply/ac/online)" = 1 ] || return 1
    fi
    [ "$(cat /sys/class/power_supply/battery/status)" = Charging ] &&
        [ "$(cat /sys/class/power_supply/battery/health)" = Good ] || return 1
    capacity=$(cat /sys/class/power_supply/battery/capacity) || return 1
    [ "$capacity" -ge "$1" ] && [ "$capacity" -le 100 ] || return 1
    read_state
    [ "$state" = clear ]
}

# Redirection must succeed before entering this function. An open failure is
# different from an error returned after issuing a command to the driver.
write_pause() {
    attempted=1
    echo "$1"
}

# Only the original guard after an observed transition or the holder of its
# verified receipt may reach this function. Supply status can now be offline.
restore() {
    for attempt in 1 2 3 4 5; do
        read_state
        case "$state" in
            clear|releasing|external) released "$1" ;;
            paused)
                if [ "$attempt" = 1 ] || [ "$attempt" = 4 ]; then
                    if [ "$device" = tablet ]; then
                        echo '0 0' > /proc/mtk_battery_cmd/current_cmd
                    else
                        echo 0 > /sys/class/qcom-battery/input_suspend
                    fi
                fi
                ;;
        esac
        sleep 0.25
    done
    read_state
    case "$state" in
        clear|releasing|external) released "$1" ;;
        paused) fail failed ;;
        *) fail unknown ;;
    esac
}

read_state
case "$action" in
    check|inspect)
        [ "$state" != unknown ] || fail unsupported
        [ "$action" = inspect ] || require_clear
        echo "$boot"
        finish done
        ;;
    recover)
        case "$state" in
            clear|releasing|external) released done ;;
            paused)
                [ "$boot" = "$expected" ] && [ -n "$token" ] &&
                    [ "$(cat "$claim")" = "$boot $token" ] || fail unknown
                restore done
                ;;
            *) fail unknown ;;
        esac
        ;;
    prepare)
        [ "$boot" = "$expected" ] && [ -n "$token" ] || fail unknown
        require_clear
        : > "$claim"
        echo ready || exit 1
        ;;
    *) exit 1 ;;
esac

# No driver write on EOF, timeout or cancellation before the pause request.
IFS=' ' read -r -t 8 command stop || finish done
[ "$command" = pause ] || finish done
case "$stop" in
    [2-9][05]) ;;
    *) finish done ;;
esac
may_pause "$stop" || finish done

attempted=0
if [ "$device" = tablet ]; then
    write_pause '0 1' > /proc/mtk_battery_cmd/current_cmd
else
    write_pause 1 > /sys/class/qcom-battery/input_suspend
fi
result=$?
[ "$attempted" = 1 ] || finish not_applied
# Reconcile an attempted write even if the app or the reply pipe is gone.
for attempt in 1 2 3 4; do
    read_state
    [ "$state" = paused ] && break
    [ "$attempt" = 4 ] || sleep 0.25
done
case "$state" in
    clear|releasing|external) finish not_applied ;;
    paused) ;;
    *) fail unknown ;;
esac

# Armed before acknowledgement. A failed receipt or broken pipe must also restore.
echo "$boot $token" > "$claim" || restore not_applied
[ "$result" = 0 ] || restore not_applied
echo paused || restore done
while IFS= read -r -t 90 command && [ "$command" = ping ]; do
    read_state
    case "$state" in clear|releasing|external) released done ;; esac
    [ "$state" = paused ] && [ "$(id -u)" = 0 ] || break
    echo alive || break
done
restore done
