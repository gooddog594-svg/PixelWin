"""Repack four stock tar streams for the emulator, which has no ARM Zstd library."""
import lzma
import subprocess
import sys
import zipfile

# The workflow verifies the pinned runtime hash before this step.
with zipfile.ZipFile(sys.argv[1]) as source, zipfile.ZipFile(sys.argv[2], "x") as result:
    for asset in ("container_pattern_common.tzst", "dxwrapper/dxvk-1.10.1.tzst",
                  "graphics_driver/wrapper.tzst", "fexcore/fexcore-2507.tzst"):
        data = subprocess.check_output(["zstd", "-dc"], input=source.read("assets/"+asset))
        result.writestr(asset+".xz", lzma.compress(data, preset=0))
