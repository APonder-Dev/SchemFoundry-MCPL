#!/usr/bin/env bash
# Builds SchemFoundry, installs it into the DrugRun Paper 26.3 server and runs the in-plugin self-test there.
# The server must be stopped. The world is backed up to run/drugrun-backup/<timestamp> first, because the
# self-test leaves a deepslate site around X 2048, Z 2048.
#
#   scripts/smoke/drugrun-26.3.sh [server-dir] [java25]
set -euo pipefail
cd "$(dirname "$0")/../.."

SERVER="${1:-/c/Users/Ghost/Desktop/DrugRun}"
JAVA="${2:-C:/Program Files/Java/jdk-25.0.3/bin/java.exe}"

if [ ! -f "$SERVER/server.jar" ]; then
  echo "ERROR: $SERVER/server.jar not found" >&2
  exit 2
fi

ARGS=()
if [ -n "${JAVA_HOME:-}" ] && [ -x "${JAVA_HOME}/bin/java" ]; then
  ARGS+=("-Dorg.gradle.java.home=${JAVA_HOME}")
fi
./gradlew "${ARGS[@]}" :plugin:jar -q

BACKUP="run/drugrun-backup/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$BACKUP"
cp -r "$SERVER/world" "$BACKUP/"
echo "World backed up to $BACKUP"

cp plugin/build/libs/SchemFoundry-*.jar "$SERVER/plugins/"
python scripts/smoke/run_selftest.py "$SERVER" "$JAVA" --restart
