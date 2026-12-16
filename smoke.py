"""Run on a fresh English API 35 emulator with the typed APK. Set ANDROID_SERIAL if needed."""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def shell(*args, timeout=20):
    serial = os.environ.get("ANDROID_SERIAL")
    device = ["-s", serial] if serial else ["-e"]
    return subprocess.check_output(
        ["adb", *device, "shell", *map(str, args)], timeout=timeout, text=True
    ).strip()


def snapshot(package="dev.freedive", rotation=None):
    # Keep transient XML on the disposable emulator. Never print a UI dump.
    deadline = time.monotonic() + 30
    while (remaining := deadline - time.monotonic()) > 0:
        try:
            xml = shell("""
                f=/data/local/tmp/freedive-$$.xml
                trap 'rm -f "$f"' EXIT
                uiautomator dump "$f" >/dev/null 2>&1 && test -s "$f" && cat "$f" || true
            """, timeout=min(15, remaining))
            tree = ET.fromstring(xml)
        except subprocess.TimeoutExpired:
            continue
        except ET.ParseError:
            time.sleep(.3)
            continue
        current = int(tree.attrib["rotation"])
        nodes = [n for n in tree.iter("node") if n.get("package") == package]
        if nodes and (rotation is None or current == rotation):
            return current, nodes
    raise AssertionError(f"Screen unavailable for {package} at rotation {rotation}")


def bounds(node):
    return tuple(map(int, re.findall(r"-?\d+", node.get("bounds"))))


def find(kind, text=None, nodes=None):
    # Share a page between adjacent checks, never across an input or scroll.
    for direction in (0, 1, 1, -1, -1, -1, None):
        if nodes is None:
            _, nodes = snapshot()
        matches = [n for n in nodes if n.get("class") == f"android.widget.{kind}"
                   and (text is None or n.get("text") == text)]
        if len(matches) > 1:
            raise AssertionError(f"Ambiguous {kind} {text}")
        if matches:
            left, top, right, bottom = bounds(matches[0])
            if left < right and top < bottom and matches[0].get("visible-to-user") != "false":
                return matches[0], nodes
        if direction is None:
            break
        scroll = next((n for n in nodes if n.get("scrollable") == "true"
                       and "Horizontal" not in n.get("class", "")), None)
        if scroll is None and direction:
            break
        if direction:
            left, top, right, bottom = bounds(scroll)
            x, y = (left + right) // 2, (top + bottom) // 2
            delta = direction * ((bottom - top) // 4)
            shell("input", "swipe", x, y + delta, x, y - delta, 300)
        nodes = None
        time.sleep(.3)
    raise AssertionError(f"Missing visible {kind} {text}")


def touch(node):
    left, top, right, bottom = bounds(node)
    shell("input", "tap", (left + right) // 2, (top + bottom) // 2)


def button(label, enabled=True, nodes=None):
    node, _ = find("Button", label, nodes)
    if node.get("enabled") != str(enabled).lower():
        raise AssertionError(f"Expected {label} enabled={enabled}")
    if enabled and node.get("clickable") != "true":
        raise AssertionError(f"{label} is not clickable")
    return node


def tap(label):
    touch(button(label))


def expect(status, ready=False, nodes=None):
    _, nodes = find("TextView", status, nodes)
    return button("Confirm", enabled=ready, nodes=nodes)


def type_command(command, preview=True):
    field, _ = find("EditText")
    touch(field)
    deletes = ["KEYCODE_DEL"] * len(field.get("text", ""))
    shell("input", "keyevent", "KEYCODE_MOVE_END", *deletes)
    shell("input", "text", command.replace(" ", "%s"))
    find("EditText", command)
    if preview:
        shell("input", "keyevent", "KEYCODE_ENTER")


def confirm_tide():
    touch(expect("Open Tide in this list?", ready=True))
    _, nodes = find("TextView", "Tide · High water at noon")
    expect("Verified in demo · Tide", nodes=nodes)


def preview_reef():
    tap("Open Reef")
    expect("Open Reef in this list?", ready=True)


def check_rotation():
    previous = shell("wm", "user-rotation")
    if not re.fullmatch("free|lock [0-3]", previous):
        raise AssertionError("Could not read rotation policy")
    current, _ = snapshot()
    rotated = (current + 1) % 4
    try:
        shell("wm", "user-rotation", "lock", rotated)
        _, nodes = snapshot(rotation=rotated)
        button("Confirm", enabled=False, nodes=nodes)
    finally:
        try:
            if previous == "free":
                shell("wm", "user-rotation", "lock", current)
                snapshot(rotation=current)
        finally:
            shell("wm", "user-rotation", *previous.split())
    _, nodes = snapshot(rotation=current)
    if shell("wm", "user-rotation") != previous:
        raise AssertionError("Rotation policy was not restored")
    button("Confirm", enabled=False, nodes=nodes)


def check_handoff():
    before = shell("settings", "get", "global", "wifi_on")
    tap("Wi-Fi")
    touch(expect("Open Wi-Fi settings in Android?", ready=True))
    _, settings = snapshot("com.android.settings")
    if not any(n.get("text") in ("Internet", "Wi-Fi", "Wi‑Fi") for n in settings):
        raise AssertionError("Expected the Internet or Wi-Fi settings page")
    if shell("settings", "get", "global", "wifi_on") != before:
        raise AssertionError("Wi-Fi state changed")
    shell("input", "keyevent", "KEYCODE_BACK")
    expect("Handed off to Android. No change verified.")


def main():
    if not any(shell("getprop", prop) == "1" for prop in ("ro.kernel.qemu", "ro.boot.qemu")):
        raise RuntimeError("Use a disposable emulator")
    print("Typed demo on emulator API", shell("getprop", "ro.build.version.sdk"), flush=True)
    activity = "dev.freedive/.MainActivity"
    shell("am", "start", "-W", "-S", "-n", activity)
    for command in ("open Tide", "Please open Tide"):
        type_command(command)
        confirm_tide()

    tap("Where is Tide?")
    tide, nodes = find("TextView", "Tide")
    if tide.get("selected") != "true":
        raise AssertionError("Tide was not highlighted")
    expect("Found Tide. Use “Open it” to preview.", nodes=nodes)
    tap("Open it")
    confirm_tide()
    print("Typed commands, guidance, follow-up and detail checks passed.", flush=True)

    preview_reef()
    tap("Stop")
    expect("Stopped. No action pending.")
    preview_reef()
    type_command("Open Reef", preview=False)
    expect("Preview before confirming.")
    tap("Preview")
    expect("Open Reef in this list?", ready=True)
    shell("input", "keyevent", "KEYCODE_HOME")
    shell("am", "start", "-W", "--activity-single-top", "-n", activity)
    _, nodes = find("EditText", "Open Reef")
    expect("Session paused. Preview again.", nodes=nodes)
    preview_reef()
    check_rotation()
    print("Stop, edit, background and rotation checks passed.", flush=True)

    for command in ("open Ti", "delete Tide", "do not open Reef"):
        type_command(command)
        expect("No match. Try “Where is Tide?” or “Open camera”.")
    preview_reef()
    tap("Change list")
    touch(button("Confirm", enabled=False))
    expect("List changed. Preview again.")
    tap("Where is Tide?")
    expect("Multiple matches. Change the list and try again.")
    type_command("open Tide")
    expect("Multiple matches. Change the list and try again.")
    print("Missing, unsupported, negated, stale and ambiguous commands refused.", flush=True)
    check_handoff()
    print("Wi-Fi handoff passed.")


if __name__ == "__main__":
    main()
