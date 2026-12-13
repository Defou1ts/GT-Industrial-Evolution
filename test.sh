#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
BUILD=$(mktemp -d)
trap 'rm -rf "$BUILD"' EXIT
javac --release 8 -d "$BUILD" $(find src/main/java/com/gtie/domain src/test/java/com/gtie/domain -name '*.java' -print)
java -cp "$BUILD" com.gtie.domain.IndustrialNetworkTest
java -cp "$BUILD" com.gtie.domain.MilestoneLedgerTest
