#!/bin/bash
# Downloads the official Mindustry jar this client is built against (see GAME_BUILD).
set -e
cd "$(dirname "$0")"
BUILD=$(cat GAME_BUILD)
if [ ! -f Mindustry.jar ]; then
  curl -fL -o Mindustry.jar "https://github.com/Anuken/Mindustry/releases/download/v$BUILD/Mindustry.jar"
fi
echo "Mindustry $BUILD ready"
