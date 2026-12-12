#!/bin/bash
# The version lives in three places; they must agree (and match the tag when releasing).
set -e
cd "$(dirname "$0")"
MOD=$(grep -o 'version: "[^"]*"' mod.hjson | cut -d'"' -f2)
CLIENT=$(grep -o 'String version = "[^"]*"' client/src/wulfsclient/WulfsClient.java | cut -d'"' -f2)
BUILD=$(cat GAME_BUILD)
BUNDLED=$(grep -o '{"[0-9.]*", "[0-9.]*", "wulfs-client/overlay-' installer/src/wulfsinstaller/WulfsInstaller.java | tail -1)
fail=0
[ "$MOD" = "$CLIENT" ] || { echo "mod.hjson says $MOD but WulfsClient.version says $CLIENT"; fail=1; }
[ "$BUNDLED" = "{\"$MOD\", \"$BUILD\", \"wulfs-client/overlay-" ] || { echo "installer's last bundled entry should be {\"$MOD\", \"$BUILD\", ...}, found $BUNDLED"; fail=1; }
if [ -n "$1" ] && [ "$1" != "v$MOD" ]; then echo "tag $1 doesn't match version $MOD"; fail=1; fi
[ $fail = 0 ] && echo "version $MOD for Mindustry $BUILD"
exit $fail
