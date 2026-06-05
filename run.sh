#!/usr/bin/env bash
# Compile and run the Tic-Tac-Toe Java backend.
# Usage: ./run.sh [port]   (default port 8080)
set -e

PORT="${1:-8080}"
DIR="$(cd "$(dirname "$0")" && pwd)"

echo "Compiling Java backend…"
javac -d "$DIR/out" "$DIR/server/TicTacToeServer.java"

echo "Starting server on port $PORT…"
echo "Open http://localhost:$PORT/ in your browser."
# Run from project root so data/ and web/ resolve correctly.
cd "$DIR"
java -cp "$DIR/out" TicTacToeServer "$PORT" "$DIR/web"
