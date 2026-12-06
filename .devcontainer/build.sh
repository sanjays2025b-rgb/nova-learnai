#!/usr/bin/env bash
# Builds the website (React) and the server (Spring Boot). Runs once when the codespace is created;
# run it again after you change the code, then: bash .devcontainer/start.sh
set -euo pipefail
cd "$(dirname "$0")/.."
echo "== Building the website"
(cd frontend && npm ci --no-audit --no-fund && npm run build)
echo "== Building the server"
(cd be && mvn -q -B -DskipTests package)
echo "Build finished."
