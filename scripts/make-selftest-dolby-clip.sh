#!/usr/bin/env bash
# Makes the clip for the Android self-test's step `tracks.dolby` (shared/selftest/resources/selftest/selftest-dolby.mkv,
# specs/self-test.md): a small picture and two silent tracks, AC-3 and E-AC-3, the only formats the app's own decoder
# (ks-utility's libffmpegJNI) is there for. Nothing is downloaded. Run it only to change the clip.
#   scripts/make-selftest-dolby-clip.sh [output.mkv]
set -euo pipefail
out="${1:-$(cd "$(dirname "$0")/.." && pwd)/shared/selftest/resources/selftest/selftest-dolby.mkv}"
ffmpeg -hide_banner -loglevel error -y \
  -f lavfi -i "color=c=gray:s=160x96:r=2:d=20,format=yuv420p" \
  -f lavfi -i "anullsrc=r=48000:cl=mono" -f lavfi -i "anullsrc=r=48000:cl=mono" \
  -map 0:v -map 1:a -map 2:a -t 20 \
  -c:v libx264 -preset veryslow -crf 30 -g 4 -pix_fmt yuv420p -profile:v baseline -level 3.0 \
  -c:a:0 ac3 -b:a:0 32k -c:a:1 eac3 -b:a:1 32k \
  -metadata:s:a:0 language=eng -metadata:s:a:0 title=AC-3 -metadata:s:a:1 language=hin -metadata:s:a:1 title=E-AC-3 \
  -map_metadata -1 -metadata title="KS self-test Dolby clip" \
  -fflags +bitexact -flags:v +bitexact -flags:a +bitexact "$out"
ls -l "$out"
