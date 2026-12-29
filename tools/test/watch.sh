# kills the browser, then the game, when the test asks for it
while ! grep -q KILLBROWSER /tmp/t.log 2>/dev/null; do sleep .5; done
pkill -9 -f "user-data-dir=/tmp/shome"; echo "$(date +%T) browser killed"
while ! grep -q KILLGAME /tmp/t.log; do sleep .5; done
pkill -9 -f "KnotClient|DevLaunchInjector"; echo "$(date +%T) game killed"
for i in $(seq 1 18); do sleep 5; echo "$(date +%T) browser parts: $(pgrep -fc 'user-data-dir=/tmp/shome')"; done
