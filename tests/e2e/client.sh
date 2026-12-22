#!/bin/sh
# Starts the real client with the mod, joins a server and checks it loads the speech model.
S=build/e2e-server
M=build/run/clientProduction/config/voiceremove/models/en
( cd $S && (sleep 400; echo stop) | java -Xmx1G -jar server.jar nogui > server.log 2>&1 ) &
mkdir -p $M
printf "onboardAccessibility:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\ntutorialStep:none\nnarrator:0\n" > build/run/clientProduction/options.txt
curl -fsSL -o build/model.zip https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip && unzip -q build/model.zip -d $M
sudo apt-get update -qq && sudo apt-get install -y -qq xvfb libgl1-mesa-dri > /dev/null
timeout 330 sh ./gradlew smokeClient -PsvcJar=$PWD/$S/mods/voicechat.jar > build/client.log 2>&1
echo "---- client log"; grep -E "VoiceRemove|voiceremove|smoke joined|Speech|vosk|VoskAPI|Exception|/ERROR|Caused by|BUILD|went wrong" build/client.log | head -80
grep -q "smoke joined the game" $S/server.log || { echo "SMOKE FAIL: client did not join"; tail -40 build/client.log; exit 1; }
grep -q "Speech model ready" build/client.log || { echo "SMOKE FAIL: speech model not loaded"; tail -40 build/client.log; exit 1; }
if grep -qE "Speech engine|Mixin apply failed|Reported exception|Unreported exception" build/client.log; then echo "SMOKE FAIL: errors"; exit 1; fi
echo "SMOKE PASSED"
