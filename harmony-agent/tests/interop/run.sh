#!/usr/bin/env bash
# JVM test ports for Android EtaBackupRepository @ bc970716.
# Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
BASE=$(cd "$HERE/../.." && pwd)
ROOT=$(cd "${PANG_REFERENCE:?Set PANG_REFERENCE to the read-only Android checkout}/app/src/main/kotlin/io/github/mangi/eta" && pwd)
mkdir -p "$BASE/dist/android48/lib"
cd "$BASE/dist/android48"
WORK=$(mktemp -d "$PWD/run.XXXXXXXX")
trap 'rm -rf "$WORK"' EXIT

get() {
  url="https://repo.maven.apache.org/maven2/${1//.//}/$2/$3/$2-$3.jar"
  test -s "lib/$2.jar" || curl --retry 2 -fSsL "$url" -o "lib/$2.jar" || { echo "$2 failed"; return 1; }
}
for k in kotlin-compiler-embeddable kotlin-stdlib kotlin-reflect kotlin-build-tools-api kotlin-daemon-embeddable kotlin-serialization-compiler-plugin-embeddable; do get org.jetbrains.kotlin "$k" 2.5.0; done
get org.jetbrains annotations 24.1.0
get org.jetbrains.kotlinx kotlinx-coroutines-core-jvm 1.11.0
for k in kotlinx-serialization-json-jvm kotlinx-serialization-core-jvm; do get org.jetbrains.kotlinx "$k" 1.12.0; done
get com.google.crypto.tink tink 1.24.0
get com.google.protobuf protobuf-java 4.33.2
get com.google.code.gson gson 2.13.2
get org.robolectric android-all 9-robolectric-4913185-2
get com.squareup.okhttp3 okhttp-jvm 5.5.1
get com.squareup.okio okio-jvm 3.17.0
sha256sum --check "$HERE/deps.sha256"
mkdir "$WORK/kt"
cp "$HERE"/kotlin/*.kt "$WORK/kt/"
# The provider entity file also contains Android UI conversion helpers. Include
# only the original entity declarations, preserving their serialization schema.
CP=$(printf "%s:" lib/*.jar)
sources=(
 "$ROOT"/data/repository/{EtaBackup*,CharacterBackupData}.kt
 "$ROOT"/data/db/{Character,Conversation}Entities.kt
 "$ROOT"/data/model/{Provider,CustomHeader,CustomBody,Model,Reasoning,SubagentSettings,ApiProtocol,Project}.kt
 "$ROOT"/data/provider/GeminiModelCapabilities.kt
 "$ROOT"/agent/model/ProviderUrls.kt
 "$ROOT"/agent/roleplay/{CharacterCard,CharacterCardException,CharacterCardCodec,CharacterCardPng,CharacterWorldbookDraft,RoleplayMessageState}.kt
)
{
echo 'package io.github.mangi.eta.data.db'
echo 'import androidx.room.*'
echo 'import kotlinx.serialization.Serializable'
echo 'import io.github.mangi.eta.data.model.*'
sed -n '/^@Serializable/,$p' "$ROOT"/data/db/ProviderEntities.kt | sed '/^internal data class ProviderWithModels(/,$d'
sed -n '/^internal data class ProviderWithModelsSeed(/,/^)/p' "$ROOT"/data/db/ProviderDao.kt
} >"$WORK/kt/ProviderEntities.kt"
{
echo 'package io.github.mangi.eta'
echo 'object R { object string {'
grep -hoE 'R.string.[A-Za-z0-9_]+' "${sources[@]}" | sort -u | cut -d. -f3 | awk '{print "const val "$1" = "NR}'
echo '}}'
} >"$WORK/kt/R.kt"
java -Xmx1200m -cp 'lib/*' org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -Xplugin=lib/kotlin-serialization-compiler-plugin-embeddable.jar -classpath "$CP" -d "$WORK/main.jar" "$WORK/kt"/*.kt "${sources[@]}"
android() {
  java -cp "lib/*:$WORK/main.jar" io.github.mangi.eta.data.repository.MainKt "$1" "$WORK/samples"
}
android export
(cd "$BASE" && node --import tsx tests/interop/roundtrip.ts "$WORK/samples")
android import
