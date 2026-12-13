#!/usr/bin/env bash
# Run a short headless ORION training demo (Python brain + Java mission).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JAVA_DIR="$ROOT/java"
PY_DIR="$ROOT/python"
PORT="${ORION_PORT:-8765}"
EPISODES="${ORION_EPISODES:-8}"
DELAY="${ORION_DELAY:-80}"
MAZE="${ORION_MAZE:-easy}"

cd "$JAVA_DIR"
mkdir -p out
javac -d out $(find src -name '*.java')

cd "$PY_DIR"
PYTHONUNBUFFERED=1 python3 -m brain.server --host 127.0.0.1 --port "$PORT" &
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
# --terminal prints the moving 'o' dot; --maze easy is the short beginner maze.
java -cp out orion.Main --host 127.0.0.1 --port "$PORT" --episodes "$EPISODES" --delay "$DELAY" --maze "$MAZE" --terminal --headless
