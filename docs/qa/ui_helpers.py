#!/usr/bin/env python3
"""QA helper for the running emulator: dump UI text / tap a node by text or content-desc.

Read-only except for the simulated tap. Uses adb with a writable HOME so the daemon can start.
Usage:
  python3 docs/qa/ui_helpers.py texts
  python3 docs/qa/ui_helpers.py tap-text '检查更新'
  python3 docs/qa/ui_helpers.py tap-desc '重新载入'
  python3 docs/qa/ui_helpers.py dump /path/to/out.xml
"""
import os, re, subprocess, sys, xml.etree.ElementTree as ET

SERIAL = os.environ.get("QA_SERIAL", "emulator-5554")
ADB = os.environ.get("QA_ADB", "adb")
ENV = dict(os.environ, HOME=os.environ.get("QA_HOME", "/private/tmp/qa-home"))


def adb(*args, capture=True):
    r = subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, text=True, env=ENV)
    if r.returncode != 0 and capture:
        print(r.stderr.strip(), file=sys.stderr)
    return r.stdout


def dump_xml():
    adb("shell", "uiautomator", "dump", "/sdcard/window.xml", capture=False)
    return adb("shell", "cat", "/sdcard/window.xml")


def nodes(xml):
    root = ET.fromstring(xml)
    for n in root.iter("node"):
        yield n


def center(bounds):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def main():
    cmd = sys.argv[1] if len(sys.argv) > 1 else "texts"
    if cmd == "texts":
        for n in nodes(dump_xml()):
            t = n.get("text", "")
            d = n.get("content-desc", "")
            if t or d:
                print(repr(t[:200] or d[:100]), n.get("bounds"))
    elif cmd == "dump":
        open(sys.argv[2], "w", encoding="utf-8").write(dump_xml())
        print("wrote", sys.argv[2])
    elif cmd in ("tap-text", "tap-desc"):
        want = sys.argv[2]
        attr = "text" if cmd == "tap-text" else "content-desc"
        found = None
        for n in nodes(dump_xml()):
            val = n.get(attr, "")
            if want in val or val in want and val:
                found = n
                break
        # NB: an ElementTree Element with no child elements is falsy — compare to None.
        if found is None:
            print("NOT FOUND:", want)
            sys.exit(1)
        x, y = center(found.get("bounds"))
        print("tap", (x, y), found.get(attr)[:100])
        adb("shell", "input", "tap", str(x), str(y))
    else:
        print(__doc__)


if __name__ == "__main__":
    main()
