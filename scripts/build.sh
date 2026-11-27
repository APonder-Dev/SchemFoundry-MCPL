#!/usr/bin/env bash
# SchemFoundry build: environment check, compile, unit tests, multi-version compile verification, package.
# Exit code is non-zero if any step fails.
set -euo pipefail
cd "$(dirname "$0")/.."

echo "== Checking environment"
if ! command -v java >/dev/null 2>&1 && [ -z "${JAVA_HOME:-}" ]; then
  echo "ERROR: no Java found. Install JDK 21 and JDK 25 (Gradle toolchains detect both)." >&2
  exit 2
fi
java -version 2>&1 | head -1 || true

GRADLE_ARGS=(--no-daemon --stacktrace)
# Override a broken org.gradle.java.home in ~/.gradle/gradle.properties when JAVA_HOME is valid.
if [ -n "${JAVA_HOME:-}" ] && [ -x "${JAVA_HOME}/bin/java" ]; then
  GRADLE_ARGS+=("-Dorg.gradle.java.home=${JAVA_HOME}")
fi

echo "== Compiling, testing, verifying API compatibility and packaging"
./gradlew "${GRADLE_ARGS[@]}" clean build

echo "== Artifacts"
ls -1 plugin/build/libs/SchemFoundry-*.jar api/build/libs/api-*.jar
echo "Test reports: plugin/build/reports/tests/test/index.html"
