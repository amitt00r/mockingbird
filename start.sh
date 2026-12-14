#!/usr/bin/env bash
# Starts the backend, waits until it answers, then runs the frontend dev server (Linux and macOS).
# Ctrl+C stops both. Backend output goes to logs/backend.log.
#
#   ./start.sh
#
# Set ANTHROPIC_API_KEY first, or OPENAI_API_KEY with app.ai.provider: openai (and optionally AZURE_SPEECH_KEY /
# AZURE_SPEECH_REGION for voice). On the first run it also downloads the official AWS, Azure and Google Cloud icons for
# the whiteboard (needs python3; SKIP_CLOUD_ICONS=1 skips it).
#
# Dictation uses your own Whisper server by default (WHISPER_URL, default tcp://localhost:10300; the most accurate
# with technical terms, since it is given the interview's vocabulary). With SPEECH_TO_TEXT_PROVIDER=parakeet this
# script runs NVIDIA Parakeet in its own Docker container (stopped on exit, kept so its model is fetched once): NVIDIA's
# NIM with an NVIDIA GPU (nvidia-smi) and NGC_API_KEY (PARAKEET_GPU_IMAGE), else the CPU image (PARAKEET_IMAGE); set
# PARAKEET_URL instead to use a Parakeet server you run yourself.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_URL="http://localhost:8888/api/companies"
WAIT_SECONDS=180
LOG="$ROOT/logs/backend.log"
PARAKEET_CONTAINER="mock-interviewer-parakeet"

for cmd in java mvn npm curl; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    echo "Error: '$cmd' is not installed or not on PATH." >&2
    exit 1
  fi
done
if [ -z "${ANTHROPIC_API_KEY:-}" ] && [ -z "${OPENAI_API_KEY:-}" ]; then
  echo "Warning: neither ANTHROPIC_API_KEY nor OPENAI_API_KEY is set; the backend will not start without the selected provider's key." >&2
fi
if curl -s -o /dev/null "$BACKEND_URL"; then
  echo "Error: something is already running on port 8888. Stop it first." >&2
  exit 1
fi

mkdir -p "$ROOT/logs"
backend_pid=""
parakeet_started=""
cleanup() {
  trap - EXIT INT TERM
  if [ -n "$parakeet_started" ]; then
    echo "Stopping Parakeet (container $PARAKEET_CONTAINER, kept for next time)..."
    docker stop "$PARAKEET_CONTAINER" >/dev/null 2>&1 || true
  fi
  if [ -n "$backend_pid" ] && kill -0 "$backend_pid" 2>/dev/null; then
    echo
    echo "Stopping backend..."
    # The backend runs in its own process group (set -m), so this also stops the JVM Maven forks.
    kill -TERM -- "-$backend_pid" 2>/dev/null || kill -TERM "$backend_pid" 2>/dev/null || true
    wait "$backend_pid" 2>/dev/null || true
  fi
}
trap cleanup EXIT INT TERM

# Runs NVIDIA Parakeet's container for dictation, reusing it when its image hasn't changed. Never fatal: without it
# Preferences says why dictation is unavailable, and typing still works.
start_parakeet() {
  local image port
  if [ "$(printf '%s' "${SPEECH_TO_TEXT_PROVIDER:-}" | tr '[:upper:]' '[:lower:]')" != "parakeet" ] || [ -n "${PARAKEET_URL:-}" ]; then
    return 0
  fi
  if ! command -v docker >/dev/null 2>&1 || ! docker info >/dev/null 2>&1; then
    echo "Warning: SPEECH_TO_TEXT_PROVIDER=parakeet runs NVIDIA Parakeet in Docker, but Docker isn't running. Start" >&2
    echo "         Docker, or leave SPEECH_TO_TEXT_PROVIDER unset for Whisper. The app still works by typing." >&2
    return 0
  fi
  local run_args=()
  if command -v nvidia-smi >/dev/null 2>&1 && nvidia-smi >/dev/null 2>&1 && [ -n "${NGC_API_KEY:-}" ]; then
    image="${PARAKEET_GPU_IMAGE:-nvcr.io/nim/nvidia/parakeet-0.6b-tdt:latest}"
    port=9000
    export PARAKEET_LANGUAGE="${PARAKEET_LANGUAGE:-en-US}"
    run_args=(--gpus all --shm-size=8g -e NGC_API_KEY -e "NIM_TAGS_SELECTOR=${PARAKEET_NIM_TAGS:-type=multi}"
      -e NIM_HTTP_API_PORT=9000 -v mock-interviewer-parakeet-cache:/opt/nim/.cache)
  else
    image="${PARAKEET_IMAGE:-ghcr.io/achetronic/parakeet:latest}"
    port=5092
  fi
  export PARAKEET_URL="http://localhost:$port"
  if [ "$(docker inspect -f '{{.Config.Image}}' "$PARAKEET_CONTAINER" 2>/dev/null || true)" = "$image" ]; then
    echo "Starting Parakeet for dictation ($image)..."
    docker start "$PARAKEET_CONTAINER" >/dev/null && parakeet_started=1
  else
    docker rm -f "$PARAKEET_CONTAINER" >/dev/null 2>&1 || true
    echo "Starting Parakeet for dictation ($image; the first run downloads it, which can take a few minutes)..."
    if docker run -d --name "$PARAKEET_CONTAINER" -p "127.0.0.1:$port:$port" ${run_args[@]+"${run_args[@]}"} "$image" >/dev/null; then
      parakeet_started=1
    fi
  fi
  if [ -z "$parakeet_started" ]; then
    echo "Warning: could not start Parakeet's container; dictation stays unavailable (see docker logs $PARAKEET_CONTAINER)." >&2
  fi
}
start_parakeet

echo "Starting backend (log: logs/backend.log)..."
set -m
(cd "$ROOT/backend" && exec mvn -q spring-boot:run) >"$LOG" 2>&1 &
backend_pid=$!
set +m

printf "Waiting for backend on http://localhost:8888 "
for ((i = 0; i < WAIT_SECONDS; i++)); do
  if curl -s -o /dev/null "$BACKEND_URL"; then
    echo " ready."
    break
  fi
  if ! kill -0 "$backend_pid" 2>/dev/null; then
    echo
    echo "Error: the backend stopped while starting. Last lines of logs/backend.log:" >&2
    tail -n 30 "$LOG" >&2
    exit 1
  fi
  printf "."
  sleep 1
done
if ! curl -s -o /dev/null "$BACKEND_URL"; then
  echo
  echo "Error: the backend did not start within ${WAIT_SECONDS}s. See logs/backend.log." >&2
  exit 1
fi

cd "$ROOT/frontend"
if [ ! -d node_modules ]; then
  echo "Installing frontend dependencies..."
  npm install
fi
# The cloud icons can't be in the repository (their licences allow diagrams, not redistribution), so fetch them from
# the vendors once. Never fatal: without them only the whiteboard's AWS/Azure/GCP tabs are empty.
if [ -z "${SKIP_CLOUD_ICONS:-}" ] && [ ! -s public/whiteboard-icons/index.json ]; then
  if command -v python3 >/dev/null 2>&1; then
    echo "Downloading the official cloud architecture icons for the whiteboard (once)..."
    python3 -I scripts/import-cloud-icons.py --download --if-missing \
      || echo "Warning: could not download the cloud icons; the whiteboard's cloud tabs stay empty." >&2
  else
    echo "Note: install python3 to get the whiteboard's AWS/Azure/GCP icons (see public/whiteboard-icons/README.md)." >&2
  fi
fi
echo "Starting frontend; open the Local URL Vite prints below (normally http://localhost:5173). Ctrl+C stops both."
npm run dev
