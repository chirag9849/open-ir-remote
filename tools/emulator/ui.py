#!/usr/bin/env python3
"""Reads a `uiautomator dump` file for tools/emulator_test.sh. Standard library only.

  ui.py find  DUMP PATTERN            centre "x y" of the first node whose text or description matches
  ui.py after DUMP ANCHOR PATTERN     the same, for the first match that comes after ANCHOR on the screen
  ui.py attr  DUMP PATTERN NAME       an attribute (text, checked, class, bounds...) of the first match
  ui.py has   DUMP PATTERN [CLASS]    exit 0 when a node matches (and its class ends with CLASS)
  ui.py size  DUMP                    "width height" of the screen
  ui.py texts DUMP                    every text and description on the screen, one per line, for the log

PATTERN is a Python regular expression matched against the whole text (case-insensitive).
"@EditText" (or any "@" + class name ending) matches by class instead. Clickable matches come first.
Exit code 1 when nothing matches.
"""
import re
import sys
import xml.etree.ElementTree as ET


def nodes(path):
    with open(path, encoding="utf-8", errors="replace") as f:
        data = f.read()
    data = data[data.find("<?xml"):] if "<?xml" in data else data[data.find("<hierarchy"):]
    return list(ET.fromstring(data).iter("node"))


def matches(node, pattern):
    if pattern.startswith("@"):
        return node.get("class", "").endswith(pattern[1:])
    rx = re.compile(pattern, re.I | re.S)
    return any(rx.fullmatch(node.get(a, "") or "") for a in ("text", "content-desc"))


def centre(node):
    x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", node.get("bounds", "[0,0][0,0]")))
    return (x1 + x2) // 2, (y1 + y2) // 2


def pick(found):
    # A button and its label often share a text; the clickable one is the one to tap.
    found.sort(key=lambda n: n.get("clickable") != "true")
    return found[0] if found else None


def main(argv):
    cmd, path = argv[1], argv[2]
    all_nodes = nodes(path)
    if cmd == "texts":
        for n in all_nodes:
            t, d = n.get("text", ""), n.get("content-desc", "")
            if t or d:
                extra = " [checked]" if n.get("checked") == "true" else ""
                print(f"  {n.get('class', '').split('.')[-1]}: {t!r}{' desc=' + repr(d) if d else ''}{extra}")
        return 0
    if cmd == "has":
        cls = argv[4] if len(argv) > 4 else ""
        return 0 if any(matches(n, argv[3]) and n.get("class", "").endswith(cls) for n in all_nodes) else 1
    if cmd == "size":
        print(max(centre(n)[0] * 2 for n in all_nodes[:1]), max(centre(n)[1] * 2 for n in all_nodes[:1]))
        return 0
    if cmd == "after":
        anchor, pattern = argv[3], argv[4]
        start = next((i for i, n in enumerate(all_nodes) if matches(n, anchor)), None)
        if start is None:
            return 1
        n = next((n for n in all_nodes[start + 1:] if matches(n, pattern)), None)
    else:
        n = pick([n for n in all_nodes if matches(n, argv[3])])
    if n is None:
        return 1
    if cmd == "attr":
        print(n.get(argv[4], ""))
    else:
        print(*centre(n))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
