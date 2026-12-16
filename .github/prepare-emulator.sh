#!/usr/bin/env bash
set -euo pipefail

# A stuck Android first boot can block the launcher before any APK is installed.
test "${GITHUB_ACTIONS:-}" = true
test "$(adb -e shell getprop ro.boot.qemu)" = 1
# The dialog can take several seconds to appear after the runner sends its unlock key.
for _ in {1..6}
do
    sleep 1
    if ! adb -e shell "dumpsys window displays | grep 'mCurrentFocus=.*Application Not Responding:' >/dev/null"
    then
        continue
    fi
    echo "::warning::Android stopped responding before installation. Rebooting the CI emulator once."
    adb -e reboot
    adb -e wait-for-disconnect
    adb -e wait-for-device
    until test "$(adb -e shell getprop sys.boot_completed)" = 1
    do
        sleep 1
    done
    adb -e shell input keyevent KEYCODE_WAKEUP
    adb -e shell wm dismiss-keyguard
    break
done
