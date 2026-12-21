#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p test-build
javac --release 8 -d test-build src/*.java
java -cp test-build pk.baithak.OnlineTest --web
java -cp test-build pk.baithak.OnlineTest
