#!/usr/bin/env bash
# Compile every app Java source with javac, without Gradle.
# Catches semantic errors (lambda capture, missing symbols) that a parse-only
# check misses. Needs JDK 17, an Android platform jar and network access to
# download dependency jars once into ~/.cache/pixelwin-deps.
#   ANDROID_JAR=/path/to/android.jar bash tests/compile_check.sh
set -euo pipefail
cd "$(dirname "$0")/.."
android_jar="${ANDROID_JAR:-$HOME/workspace/.android-sdk/platforms/android-35/android.jar}"
if [ ! -f "$android_jar" ]; then
    echo "Android platform jar not found: $android_jar" >&2
    echo "Set ANDROID_JAR to an android.jar from an Android SDK platform." >&2
    exit 1
fi
deps="${PIXELWIN_DEPS:-$HOME/.cache/pixelwin-deps}"
mkdir -p "$deps"
python3 - "$deps" <<'PY'
import os, pathlib, sys, zipfile
deps = [
    ("androidx.appcompat", "appcompat", "1.4.0", "aar", "google"),
    ("androidx.appcompat", "appcompat-resources", "1.4.0", "aar", "google"),
    ("androidx.preference", "preference", "1.2.1", "aar", "google"),
    ("com.google.android.material", "material", "1.6.1", "aar", "google"),
    ("androidx.activity", "activity", "1.4.0", "aar", "google"),
    ("androidx.fragment", "fragment", "1.4.0", "aar", "google"),
    ("androidx.recyclerview", "recyclerview", "1.2.0", "aar", "google"),
    ("androidx.core", "core", "1.7.0", "aar", "google"),
    ("androidx.annotation", "annotation", "1.3.0", "jar", "google"),
    ("androidx.lifecycle", "lifecycle-runtime", "2.4.0", "aar", "google"),
    ("androidx.lifecycle", "lifecycle-viewmodel", "2.4.0", "aar", "google"),
    ("androidx.lifecycle", "lifecycle-livedata-core", "2.4.0", "aar", "google"),
    ("androidx.lifecycle", "lifecycle-common", "2.4.0", "jar", "google"),
    ("androidx.savedstate", "savedstate", "1.1.0", "aar", "google"),
    ("androidx.collection", "collection", "1.1.0", "jar", "google"),
    ("androidx.drawerlayout", "drawerlayout", "1.1.1", "aar", "google"),
    ("androidx.coordinatorlayout", "coordinatorlayout", "1.1.0", "aar", "google"),
    ("androidx.viewpager2", "viewpager2", "1.0.0", "aar", "google"),
    ("androidx.transition", "transition", "1.2.0", "aar", "google"),
    ("androidx.vectordrawable", "vectordrawable", "1.1.0", "aar", "google"),
    ("androidx.vectordrawable", "vectordrawable-animated", "1.1.0", "aar", "google"),
    ("androidx.cursoradapter", "cursoradapter", "1.0.0", "aar", "google"),
    ("androidx.customview", "customview", "1.1.0", "aar", "google"),
    ("androidx.emoji2", "emoji2", "1.0.0", "aar", "google"),
    ("androidx.loader", "loader", "1.1.0", "aar", "google"),
    ("androidx.viewpager", "viewpager", "1.0.0", "aar", "google"),
    ("androidx.documentfile", "documentfile", "1.0.1", "aar", "google"),
    ("com.google.android.flexbox", "flexbox", "3.0.0", "aar", "google"),
    ("org.jetbrains.kotlin", "kotlin-stdlib", "1.6.0", "jar", "central"),
    ("com.squareup.retrofit2", "retrofit", "2.9.0", "jar", "central"),
    ("com.squareup.retrofit2", "converter-gson", "2.9.0", "jar", "central"),
    ("com.squareup.okhttp3", "okhttp", "4.9.3", "jar", "central"),
    ("com.squareup.okio", "okio", "2.8.0", "jar", "central"),
    ("com.google.code.gson", "gson", "2.8.8", "jar", "central"),
    ("org.tukaani", "xz", "1.7", "jar", "central"),
    ("org.apache.commons", "commons-compress", "1.20", "jar", "central"),
    ("com.github.luben", "zstd-jni", "1.5.2-3", "aar", "central"),
    ("com.google.guava", "listenablefuture", "1.0", "jar", "central"),
    ("org.jetbrains", "annotations", "13.0", "jar", "central"),
]
out = pathlib.Path(sys.argv[1])
for group, art, ver, kind, repo in deps:
    name = out / f"{art}-{ver}.jar"
    if name.exists():
        continue
    base = ("https://dl.google.com/dl/android/maven2/" if repo == "google"
            else "https://repo1.maven.org/maven2/")
    url = base + group.replace(".", "/") + f"/{art}/{ver}/{art}-{ver}.{kind}"
    tmp = out / "tmp.bin"
    if os.system(f"curl -L --fail -sS --max-time 60 -o {tmp} {url}") != 0:
        sys.exit(f"download failed: {url}")
    if kind == "aar":
        name.write_bytes(zipfile.ZipFile(tmp).read("classes.jar"))
    else:
        tmp.rename(name)
    print("downloaded", name.name)
PY
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/gen/com/winlator/cmod" "$work/classes"
python3 - "$work/gen/com/winlator/cmod" <<'PY'
import collections, pathlib, re, sys
refs = collections.defaultdict(set)
for path in pathlib.Path("app/src/main/java").rglob("*.java"):
    for typ, name in re.findall(r"\bR\.([a-z_]+)\.([A-Za-z0-9_]+)",
                                 path.read_text(errors="ignore")):
        refs[typ].add(name)
out = ["package com.winlator.cmod;", "public final class R {"]
value = 0x7f000000
for typ in sorted(refs):
    out.append(f" public static final class {typ} {{")
    names = sorted(refs[typ])
    bases = {n for n in names if any(m.startswith(n + "_") for m in names)}
    for name in names:
        if typ == "styleable" and name in bases:
            out.append(f"  public static final int[] {name} = new int[64];")
        else:
            value += 1
            out.append(f"  public static final int {name} = {value};")
    out.append(" }")
out.append("}")
gen = pathlib.Path(sys.argv[1])
(gen / "R.java").write_text("\n".join(out) + "\n")
(gen / "BuildConfig.java").write_text(
    "package com.winlator.cmod;\n"
    "public final class BuildConfig { public static final boolean DEBUG=false;"
    " public static final String APPLICATION_ID=\"com.winlator.cmod\";"
    " public static final String BUILD_TYPE=\"debug\"; }\n")
PY
find app/src/main/java -name "*.java" > "$work/sources.txt"
echo "$work/gen/com/winlator/cmod/R.java" >> "$work/sources.txt"
echo "$work/gen/com/winlator/cmod/BuildConfig.java" >> "$work/sources.txt"
cp=$(echo "$deps"/*.jar | tr ' ' ':')
javac -encoding UTF-8 -nowarn -cp "$android_jar:$cp:app/libs/MidiSynth/MidiSynth.jar" \
    -d "$work/classes" @"$work/sources.txt"
echo "COMPILE_CHECK_PASSED $(find "$work/classes" -name '*.class' | wc -l) classes"
