#!/usr/bin/env python3
"""Replaces intermediary names (class_761.method_22710) in a profile log with Yarn names.

usage: tools/decode-log.py overdrive-profile.log [mappings.tiny] > decoded.log
The mappings default to the Yarn file Loom keeps in the Gradle cache after a build.
"""
import glob
import os
import re
import sys

DEFAULT = "~/.gradle/caches/fabric-loom/1.21.4/net.fabricmc.yarn.1_21_4.*-v2/mappings.tiny"


def load(path):
    classes, methods = {}, {}
    with open(path, encoding="utf-8") as tiny:
        for line in tiny:
            part = line.rstrip("\n").split("\t")
            if part[0] == "c" and len(part) > 3:
                classes[part[2].rsplit("/", 1)[-1]] = part[3].rsplit("/", 1)[-1]
            elif len(part) > 5 and part[1] == "m":
                methods.setdefault(part[4], part[5])
    return classes, methods


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    found = sys.argv[2:] or sorted(glob.glob(os.path.expanduser(DEFAULT)))
    if not found:
        sys.exit("no mappings.tiny found; pass its path as the second argument")
    classes, methods = load(found[-1])
    with open(sys.argv[1], encoding="utf-8", errors="replace") as log:
        for line in log:
            line = re.sub(r"class_\d+(?:\$class_\d+)*", lambda m: classes.get(m.group(0), m.group(0)), line)
            sys.stdout.write(re.sub(r"method_\d+", lambda m: methods.get(m.group(0), m.group(0)), line))


if __name__ == "__main__":
    main()
