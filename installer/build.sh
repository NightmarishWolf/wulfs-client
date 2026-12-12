#!/bin/bash
# Builds the Wülfs Client Installer mod with the client overlay bundled inside it.
set -e
cd "$(dirname "$0")"
GAME=${GAME:-../Mindustry.jar}
OVERLAY=${OVERLAY:-../client/out/wulfs-client-overlay.jar}
VERSION=$(grep -o 'version: "[^"]*"' ../mod.hjson | cut -d'"' -f2)
rm -rf build out; mkdir -p build/classes/wulfs-client out
javac -nowarn -encoding UTF-8 --release 17 -cp "$GAME" -d build/classes $(find src -name '*.java') 2>&1 | grep -v "^Note:\|Picked up" | tee build/javac.log || true
if grep -q "error" build/javac.log; then echo "BUILD FAILED"; exit 1; fi
test -f build/classes/wulfsinstaller/WulfsInstaller.class
cp ../mod.hjson build/classes/
cp "$OVERLAY" build/classes/wulfs-client/overlay-$VERSION.jar
if [ -d assets ]; then cp -r assets/. build/classes/; fi
(cd build/classes && jar cf ../../out/wulfs-client-installer-$VERSION.jar .)
echo built installer $VERSION
