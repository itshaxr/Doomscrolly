for i in 1 2 3 4 5; do
 f=$((i*200+100)); hue=$((i*70))
 ffmpeg -y -loglevel error -f lavfi -i "testsrc2=s=540x960:r=30:d=6" -f lavfi -i "sine=f=$f:d=6:r=44100" -vf "hue=h=$hue,drawbox=y=350:h=260:color=black@0.6:t=fill,drawtext=text='VIDEO $i':fontsize=90:fontcolor=white:x=(w-tw)/2:y=430" -c:v libx264 -pix_fmt yuv420p -preset veryfast -c:a aac v$i.mp4
done
