#!/usr/bin/env python3
"""Fail if the version in build.gradle, the launcher header and the README
header drift apart, as they have before."""
import pathlib
import re
import sys

root = pathlib.Path(__file__).resolve().parent.parent


def find(path, pattern):
    match = re.search(pattern, (root / path).read_text(encoding="utf-8"))
    if not match:
        print(f"version not found in {path}")
        sys.exit(1)
    return match.group(1)


gradle = find("app/build.gradle", r'versionName "([0-9]+\.[0-9]+\.[0-9]+)-dev"')
launcher = find(
    "app/src/main/java/com/winlator/cmod/LiteActivity.java",
    r"PIXELWIN\s+/\s+([0-9]+\.[0-9]+\.[0-9]+)\s+DEV",
)
readme = find("README.md", r"# PixelWin ([0-9]+\.[0-9]+\.[0-9]+)-dev")

versions = {"build.gradle": gradle, "LiteActivity": launcher, "README": readme}
if len(set(versions.values())) != 1:
    print("version drift:", versions)
    sys.exit(1)
print(f"Version {gradle} consistent across build.gradle, launcher and README")
