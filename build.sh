#!/usr/bin/env bash
# Build (and optionally test) without Maven/Gradle: only a JDK 21+ is required.
#   ./build.sh          compile + jar  -> build/ips.jar
#   ./build.sh test     compile + jar + run unit tests
set -euo pipefail
cd "$(dirname "$0")"

SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac

rm -rf build/classes build/test-classes
mkdir -p build/classes build/test-classes

find src/main/java -name '*.java' > build/main-sources.txt
javac --release 21 -encoding UTF-8 -Xlint:all,-serial -d build/classes @build/main-sources.txt
cp -r src/main/resources/. build/classes/
printf 'Main-Class: ips.cli.Main\n' > build/manifest.txt
jar --create --file build/ips.jar --manifest build/manifest.txt -C build/classes .
echo "built build/ips.jar"

if [[ "${1:-}" == "test" ]]; then
  find src/test/java -name '*.java' > build/test-sources.txt
  javac --release 21 -encoding UTF-8 -cp build/classes -d build/test-classes @build/test-sources.txt
  shift
  java -cp "build/classes${SEP}build/test-classes" ips.testing.TestRunner build/test-classes "$@"
fi
