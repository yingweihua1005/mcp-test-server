#!/bin/bash
set -euo pipefail

cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21}"

shopt -s nullglob
jars=(target/mcp-test-server-[0-9]*.jar)
if (( ${#jars[@]} != 1 )); then
    echo "请先执行 mvn clean package，确保 target 中只有一个服务 JAR。" >&2
    exit 1
fi

exec "$JAVA_HOME/bin/java" -jar "${jars[0]}"
