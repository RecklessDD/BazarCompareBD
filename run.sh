#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"
mkdir -p out
javac -cp "lib/*" -d out $(find src/main/java -name "*.java")
exec java -cp "lib/*:out" com.bazaarcompare.Main "$@"
