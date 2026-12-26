#!/usr/bin/env bash
# Run every host test from a checkout with a JDK 17.
# The Android workflow invokes this script too.
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
core=app/src/main/java/com/winlator/cmod/core
run() {
    echo "Running $1"
    javac -encoding UTF-8 -d "$out" "tests/$1.java" "$core/$2.java"
    java -cp "$out" "$1"
}
run TransferTest Transfer
run EnvironmentTest EnvironmentManager
run SteamTest SteamLibrary
run ScaleTest OutputScale
run LiteRecoveryTest LiteRecovery
run LogTailTest LogTail
echo "Running WineProcessesTest"
javac -encoding UTF-8 -d "$out" tests/WineProcessesTest.java "$core/WineProcesses.java"
(ulimit -n 64; java -cp "$out" com.winlator.cmod.core.WineProcessesTest)
python3 tests/version_check.py
echo "ALL_HOST_TESTS_PASSED"
