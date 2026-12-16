"""Run with python3 smoke.py on one fresh English API 35 emulator with the demo APK installed."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def shell(*args):
    return subprocess.check_output(
        ["adb", "-e", "shell", *map(str, args)], timeout=20, text=True
    ).strip()


def snapshot():
    # Keep the transient XML on the synthetic emulator only. Never print a UI dump.
    for _ in range(3):
        xml = shell(
            'f=/data/local/tmp/freedive-$$.xml; trap \'rm -f "$f"\' EXIT; '
            'uiautomator dump "$f" >/dev/null 2>&1 && cat "$f" || true'
        )
        try:
            tree = ET.fromstring(xml)
        except ET.ParseError:
            time.sleep(.3)
            continue
        nodes = [n for n in tree.iter("node") if n.get("package") == "dev.freedive"]
        if nodes:
            return nodes
    raise AssertionError("Freedive screen unavailable")


def bounds(node):
    return map(int, re.findall(r"-?\d+", node.get("bounds")))


def buttons(nodes, label):
    return [n for n in nodes if n.get("text") == label and n.get("enabled") == "true"
            and n.get("clickable") == "true" and n.get("class") != "android.widget.EditText"]


def find(label, *, tap=False):
    for direction in (0, 1, 1, -1, -1, -1, None):
        nodes = snapshot()
        if tap:
            matches = buttons(nodes, label)
            if len(matches) > 1:
                raise AssertionError(f"Ambiguous button {label}")
            if matches:
                left, top, right, bottom = bounds(matches[0])
                shell("input", "tap", (left + right) // 2, (top + bottom) // 2)
                return
        elif any(label in n.get("text", "") for n in nodes):
            return
        if direction is None:
            break
        scroll = next((n for n in nodes if n.get("scrollable") == "true"
                       and "Horizontal" not in n.get("class", "")), None)
        if scroll is not None and direction:
            left, top, right, bottom = bounds(scroll)
            x, y = (left + right) // 2, (top + bottom) // 2
            delta = direction * ((bottom - top) // 4)
            shell("input", "swipe", x, y + delta, x, y - delta, 300)
        time.sleep(.3)
    raise AssertionError(f"Missing {'button' if tap else 'status'} {label}")


def no_approval():
    if any(n.get("text") == "Confirm" and n.get("enabled") == "true"
           for n in snapshot()):
        raise AssertionError("Confirmation still available")


def main():
    if not any(shell("getprop", prop) == "1" for prop in ("ro.kernel.qemu", "ro.boot.qemu")):
        raise RuntimeError("Use a disposable emulator")
    shell("am", "start", "-W", "-S", "-n", "dev.freedive/.MainActivity")
    find("Where is Tide?", tap=True)
    find("Found Tide")
    no_approval()
    find("Open it", tap=True)
    find("Confirm", tap=True)
    find("High water at noon")
    no_approval()
    find("Open Reef", tap=True)
    find("Stop", tap=True)
    no_approval()
    find("Open Reef", tap=True)
    find("Change list", tap=True)
    find("List changed")
    no_approval()
    find("Where is Tide?", tap=True)
    find("Multiple matches")
    no_approval()
    print("Guide, follow-up, Stop, changed list and ambiguity checks passed.")


if __name__ == "__main__":
    main()
