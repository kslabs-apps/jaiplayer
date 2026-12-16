#!/usr/bin/env bash
# Makes the clip the built-in self-test plays (shared/selftest/resources/selftest/selftest-clip.mkv, specs/self-test.md).
# Nothing is downloaded: ffmpeg draws a grey picture with a moving bar, and the audio is silence. The clip holds what the
# test needs on every platform: H.264 video, two silent AAC audio tracks (English, Hindi), an embedded SubRip track, and a
# length of 200 seconds, so it is long enough for a saved resume position (ResumePositions needs 3 minutes).
# The committed file is the result; run this only to change the clip, and update specs/self-test.md with it.
#   scripts/make-selftest-clip.sh [output.mkv]
set -euo pipefail
out="${1:-$(cd "$(dirname "$0")/.." && pwd)/shared/selftest/resources/selftest/selftest-clip.mkv}"
work="$(mktemp -d)"
trap 'rm -rf -- "${work:?}"' EXIT
printf '1\n00:00:01,000 --> 00:00:09,000\nKS self-test subtitle one\n\n2\n00:00:10,000 --> 00:00:19,000\nKS self-test subtitle two\n' > "$work/sub.srt"
ffmpeg -hide_banner -loglevel error -y \
  -f lavfi -i "color=c=gray:s=160x96:r=2:d=200,format=yuv420p,geq=lum='if(lt(mod(X+N*8,160),8),235,48)':cb=128:cr=128" \
  -f lavfi -i "anullsrc=r=8000:cl=mono" -f lavfi -i "anullsrc=r=8000:cl=mono" -i "$work/sub.srt" \
  -map 0:v -map 1:a -map 2:a -map 3:s -t 200 \
  -c:v libx264 -preset veryslow -crf 30 -g 4 -pix_fmt yuv420p -profile:v baseline -level 3.0 \
  -c:a aac -b:a 8k -c:s srt \
  -metadata:s:a:0 language=eng -metadata:s:a:0 title=English -metadata:s:a:1 language=hin -metadata:s:a:1 title=Hindi \
  -metadata:s:s:0 language=eng -metadata:s:s:0 title=English \
  -map_metadata -1 -metadata title="KS self-test clip" \
  -fflags +bitexact -flags:v +bitexact -flags:a +bitexact "$out"
ls -l "$out"
