#!/usr/bin/env python3
"""Reads a uiautomator dump.

  ui.py find FILE TARGET [--contains] [--top | --bottom]
                                        centre "x y" of the first node, or with --top the uppermost and with --bottom the
                                        lowest, whose text or content description is TARGET (or contains it, in any case)
  ui.py summary FILE                    one line per node with text or a description
"""
import re
import sys
import xml.etree.ElementTree as ET


def nodes(path):
    return ET.parse(path).getroot().iter("node")


def centre(bounds):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", bounds))
    return (x1 + x2) // 2, (y1 + y2) // 2


def find(path, target, contains, top, bottom):
    found = [
        centre(n.get("bounds"))
        for n in nodes(path)
        for value in (n.get("text") or "", n.get("content-desc") or "")
        if value == target or (contains and target.lower() in value.lower())
    ]
    if not found:
        return 1
    height = lambda at: at[1]
    print(*(min(found, key=height) if top else max(found, key=height) if bottom else found[0]))
    return 0


def summary(path):
    for n in nodes(path):
        text = n.get("text") or ""
        desc = n.get("content-desc") or ""
        if text or desc:
            print(f"{n.get('bounds')} text={text!r} desc={desc!r} clickable={n.get('clickable')}")
    return 0


def main(argv):
    if len(argv) >= 3 and argv[0] == "find":
        return find(argv[1], argv[2], "--contains" in argv[3:], "--top" in argv[3:], "--bottom" in argv[3:])
    if len(argv) == 2 and argv[0] == "summary":
        return summary(argv[1])
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except (ET.ParseError, FileNotFoundError):
        sys.exit(1)
