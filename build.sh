#!/bin/bash
# Builds everything: the client overlay, then the installer that carries it.
# Needs JDK 17+ and curl. Output: client/out/ and installer/out/
set -e
cd "$(dirname "$0")"
./get-game.sh
./check-versions.sh
client/build.sh
installer/build.sh
