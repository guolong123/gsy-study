#!/usr/bin/env bash
# 在 arm64 手机上把一个 Android 应用源码目录编译成已签名的 APK
#
# 用法:  build-apk.sh <app目录> [输出名]
#
# app 目录约定:
#   AndroidManifest.xml      必需
#   res/                     资源（图标、字符串、颜色）
#   java/                    Java 源码，目录结构对应包名
#   assets/                  可选，随包打进去（aapt2 link -A）
#
# 产物: <app目录>/out/<输出名>.apk
# 依赖: 见 ../SKILL.md 的「本机工具链」一节（已预装在本机上）
set -euo pipefail

APP=${1:?用法: build-apk.sh <app目录> [输出名]}
NAME=${2:-$(basename "$APP")}

SDK=${ANDROID_SDK_ROOT:-/opt/android-sdk}
BT_VERSION=${BT_VERSION:-36.0.0}          # 必须 >= 35：build-tools 34 的 d8 有 bug
PLATFORM_SDK=${PLATFORM_SDK:-android-34}
BT=$SDK/build-tools/$BT_VERSION
PLATFORM=$SDK/platforms/$PLATFORM_SDK/android.jar
OUT=$APP/out

[ -f "$APP/AndroidManifest.xml" ] || { echo "找不到 $APP/AndroidManifest.xml"; exit 1; }
[ -f "$PLATFORM" ] || { echo "缺少 $PLATFORM"; exit 1; }
[ -x "$BT/d8" ] || { echo "缺少 $BT/d8"; exit 1; }

# build-tools 里的 aapt2 / zipalign 是 x86-64 二进制，arm64 机器上要借 qemu 跑
if [ "$(uname -m)" = "x86_64" ]; then
  x86() { "$@"; }
else
  x86() { qemu-x86_64-static "$@"; }
fi

export JAVA_HOME=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/keystore"

echo "==> 1/6 aapt2 compile（编译资源）"
x86 "$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"

echo "==> 2/6 aapt2 link（生成 resources.arsc + R.java）"
LINK_ARGS=(
  -o "$OUT/base.apk"
  -I "$PLATFORM"
  --manifest "$APP/AndroidManifest.xml"
  --java "$OUT/gen"
  --min-sdk-version "${MIN_SDK:-26}"
  --target-sdk-version "${TARGET_SDK:-34}"
  --version-code "${VERSION_CODE:-1}"
  --version-name "${VERSION_NAME:-1.0}"
)
# assets 目录会被原样打进 APK（运行时用 AssetManager 读）
[ -d "$APP/assets" ] && LINK_ARGS+=(-A "$APP/assets")
x86 "$BT/aapt2" link "${LINK_ARGS[@]}" "$OUT/res.zip"

echo "==> 3/6 javac（编译 Java 源码）"
SRC=("$APP/java")
[ -d "$APP/src" ] && SRC+=("$APP/src")
find "${SRC[@]}" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
# 用 --release 8（而不是 -source 8 -target 8 -bootclasspath android.jar）：
# android.jar 里的 java.lang.invoke.LambdaMetafactory 是残缺桩，缺 metafactory 方法，
# 那样写不了 lambda。--release 8 让 javac 用 JDK 自带的 ct.sym，
# 编译出的 invokedynamic 由 d8 脱糖成普通类（dex 里不会残留 LambdaMetafactory 引用）。
javac -encoding UTF-8 --release 8 \
  -classpath "$PLATFORM" \
  -nowarn \
  -d "$OUT/classes" \
  @"$OUT/sources.txt"

echo "==> 4/6 d8（转 dex）"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --release --min-api "${MIN_SDK:-26}" --lib "$PLATFORM" \
  --output "$OUT/dex" \
  @"$OUT/classes.txt"

echo "==> 5/6 打包 + zipalign"
cp "$OUT/dex/classes.dex" "$OUT/classes.dex"
# classes.dex 必须不压缩存储（targetSdk 30+ 的要求）
( cd "$OUT" && zip -q -0 base.apk classes.dex )
x86 "$BT/zipalign" -f -p 4 "$OUT/base.apk" "$OUT/aligned.apk"

echo "==> 6/6 签名"
KS=${KEYSTORE:-$APP/keystore/debug.keystore}   # 固定位置：换密钥会导致无法覆盖安装
mkdir -p "$(dirname "$KS")"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -v \
    -keystore "$KS" \
    -storepass android -keypass android \
    -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
"$BT/apksigner" sign \
  --ks "$KS" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --ks-key-alias androiddebugkey \
  --out "$OUT/$NAME.apk" \
  "$OUT/aligned.apk"

"$BT/apksigner" verify --print-certs "$OUT/$NAME.apk" | head -2
ls -lh "$OUT/$NAME.apk"
echo "==> 完成: $OUT/$NAME.apk"
