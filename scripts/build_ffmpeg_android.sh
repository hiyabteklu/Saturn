#!/usr/bin/env bash
set -euo pipefail

# Build minimal LGPL audio-only FFmpeg static libraries for Android arm64-v8a.
# Output lands in app/src/main/cpp/third_party/ffmpeg/{include,lib}.
#
# Usage:
#   ANDROID_NDK_HOME=/path/to/ndk FFMPEG_VERSION=6.1.1 bash scripts/build_ffmpeg_android.sh

FFMPEG_VERSION="${FFMPEG_VERSION:-6.1.1}"
API_LEVEL="${API_LEVEL:-26}"
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "$NDK" ]]; then
  echo "Error: set ANDROID_NDK_HOME to your Android NDK directory." >&2
  exit 1
fi

HOST_TAG="linux-x86_64"
if [[ "$(uname -s)" == "Darwin" ]]; then
  HOST_TAG="darwin-x86_64"
fi
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/$HOST_TAG"
if [[ ! -d "$TOOLCHAIN" ]]; then
  echo "Error: toolchain not found at $TOOLCHAIN" >&2
  exit 1
fi

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
WORK_DIR="${WORK_DIR:-/tmp/saturn_ffmpeg_build}"
OUT_DIR="$ROOT_DIR/app/src/main/cpp/third_party/ffmpeg"

mkdir -p "$WORK_DIR" "$OUT_DIR"
cd "$WORK_DIR"

TARBALL="ffmpeg-${FFMPEG_VERSION}.tar.xz"
if [[ ! -f "$TARBALL" ]]; then
  curl -fsSL "https://ffmpeg.org/releases/${TARBALL}" -o "$TARBALL"
fi
rm -rf "ffmpeg-${FFMPEG_VERSION}"
tar -xf "$TARBALL"
cd "ffmpeg-${FFMPEG_VERSION}"

# Minimal audio-only LGPL configuration (no GPL, no video/network/encoders/muxers)
./configure \
  --prefix="$OUT_DIR" \
  --enable-cross-compile \
  --target-os=android \
  --arch=aarch64 \
  --cpu=armv8-a \
  --cc="$TOOLCHAIN/bin/aarch64-linux-android${API_LEVEL}-clang" \
  --cxx="$TOOLCHAIN/bin/aarch64-linux-android${API_LEVEL}-clang++" \
  --ar="$TOOLCHAIN/bin/llvm-ar" \
  --ranlib="$TOOLCHAIN/bin/llvm-ranlib" \
  --strip="$TOOLCHAIN/bin/llvm-strip" \
  --sysroot="$TOOLCHAIN/sysroot" \
  --enable-static \
  --disable-shared \
  --disable-programs \
  --disable-doc \
  --disable-debug \
  --disable-avdevice \
  --disable-avfilter \
  --disable-swscale \
  --disable-postproc \
  --disable-network \
  --disable-everything \
  --enable-avcodec \
  --enable-avformat \
  --enable-avutil \
  --enable-swresample \
  --enable-protocol=file,fd,pipe \
  --enable-demuxer=flac,wav,ogg,mp3,mov,ape,wv,asf,tta,dsf,dff \
  --enable-decoder=flac,pcm_s16le,pcm_s24le,pcm_s32le,pcm_f32le,mp3,aac,alac,opus,vorbis,ape,wavpack,wmav2,wmalossless,tta,dsd_lsbf,dsd_msbf \
  --enable-parser=flac,mpegaudio,aac,opus,vorbis \
  --extra-cflags="-O3 -fPIC"

make -j"$(nproc)"
make install

echo "FFmpeg arm64 static libraries installed into: $OUT_DIR"
