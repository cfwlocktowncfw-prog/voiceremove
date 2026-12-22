#!/bin/sh
# Builds a real Fabric 1.21.11 server with the built mod (runs on CI).
set -e
S=build/e2e-server
mkdir -p $S/mods
cp $(ls build/libs/*.jar | grep -v sources) $S/mods/
INSTALLER=$(curl -fsS https://meta.fabricmc.net/v2/versions/installer | jq -r '[.[]|select(.stable)][0].version')
curl -fsS -o $S/server.jar https://meta.fabricmc.net/v2/versions/loader/1.21.11/0.20.1/$INSTALLER/server/jar
curl -fsS -o $S/mods/fabric-api.jar https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/0.141.7%2B1.21.11/fabric-api-0.141.7%2B1.21.11.jar
SVC=$(curl -fsSG https://api.modrinth.com/v2/project/simple-voice-chat/version --data-urlencode 'loaders=["fabric"]' --data-urlencode 'game_versions=["1.21.11"]' | jq -r '.[0].files[0].url')
curl -fsSL -o $S/mods/voicechat.jar "$SVC"
echo eula=true > $S/eula.txt
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nspawn-protection=0\nview-distance=8\ngamemode=creative\n' > $S/server.properties
