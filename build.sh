#!/usr/bin/env bash
# 构建「学一学」APK
# 复用技能脚本 phone-android-build/scripts/build-apk.sh（支持 assets）
set -euo pipefail

APP=/root/workspace/study-app
# 优先用仓库自带的构建脚本，没有就用本机技能脚本
HERE="$(cd "$(dirname "$0")" && pwd)"
if [ -x "$HERE/build-apk.sh" ]; then
  SKILL="$HERE/build-apk.sh"
else
  SKILL=/root/.dsh/skills/phone-android-build/scripts/build-apk.sh
fi
NAME=study

bash "$SKILL" "$APP" "$NAME"

OUT=$APP/out/$NAME.apk
DEST="/sdcard/Download/DSH-Go/学一学.apk"
mkdir -p /sdcard/Download/DSH-Go
cp "$OUT" "$DEST"
rm -f "/sdcard/Download/DSH-Go/英语学习.apk"
ls -lh "$OUT" "$DEST"
echo "==> 完成"
