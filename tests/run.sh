#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -r "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -d "$out" app/src/main/java/org/saha/ai/core/*.java tests/CoreTest.java tests/ModelDownloadTransportTest.java
java -cp "$out" CoreTest

java -cp "$out" org.saha.ai.core.ModelDownloadTransportTest
