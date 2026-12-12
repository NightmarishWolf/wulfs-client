#!/bin/bash
# Builds Wülfs Client as an overlay on the official Mindustry jar.
# out/wulfs-client-overlay.jar = only the client's classes + patched game classes + assets
# out/Mindustry-wulfs.jar      = official jar with the overlay merged in (for testing)
set -e
cd "$(dirname "$0")"
GAME=${GAME:-../Mindustry.jar}
rm -rf build out; mkdir -p build/classes out
find src patches -name '*.java' > build/sources.txt
javac -nowarn -encoding UTF-8 --release 17 -cp "$GAME" -d build/classes @build/sources.txt 2>&1 | grep -v "^Note:\|Picked up" | tee build/javac.log || true
if grep -q "error" build/javac.log; then echo "BUILD FAILED"; exit 1; fi
test -f build/classes/wulfsclient/WulfsClient.class
cp -r assets/. build/classes/
(cd build/classes && jar cf ../../out/wulfs-client-overlay.jar .)
cp "$GAME" out/Mindustry-wulfs.jar
(cd build/classes && jar uf ../../out/Mindustry-wulfs.jar .)
echo built client
