#!/bin/sh
# Tests the loader-independent code. Needs only a JDK 21.
set -e
cd "$(dirname "$0")"
rm -rf build/core-test && mkdir -p build/core-test
javac -encoding UTF-8 -d build/core-test src/main/java/dev/voiceremove/core/*.java tests/CoreTest.java
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp build/core-test CoreTest
