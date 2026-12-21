# Executed by su -c. The pipe carries only this protocol, never shell code.
PATH=/system/bin
export LC_ALL=C
umask 077
set -f
trap '' HUP PIPE
[ "$(id -u)" = 0 ] || exit 1
echo root
IFS=' ' read -r -t 8 action target expected token || exit 1

fail() {
    echo "$1"
    exit 1
}

finish() {
    echo "$1"
    exit 0
}

released() {
    # Invalidate the receipt before the app can clear its own record.
    : > "$claim" || fail unknown
    finish "$1"
}

# Open without truncation. mksh marks extra descriptors close-on-exec, so
# pass a duplicate of the open file description to toybox flock as stdin.
claim=/dev/.nook-charge
exec 9<> "$claim"
tries=0
until diagnostic=$(flock -n 0 <&9 2>&1); do
    # Only lock contention returns 1 without a diagnostic on Android.
    [ "$?" = 1 ] && [ -z "$diagnostic" ] || fail lock
    [ "$tries" -lt 12 ] || fail busy
    tries=$((tries+1))
    sleep 0.25
done
boot=$(cat /proc/sys/kernel/random/boot_id) || fail unsupported
[ -n "$boot" ] || fail unsupported

supply=/sys/class/power_supply
battery=$supply/battery
mtk=/proc/mtk_battery_cmd/battery_cmd
qcom=/sys/class/qcom-battery

# A failed stat alone cannot distinguish an absent interface from denied access.
present() {
    [ -e "$1" ] && return 0
    diagnostic=$(stat "$1" 2>&1) && return 0
    case "$diagnostic" in
        *"No such file or directory") return 1 ;;
        *) fail unreadable ;;
    esac
}

special_driver() {
    driver=
    if present "$mtk"; then driver=mtk; fi
    if present "$qcom/input_suspend" || present "$qcom/night_charging"; then
        if [ "$driver" = mtk ]; then driver=both; else driver=qcom; fi
    fi
}

# The active mode is bracketed. Only an explicit auto/inhibit-charge pair
# supports a reversible pause. The awake-only mode is not equivalent.
read_behaviour() {
    modes=$(cat "$control") || return
    state=unknown
    active=
    available=" "
    for item in $modes; do
        case "$item" in
            "["*"]")
                [ -z "$active" ] || return
                item=${item#?}
                item=${item%?}
                active=$item
                ;;
        esac
        case "$item" in auto|inhibit-charge|force-discharge|inhibit-charge-awake) ;; *) return ;; esac
        case "$available" in *" $item "*) return ;; esac
        available="$available$item "
    done
    case "$active" in
        auto) case "$available" in *" inhibit-charge "*) state=clear ;; *) state=skip ;; esac ;;
        inhibit-charge) case "$available" in *" auto "*) state=paused ;; esac ;;
        force-discharge|inhibit-charge-awake) state=external ;;
    esac
}

# Only the independent MTK status node is safe to open here. Never inspect,
# stat or test its write node, even during recovery.
read_state() {
    state=unreadable
    case "$driver" in
        mtk)
            detail=$(cat "$mtk") || return
            state=unknown
            case "$detail" in
                *get_usb_current_unlimited*get_usb_current_unlimited*|*cmd_discharging*cmd_discharging*) return ;;
                *"=> get_usb_current_unlimited=0,
cmd_discharging = -1") state=clear ;;
                *"=> get_usb_current_unlimited=0,
cmd_discharging = 0") state=releasing ;;
                *"=> get_usb_current_unlimited=0,
cmd_discharging = 1") state=paused ;;
            esac
            return
            ;;
        behaviour)
            control=$battery/charge_behaviour
            allow=auto
            inhibit=inhibit-charge
            read_behaviour
            return
            ;;
        qcom)
            control=$qcom/input_suspend
            allow=0
            inhibit=1
            night=$(cat "$qcom/night_charging") || return
            ;;
        battery_enabled) control=$battery/battery_charging_enabled; allow=1; inhibit=0 ;;
        input_suspend) control=$battery/input_suspend; allow=0; inhibit=1 ;;
        *) state=unknown; return ;;
    esac
    value=$(cat "$control") || return
    state=unknown
    if [ "$driver" = qcom ] && [ "$night" != 0 ]; then
        if [ "$night:$value" = 1:0 ]; then state=external; fi
    elif [ "$value" = "$allow" ]; then
        state=clear
    elif [ "$value" = "$inhibit" ]; then
        state=paused
    fi
}

select_driver() {
    special_driver
    [ "$driver" != both ] || fail unsupported
    if [ "$target" != auto ]; then
        case "$target" in
            mtk|qcom) [ "$driver" = "$target" ] || fail unsupported ;;
            behaviour|battery_enabled|input_suspend) [ -z "$driver" ] || fail unsupported ;;
            *) fail unsupported ;;
        esac
        driver=$target
    elif [ -z "$driver" ]; then
        if present "$battery/charge_behaviour"; then
            driver=behaviour
            read_state
            [ "$state" = skip ] || return 0
        fi
        if present "$battery/battery_charging_enabled"; then
            driver=battery_enabled
        elif present "$battery/input_suspend"; then
            driver=input_suspend
        else
            fail unsupported
        fi
    fi
    read_state
}

# charging_enabled can combine other policies. It may veto a new pause, but
# must never be used for writing, attributing a pause or blocking recovery.
check_clear() {
    # Between ready and a command another owner may have paused the device.
    # A clean refusal leaves no Nook restriction (and no pending recovery).
    if [ "$1" = before_write ] && [ "$state" != clear ]; then finish done; fi
    case "$state" in
        clear) ;;
        releasing) fail releasing ;;
        external|paused) fail blocked ;;
        unreadable) fail unreadable ;;
        *) fail unsupported ;;
    esac
    if present "$battery/charging_enabled"; then
        case "$(cat "$battery/charging_enabled")" in
            1) ;;
            0) [ "$1" = before_write ] && finish done; fail blocked ;;
            *) fail unreadable ;;
        esac
    fi
}

wired() {
    [ "$(cat "$supply/usb/online")" = 1 ] || [ "$(cat "$supply/ac/online")" = 1 ]
}

may_pause() {
    wired && [ "$(cat "$battery/status")" = Charging ] || return 1
    case "$(cat "$battery/health")" in
        Good|Cool) ;;
        *) return 1 ;;
    esac
    capacity=$(cat "$battery/capacity") || return 1
    case "$capacity" in [0-9]|[1-9][0-9]|100) ;; *) return 1 ;; esac
    [ "$capacity" -ge "$1" ] && { [ "$command" = pause ] || [ "$capacity" -lt 100 ]; }
}

# Include time spent in driver calls in the observation budget. Linux reports
# uptime with two fractional digits; prefixing 1 avoids octal interpretation.
clock() {
    IFS=' ' read -r uptime idle < /proc/uptime || return 1
    ticks=$((${uptime%.*} * 100 + 1${uptime#*.} - 100))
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
                    if [ "$driver" = mtk ]; then
                        echo '0 0' > /proc/mtk_battery_cmd/current_cmd
                    else
                        echo "$allow" > "$control"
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

recover() {
    [ -n "$expected" ] && [ -n "$token" ] || fail unknown
    receipt="$expected $token"
    if [ "$target" = legacy ]; then
        # Old receipts did not identify an interface. Never pick one of two
        # candidates just because the other currently reports no pause.
        special_driver
        if [ "$driver" = both ]; then
            for driver in mtk qcom; do
                read_state
                case "$state" in clear|releasing|external) ;; *) fail unknown ;; esac
            done
            released done
        fi
    else
        driver=$target
        receipt="$receipt $driver"
    fi
    read_state
    case "$state" in
        clear|releasing|external) released done ;;
        paused)
            [ "$boot" = "$expected" ] && [ "$(cat "$claim")" = "$receipt" ] || fail unknown
            restore done
            ;;
        *) fail unknown ;;
    esac
}

case "$action" in
    recover) recover ;;
    check|prepare)
        command -v sleep >/dev/null || fail unsupported
        type=$(cat "$battery/type") || fail unreadable
        [ "$type" = Battery ] || fail unsupported
        for field in status health capacity; do
            [ -r "$battery/$field" ] || fail unreadable
        done
        [ -r "$supply/usb/online" ] || [ -r "$supply/ac/online" ] || fail unreadable
        select_driver
        check_clear
        if [ "$action" = check ]; then
            echo "$boot"
            echo "$driver"
            finish done
        fi
        [ "$target" = "$driver" ] && [ "$boot" = "$expected" ] && [ -n "$token" ] || fail unknown
        : > "$claim" || fail unknown
        echo ready || exit 1
        ;;
    *) exit 1 ;;
esac

# No driver write on EOF, timeout or cancellation before the pause request.
IFS=' ' read -r -t 8 command limit || finish done
case "$command:$limit" in
    verify:[1-8][05]) [ "$driver" != mtk ] || finish not_applied; minimum=$((limit+1)) ;;
    first:[2-9][05]) [ "$driver" = mtk ] || finish not_applied; minimum=$limit ;;
    pause:[2-9][05]) minimum=$limit ;;
    *) finish done ;;
esac
may_pause "$minimum" || finish done
read_state
check_clear before_write
if [ "$command" != pause ]; then
    clock || finish not_applied
    if [ "$command" = first ]; then deadline=$((ticks+1500)); else deadline=$((ticks+300)); fi
fi

attempted=0
if [ "$driver" = mtk ]; then
    write_pause '0 1' > /proc/mtk_battery_cmd/current_cmd
else
    write_pause "$inhibit" > "$control"
fi
result=$?
[ "$attempted" = 1 ] || finish not_applied

# Arm the receipt immediately on seeing our transition, even if the write
# returned an error or the caller has already gone away.
armed=0
stopped=0
sample=0
while :; do
    sample=$((sample+1))
    read_state
    if [ "$state" = paused ]; then
        if [ "$armed" = 0 ]; then
            echo "$boot $token $driver" > "$claim" || restore not_applied
            [ "$result" = 0 ] || restore not_applied
            armed=1
            # MTK may still report Charging for several seconds after the
            # control bit changes. Acknowledge ownership, not a proven pause.
            if [ "$command" = first ]; then echo verifying || restore done; fi
        fi
        [ "$command" = pause ] && break
        case "$(cat "$battery/health")" in
            Good|Cool) ;;
            *) restore done ;;
        esac
        case "$driver" in qcom|input_suspend) ;; *) wired || restore done ;; esac
        status=$(cat "$battery/status") || restore done
        clock && [ "$ticks" -le "$deadline" ] || restore done
        case "$driver:$status" in
            *:Discharging|*:"Not charging"|mtk:"Cmd discharging") stopped=$((stopped+1)) ;;
            *:Charging) stopped=0 ;;
            *) restore done ;;
        esac
        if [ "$stopped" = 2 ]; then
            [ "$command" = verify ] && restore verified
            break
        fi
    elif [ "$armed" = 1 ]; then
        case "$state" in clear|releasing|external) released done ;; *) restore done ;; esac
    fi
    if [ "$command" = first ] && [ "$armed" = 1 ]; then
        clock && [ "$((ticks+100))" -le "$deadline" ] || break
        # Android mksh returns 142 on timeout. Release immediately on a
        # command, EOF or read error instead of waiting for another sample.
        IFS= read -r -t 1 cancel
        [ "$?" = 142 ] || restore done
    else
        [ "$sample" -lt 6 ] || break
        if [ "$command" = verify ]; then
            clock && [ "$((ticks+50))" -le "$deadline" ] || break
        fi
        sleep 0.5 || break
    fi
done
if [ "$armed" = 0 ]; then
    case "$state" in clear|releasing|external) finish not_applied ;; *) fail unknown ;; esac
fi
# A short check never reaches the long-running heartbeat loop.
[ "$command" = pause ] || [ "$stopped" = 2 ] || restore not_applied
echo paused || restore done
while IFS= read -r -t 90 command && [ "$command" = ping ]; do
    read_state
    case "$state" in clear|releasing|external) released done ;; esac
    [ "$state" = paused ] && [ "$(id -u)" = 0 ] || break
    echo alive || break
done
restore done
