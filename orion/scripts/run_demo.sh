#!/usr/bin/env bash
# Run a short headless ORION training demo (Python brain + Java mission).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JAVA_DIR="$ROOT/java"
PY_DIR="$ROOT/python"
PORT="${ORION_PORT:-8765}"
EPISODES="${ORION_EPISODES:-60}"
DELAY="${ORION_DELAY:-20}"
FRESH="${ORION_FRESH:---fresh}"

cd "$JAVA_DIR"
mkdir -p out
javac -d out $(find src -name '*.java')

cd "$PY_DIR"
# shellcheck disable=SC2086
PYTHONUNBUFFERED=1 python3 -m brain.server --host 127.0.0.1 --port "$PORT" $FRESH &
BRAIN_PID=$!
cleanup() {
  kill "$BRAIN_PID" 2>/dev/null || true
  wait "$BRAIN_PID" 2>/dev/null || true
}
trap cleanup EXIT

# Wait until the port is open.
for _ in $(seq 1 50); do
  if python3 -c "import socket; s=socket.create_connection(('127.0.0.1', $PORT), 0.2); s.close()" 2>/dev/null; then
    break
  fi
  sleep 0.1
done

cd "$JAVA_DIR"
# Curriculum starts on the tiny open maze and only levels up AFTER it gets through.
java -cp out orion.Main --host 127.0.0.1 --port "$PORT" --episodes "$EPISODES" --delay "$DELAY" --curriculum --terminal --headless
