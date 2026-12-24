#!/usr/bin/env bash
set -euo pipefail
tools=etax/tools/ci36
jar="${RUNNER_TEMP:?}/detekt.jar"
if [[ ! -f "$jar" ]]; then
  path=io/gitlab/arturbosch/detekt/detekt-cli/1.23.8/detekt-cli-1.23.8-all.jar
  curl --connect-timeout 15 --max-time 90 -fsSL "https://maven-central.storage-download.googleapis.com/maven2/$path" -o "$jar" ||
    curl --connect-timeout 15 --max-time 90 -fsSL "https://repo.maven.apache.org/maven2/$path" -o "$jar"
fi
echo "3afe89a11120303c73c9bdda3d8fe558dd9070a6937d27819ddc04b275381245  $jar" | sha256sum -c -
mkdir -p build
java -Xmx1100m -jar "$jar" -i app/src/main/kotlin --config "$tools/detekt.yml" \
  --baseline "$tools/detekt.xml" --report xml:build/detekt.xml "$@"
