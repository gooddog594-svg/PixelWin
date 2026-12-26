#!/usr/bin/env bash
# Run from a checkout with a JDK. The optional argument is a local copy of the pinned runtime.
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
core=app/src/main/java/com/winlator/cmod/core
sources=(
    Callback ComponentRepair LaunchMonitor LiteRecovery SaveBackup OutputScale RuntimeFiles RuntimePack RuntimeRepair
    StartupAttempt StartupCheck SteamLibrary Transfer WineDrive WineLog WineProcesses
)
files=()
for name in "${sources[@]}"; do files+=("$core/$name.java"); done
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d "$out" "${files[@]}" tests/*Test.java tests/SteamRecoverySoak.java
for file in tests/*Test.java; do
    name=$(basename "$file" .java)
    echo "Running $name"
    case "$name" in
        WineProcessesTest) (ulimit -n 64; java -cp "$out" com.winlator.cmod.core.WineProcessesTest) ;;
        SaveBackupTest) java -Xmx48m -cp "$out" SaveBackupTest ;;
        RuntimePackTest) java -cp "$out" RuntimePackTest "$@" ;;
        *) java -cp "$out" "$name" ;;
    esac
done
(ulimit -n 64; java -Xmx64m -cp "$out" SteamRecoverySoak "${PW_CYCLES:-30}" "${PW_PAUSE_MS:-0}")
if [[ "${PW_RECOVERY_SAMPLE:-0}" == 1 ]]; then
    for locale in en tr ja; do
        echo "Checking delayed DLL errors under $locale"
        (ulimit -n 64; java -Duser.language="$locale" -Dfile.encoding=UTF-8 -Xmx64m -cp "$out" SteamRecoverySoak 100 1600)
    done
fi
