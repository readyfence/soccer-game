#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

echo "== Python unit tests =="
cd "$ROOT/python"
python3 -m unittest discover -s tests -v

echo
echo "== Java compile + self-checks =="
cd "$ROOT/java"
mkdir -p out
javac -d out $(find src -name '*.java')
java -cp out orion.selftest.SelfChecks

echo
echo "All ORION tests passed."
