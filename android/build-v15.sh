# Build v15 swipe + 8 fitur (sleep timer, crossfade/gapless, antrian, lirik offline, widget, normalisasi, kualitas download, cadangan JSON) + romaji v11: yt-dlp asli, arm64-v8a saja.
# Build v15 perbaikan seek + metadata v9 + notif v8: yt-dlp asli, arm64-v8a saja.
set -e
TC=$HOME/workspace/android-toolchain
export JAVA_HOME=$TC/jdk17 PATH=$TC/jdk17/bin:$PATH
BT=$TC/sdk/build-tools/34.0.0
AJ=$TC/sdk/platforms/android-34/android.jar
cd "$(dirname "$0")"
LIBS=libs-v2
JARS="$LIBS/x/library/classes.jar:$LIBS/x/ffmpeg/classes.jar:$LIBS/x/common/classes.jar:$LIBS/kotlin-stdlib-1.7.22.jar:$LIBS/jackson-core-2.11.1.jar:$LIBS/jackson-databind-2.11.1.jar:$LIBS/jackson-annotations-2.11.1.jar:$LIBS/commons-io-2.5.jar:$LIBS/commons-compress-1.12.jar"
rm -rf build-v15 && mkdir -p build-v15/gen build-v15/classes build-v15/dex build-v15/apk/lib/arm64-v8a
# resources: app-v15 (termasuk res/raw/ytdlp) ; R untuk package library agar R.raw.ytdlp cocok
$BT/aapt2 compile --dir app-v15/src/main/res -o build-v15/res.zip
$BT/aapt2 link -o build-v15/app-unsigned.apk -I $AJ \
  --manifest app-v15/src/main/AndroidManifest.xml --java build-v15/gen \
  --extra-packages com.yausername.youtubedl_android \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 15 --version-name 15.0-terjemahan-romaji \
  build-v15/res.zip
find app-v15/src/main/java build-v15/gen -name "*.java" > build-v15/sources.txt
javac -encoding UTF-8 --release 11 -cp "$AJ:$JARS" -d build-v15/classes @build-v15/sources.txt
# dex: kelas app + semua jar dependensi
$BT/d8 --lib $AJ --min-api 26 --output build-v15/dex \
  $(find build-v15/classes -name "*.class") \
  $LIBS/x/library/classes.jar $LIBS/x/ffmpeg/classes.jar $LIBS/x/common/classes.jar \
  $LIBS/kotlin-stdlib-1.7.22.jar $LIBS/jackson-core-2.11.1.jar \
  $LIBS/jackson-databind-2.11.1.jar $LIBS/jackson-annotations-2.11.1.jar \
  $LIBS/commons-io-2.5.jar $LIBS/commons-compress-1.12.jar
# native libs arm64-v8a saja (python, qjs, ffmpeg, ffprobe)
cp $LIBS/x/library/jni/arm64-v8a/*.so build-v15/apk/lib/arm64-v8a/
cp $LIBS/x/ffmpeg/jni/arm64-v8a/*.so build-v15/apk/lib/arm64-v8a/
cd build-v15/apk && zip -q ../app-unsigned.apk -j ../dex/classes*.dex && zip -q -r ../app-unsigned.apk lib && cd ../..
$BT/zipalign -f 4 build-v15/app-unsigned.apk build-v15/app-aligned.apk
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out PureMusicPlayer-YtDlp-v15.apk build-v15/app-aligned.apk
$BT/apksigner verify --verbose PureMusicPlayer-YtDlp-v15.apk
$BT/aapt2 dump badging PureMusicPlayer-YtDlp-v15.apk | head -8
ls -lh PureMusicPlayer-YtDlp-v15.apk
unzip -l PureMusicPlayer-YtDlp-v15.apk | grep -E "lib/|raw|dex"
