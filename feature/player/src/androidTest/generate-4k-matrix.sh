#!/usr/bin/env bash
# Solid color and 440 Hz tone synthesized locally for capability testing.
set -euo pipefail
out="$(dirname "$0")/assets/matrix-4k"
mkdir -p "$out"
fixture() {
  local size="$1"; shift
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i "testsrc2=size=$size:rate=10" -f lavfi -i 'sine=frequency=440:sample_rate=48000' -t 1.5 -threads 2 "$@"
}
fixture 1280x720 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac "$out/720p-avc.mp4"
fixture 1920x1080 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac "$out/1080p-avc.mp4"
fixture 1920x1080 -c:v libx265 -preset ultrafast -x265-params 'pools=2:frame-threads=1:log-level=error' -pix_fmt yuv420p -c:a aac "$out/1080p-hevc.mkv"
fixture 1920x1080 -c:v libx265 -preset ultrafast -x265-params 'pools=2:frame-threads=1:log-level=error' -pix_fmt yuv420p10le -c:a aac "$out/1080p-hevc-main10.mkv"
fixture 3840x2160 -c:v libx265 -preset ultrafast -x265-params 'pools=2:frame-threads=1:log-level=error' -pix_fmt yuv420p -c:a aac "$out/2160p-hevc.mkv"
fixture 3840x2160 -c:v libx265 -preset ultrafast -x265-params 'pools=2:frame-threads=1:log-level=error' -pix_fmt yuv420p10le -c:a aac "$out/2160p-hevc-main10.mkv"
fixture 3840x2160 -c:v libx265 -preset ultrafast -x265-params 'pools=2:frame-threads=1:log-level=error:hdr10=1:colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc:master-display=G(13250,34500)B(7500,3000)R(34000,16000)WP(15635,16450)L(10000000,1):max-cll=1000,400' -pix_fmt yuv420p10le -c:a aac "$out/2160p-hdr10.mkv"
ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'color=c=blue:s=3840x2160:r=10' -f lavfi -i 'sine=frequency=440:sample_rate=48000' -t 1.5 -threads 2 -c:v libaom-av1 -cpu-used 8 -pix_fmt yuv420p -c:a libopus "$out/2160p-av1.webm"
