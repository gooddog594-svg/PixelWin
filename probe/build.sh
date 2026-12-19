#!/bin/bash
set -eu
cd "$(dirname "$0")"
export PATH="${ANDROID_HOME}/ndk/27.0.12077973/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
for entry in kernel32:ExitProcess user32:MessageBoxA d3d11:D3D11CreateDevice; do
  name=${entry%:*}
  printf 'LIBRARY %s.dll\nEXPORTS\n%s\n' "$name" "${entry#*:}" > "$tmp/$name.def"
  llvm-dlltool -m i386:x86-64 -d "$tmp/$name.def" -l "$tmp/$name.lib"
done
clang --target=x86_64-pc-windows-msvc -Werror -Oz -ffreestanding -fno-stack-protector -c probe.c -o "$tmp/probe.obj"
lld-link /entry:entry /nodefaultlib /timestamp:0 /subsystem:windows /out:../app/src/main/assets/PixelProbe.exe "$tmp/probe.obj" "$tmp"/*.lib
