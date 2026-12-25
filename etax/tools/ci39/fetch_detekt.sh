#!/usr/bin/env bash
# Same version and digest already enforced by ci36/detekt.sh.
set -euo pipefail
jar="${RUNNER_TEMP:?}/detekt.jar"
path=io/gitlab/arturbosch/detekt/detekt-cli/1.23.8/detekt-cli-1.23.8-all.jar
digest=3afe89a11120303c73c9bdda3d8fe558dd9070a6937d27819ddc04b275381245
if [[ ! -f "$jar" ]]; then
    temporary=$(mktemp "$RUNNER_TEMP/detekt.XXXXXX")
    trap 'rm -f "$temporary"' EXIT
    code=$(curl --connect-timeout 15 --max-time 90 --silent --show-error --location --proto '=https' \
        --output "$temporary" --write-out '%{http_code}' "https://maven-central.storage-download.googleapis.com/maven2/$path")
    if [[ "$code" == 404 ]]; then
        code=$(curl --connect-timeout 15 --max-time 90 --silent --show-error --location --proto '=https' \
            --output "$temporary" --write-out '%{http_code}' "https://repo.maven.apache.org/maven2/$path")
    fi
    if [[ "$code" != 200 ]]; then
        echo "detekt download HTTP status code $code" >&2
        exit 1
    fi
    echo "$digest  $temporary" | sha256sum -c -
    mv "$temporary" "$jar"
fi
echo "$digest  $jar" | sha256sum -c -
