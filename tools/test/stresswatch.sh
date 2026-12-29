# the browser's own memory every 10 s, and one kill when asked
k=0; for i in $(seq 1 110); do sleep 5
 if [ $k = 0 ] && grep -q KILLONE /tmp/t.log 2>/dev/null; then k=1; pkill -9 -f "user-data-dir=/tmp/shome"; echo "killed the browser"; fi
 m=$(ps -eo rss,args | grep "[u]ser-data-dir=/tmp/shome\|[t]ype=.*shome" | awk '{s+=$1;n++}END{print int(s/1024)" MB in "n" parts"}'); echo "$(date +%T) $m"; done
