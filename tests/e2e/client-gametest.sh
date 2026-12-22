#!/bin/sh
set -e
sudo apt-get update -qq && sudo apt-get install -y -qq xvfb libgl1-mesa-dri espeak-ng ffmpeg > /dev/null
mkdir -p /tmp/vr
curl -fsSL -o /tmp/vr/model.zip https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip
unzip -q -o /tmp/vr/model.zip -d /tmp/vr/model
espeak-ng -v en-us -s 120 -w /tmp/vr/say.wav "gold block"
ffmpeg -loglevel error -y -i /tmp/vr/say.wav -af apad=pad_dur=1.5 -ar 48000 -ac 1 -f s16le /tmp/vr/say.pcm
SVC=$(curl -fsSG https://api.modrinth.com/v2/project/simple-voice-chat/version --data-urlencode 'loaders=["fabric"]' --data-urlencode 'game_versions=["1.21.11"]' | jq -r '.[0].id')
set +e
VR_MODEL=/tmp/vr/model VR_AUDIO=/tmp/vr/say.pcm timeout 480 xvfb-run -a sh ./gradlew runClientGameTest -PsvcVersion=$SVC > build/client.log 2>&1
CODE=$?
grep -E "VRTEST|Heard|CHAT|Speech engine|Speech model|BUILD|went wrong|error:|Exception:|Caused by" build/client.log | head -60
if [ $CODE -ne 0 ] || ! grep -q "VRTEST PASSED" build/client.log; then echo "CLIENT TEST FAIL $CODE"; tail -60 build/client.log; exit 1; fi
