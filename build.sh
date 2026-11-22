#!/usr/bin/env bash
# Builds dist/kernox.jar without Gradle (needs only a JDK 17+).
set -euo pipefail
cd "$(dirname "$0")"
MONTOYA_VERSION=2025.5
LIB="libs/montoya-api-$MONTOYA_VERSION.jar"

if [ ! -f "$LIB" ]; then
  mkdir -p libs
  curl -fsSL -o "$LIB" "https://repo1.maven.org/maven2/net/portswigger/burp/extensions/montoya-api/$MONTOYA_VERSION/montoya-api-$MONTOYA_VERSION.jar"
fi

rm -rf build/classes && mkdir -p build/classes dist
find src/main/java -name '*.java' > build/sources.txt
javac --release 17 -encoding UTF-8 -Xlint:-options -cp "$LIB" -d build/classes @build/sources.txt
cp -r src/main/resources/. build/classes/
rm -f dist/kernox.jar
jar --create --file dist/kernox.jar -C build/classes .
echo "Built dist/kernox.jar"
