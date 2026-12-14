#!/bin/bash
# Builds the Wülfs Client mod: the installer (swaps the client into a PC game) plus the client itself,
# which the mod runs directly where the game can't be swapped (Android) or when mod mode is picked.
# Patched game classes are NOT in here; they only go into the overlay the installer merges into the game.
set -e
cd "$(dirname "$0")"
GAME=$(realpath "${GAME:-../Mindustry.jar}")
OVERLAY=${OVERLAY:-../client/out/wulfs-client-overlay.jar}
VERSION=$(grep -o 'version: "[^"]*"' ../mod.hjson | cut -d'"' -f2)
rm -rf build out; mkdir -p build/classes/wulfs-client out
{ find src -name '*.java'; find ../client/src -name '*.java'; } > build/sources.txt
javac -nowarn -encoding UTF-8 --release 17 -cp "$GAME" -d build/classes @build/sources.txt 2>&1 | grep -v "^Note:\|Picked up" | tee build/javac.log || true
if grep -q "error" build/javac.log; then echo "BUILD FAILED"; exit 1; fi
test -f build/classes/wulfsinstaller/WulfsInstaller.class
test -f build/classes/wulfsclient/WulfsClient.class
cp ../mod.hjson build/classes/
cp -r ../client/assets/. build/classes/
cp "$OVERLAY" build/classes/wulfs-client/overlay-$VERSION.jar
if [ -d assets ]; then cp -r assets/. build/classes/; fi
# Android loads mods from classes.dex; build it when d8 is available (CI has it)
if [ -n "$D8" ]; then
  (cd build && mkdir -p dex && $D8 --min-api 26 --release --output dex ${ANDROID_JAR:+--lib "$ANDROID_JAR"} --classpath "$GAME" $(find classes -name '*.class') 2>&1 | grep -v "Picked up" | tail -5 || true)
  if [ -f build/dex/classes.dex ]; then cp build/dex/classes.dex build/classes/; echo "dexed"; else echo "DEX FAILED"; exit 1; fi
fi
(cd build/classes && jar cf ../../out/wulfs-client-installer-$VERSION.jar .)
echo built installer $VERSION
