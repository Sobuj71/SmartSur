#!/bin/bash
# পরীক্ষার জন্য বানানো সুর (কোনো আসল গান নয়)
set -e
mkdir -p songs/Music songs/Download songs/Recordings
i=0
while IFS='|' read -r dir title artist album color; do
  i=$((i+1)); f=$((220+i*40))
  args=(-loglevel error -y -f lavfi -i "sine=frequency=$f:duration=$((100+i*17))")
  meta=(-metadata "title=$title")
  [ -n "$artist" ] && meta+=(-metadata "artist=$artist" -metadata "album=$album")
  if [ -n "$color" ]; then
    ffmpeg -loglevel error -y -f lavfi -i "gradients=s=500x500:c0=$color:c1=black:d=1" -frames:v 1 cover.jpg </dev/null
    ffmpeg "${args[@]}" -i cover.jpg -map 0 -map 1 -c:v mjpeg -disposition:v attached_pic "${meta[@]}" -b:a 64k "songs/$dir/t$i.mp3" </dev/null
  else
    ffmpeg "${args[@]}" "${meta[@]}" -b:a 64k "songs/$dir/t$i.mp3" </dev/null
  fi
done <<'L'
Music|Blue Morning|Test Tone|First Light|dodgerblue
Music|নদীর ধারে|পরীক্ষা শিল্পী|গ্রামের পথ|seagreen
Music|বৃষ্টির শব্দ|পরীক্ষা শিল্পী|গ্রামের পথ|
Music|Night Drive|Test Tone|First Light|purple
Download|A Very Long Song Title That Needs Two Lines To Be Shown Properly In The List|||
Download|Evening Loop|||orangered
Download|Slow River|Another Artist|Waves|teal
Download|শেষ বিকেল|Another Artist|Waves|crimson
L
ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=300:duration=40" -b:a 64k "songs/Music/+8801700000000_20260912_152008.mp3" </dev/null
# গানের কথা পড়া যাচ্ছে কি না দেখতে নিজের লেখা দুই লাইন
pip install -q mutagen --break-system-packages 2>/dev/null || pip install -q mutagen
python3 - <<'P'
from mutagen.id3 import ID3, SYLT, USLT
for f, enc, v in (("songs/Music/t1.mp3", 3, 4), ("songs/Music/t4.mp3", 1, 3)):
    t = ID3(f)
    t.add(USLT(encoding=enc, lang="ben", desc="", text="SmartSur test line one\nপরীক্ষার দ্বিতীয় লাইন"))
    t.save(f, v2_version=v)
t = ID3("songs/Download/t6.mp3")
t.add(SYLT(encoding=3, lang="eng", format=2, type=1, desc="", text=[(f"timed line {i}", 1500 + 2500 * i) for i in range(1, 40)]))
t.save("songs/Download/t6.mp3", v2_version=4)
P
