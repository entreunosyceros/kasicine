#!/usr/bin/env bash
# Synthetic color bars and a 440 Hz test signal; no third-party media.
set -euo pipefail
out="$(dirname "$0")/assets/matrix"
mkdir -p "$out"
fixture() {
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=size=160x96:rate=15' -f lavfi -i 'sine=frequency=440:sample_rate=48000' -t 2 -threads 1 "$@"
}
fixture -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac "$out/h264-aac.mp4"
fixture -c:v libx264 -preset ultrafast -pix_fmt yuv420p10le -profile:v high10 -c:a aac "$out/h264-high10.mkv"
fixture -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a libmp3lame -tag:v h264 "$out/h264-mp3-lowercase.avi"
fixture -c:v libx265 -preset ultrafast -x265-params 'pools=1:frame-threads=1:log-level=error' -pix_fmt yuv420p -c:a aac "$out/hevc-aac.mp4"
fixture -c:v libx265 -preset ultrafast -x265-params 'pools=1:frame-threads=1:log-level=error' -pix_fmt yuv420p -c:a ac3 "$out/hevc-ac3.mkv"
fixture -c:v libx265 -preset ultrafast -x265-params 'pools=1:frame-threads=1:log-level=error' -pix_fmt yuv420p10le -c:a eac3 "$out/hevc-main10-eac3.mkv"
fixture -c:v libaom-av1 -cpu-used 8 -pix_fmt yuv420p -c:a libopus "$out/av1-opus.webm"
fixture -c:v libvpx-vp9 -deadline realtime -cpu-used 8 -pix_fmt yuv420p -c:a libopus "$out/vp9-opus.webm"
fixture -c:v mpeg4 -tag:v FMP4 -c:a libmp3lame "$out/mpeg4-mp3.avi"
fixture -c:v libxvid -tag:v XVID -c:a libmp3lame "$out/xvid-mp3.avi"
fixture -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -f mpegts "$out/h264-aac.ts"
fixture -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a dca -strict -2 "$out/h264-dts.mkv"
fixture -c:v libx265 -preset ultrafast -x265-params 'pools=1:frame-threads=1:log-level=error' -pix_fmt yuv420p10le -c:a aac "$out/hevc-main10-aac.mkv"
fixture -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a eac3 "$out/h264-eac3.mkv"
fixture -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a libmp3lame -tag:v H264 "$out/h264-mp3-uppercase.avi"
