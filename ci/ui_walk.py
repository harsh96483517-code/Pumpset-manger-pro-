#!/usr/bin/env python3
"""UI smoke walk for a running emulator: tabs, a customer-add flow and a crash check.

Usage: ui_walk.py <label> <screenshot-dir>
Hard failures (exit 1): app not showing its tab bar, process died, FATAL EXCEPTION / ANR in logcat.
The scripted add-customer flow is reported but never fails the job (labels may change).
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.pumpset.manager"
LABEL, SHOTS = sys.argv[1], sys.argv[2]
hard_fail = []


def adb(*args, **kw):
    try:
        return subprocess.run(["adb", *args], capture_output=True, text=True, timeout=45, **kw)
    except subprocess.TimeoutExpired:
        print("   (adb call timed out:", " ".join(args)[:60], ")")
        return subprocess.CompletedProcess(args, 1, "", "timeout")


def dump():
    for _ in range(4):
        r = adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        if "dumped" in (r.stdout + r.stderr):
            break
        time.sleep(1.5)
    raw = adb("shell", "cat", "/sdcard/ui.xml").stdout
    if "<?xml" not in raw:
        return []
    try:
        root = ET.fromstring(raw[raw.index("<?xml"):])
    except ET.ParseError:
        return []
    out = []
    for n in root.iter("node"):
        b = re.findall(r"\d+", n.get("bounds", ""))
        if len(b) != 4:
            continue
        out.append({"t": n.get("text", "") or n.get("content-desc", ""), "cls": n.get("class", ""),
                    "b": tuple(map(int, b))})
    return out


def labels(nodes):
    return [n["t"] for n in nodes if n["t"]]


def find(nodes, text):
    return sorted([n for n in nodes if n["t"] == text], key=lambda n: n["b"][1])


def tap(n):
    x1, y1, x2, y2 = n["b"]
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))


def dismiss_system_dialogs(nodes):
    """A freshly booted CI emulator sometimes shows "<system app> isn't responding" (the launcher, not our app).
    That dialog covers our window, so tap "Wait" and carry on. Returns True if one was dismissed."""
    wait, close = find(nodes, "Wait"), find(nodes, "Close app")
    if wait and close and any("isn't responding" in t for t in labels(nodes)):
        print("   (dismissing a system 'isn't responding' dialog:", [t for t in labels(nodes) if "responding" in t], ")")
        tap(wait[-1])
        time.sleep(2)
        return True
    return False


def wait_for(text, timeout=25):
    end = time.time() + timeout
    nodes = []
    while time.time() < end:
        nodes = dump()
        if find(nodes, text):
            return nodes
        if dismiss_system_dialogs(nodes):
            continue
        time.sleep(1.5)
    return nodes


def alive():
    return bool(adb("shell", "pidof", PKG).stdout.strip())


def shot(name):
    path = f"{SHOTS}/{LABEL}_{name}.png"
    with open(path, "wb") as f:
        try:
            f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=45).stdout)
        except subprocess.TimeoutExpired:
            pass
    import os
    size = os.path.getsize(path)
    print(f"   screenshot {name}: {size // 1024} KB" + ("  <-- very small, screen may be blank" if size < 60 * 1024 else ""))


def scroll_find(text, tries=5):
    w, h = map(int, re.findall(r"\d+", adb("shell", "wm", "size").stdout.splitlines()[-1])[:2])
    for _ in range(tries):
        nodes = dump()
        hit = find(nodes, text)
        if hit:
            return nodes, hit[-1]
        adb("shell", "input", "swipe", str(w // 2), str(int(h * 0.75)), str(w // 2), str(int(h * 0.30)), "350")
        time.sleep(1)
    return None, None


print(f"=== UI walk [{LABEL}] ===")
adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
nodes = wait_for("Customers", 30)
if not find(nodes, "Customers"):
    # once more: a slow first start on a cold emulator is not an app failure, but a second miss is
    print("   (tab bar not seen, starting the app again)")
    adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
    nodes = wait_for("Customers", 45)
if not find(nodes, "Customers"):
    hard_fail.append("tab bar never appeared after launch")
    print("visible:", labels(nodes)[:20])
else:
    print("Home:", labels(nodes)[:14])
    shot("home")

for tab in ["Customers", "Timer", "Expenses", "Reports", "Home"]:
    nodes = dump()
    hit = find(nodes, tab)
    if not hit:
        print(f"-- {tab}: tab label not found (bar may be compact)")
        continue
    tap(hit[-1])
    time.sleep(2.2)
    nodes = dump()
    print(f"-- {tab}:", labels(nodes)[:12])
    shot(tab.lower())
    if not alive():
        hard_fail.append(f"process died after opening {tab}")
        break

# scripted flow: Home -> Add customer -> fill form -> Save (informational)
try:
    nodes, btn = scroll_find("Add customer")
    if btn is None:
        print("FLOW add-customer: SKIPPED (button not found)")
    else:
        tap(btn)
        time.sleep(2)
        edits = [n for n in dump() if n["cls"].endswith("EditText")]
        values = ["Test%sFarmer", "9876543210", "Rampur"]  # %s = space for adb input text
        for node, value in zip(edits, values):
            tap(node)
            time.sleep(0.6)
            adb("shell", "input", "text", value)
            time.sleep(0.4)
        if "mInputShown=true" in adb("shell", "dumpsys", "input_method").stdout:
            adb("shell", "input", "keyevent", "4")  # close the keyboard only if it is open
        time.sleep(1)
        shot("customer_form")
        nodes, save = scroll_find("Save customer")
        if save is None:
            print("FLOW add-customer: FAILED (Save customer not found)")
        else:
            tap(save)
            time.sleep(2.5)
            seen = labels(dump())
            ok = any("Test Farmer" in t for t in seen)
            print("FLOW add-customer:", "OK, customer visible" if ok else "saved?, name not visible", seen[:10])
            shot("after_save")
except Exception as exc:  # never fail on the informational flow
    print("FLOW add-customer: error", exc)

if not alive():
    hard_fail.append("process died during the walk")

log = adb("logcat", "-d").stdout
bad = [l for l in log.splitlines() if "FATAL EXCEPTION" in l or f"ANR in {PKG}" in l
       or ("AndroidRuntime" in l and PKG in l and "Exception" in l)]
if bad:
    hard_fail.append("crash/ANR in logcat")
    print("\n".join(bad[:10]))
    print("\n".join(l for l in log.splitlines() if "AndroidRuntime" in l)[:3000])

if hard_fail:
    print("HARD FAILURES:", hard_fail)
    sys.exit(1)
print(f"=== UI walk [{LABEL}] passed ===")
