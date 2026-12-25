# Pure Music Player — Android

Java murni tanpa AndroidX, min Android 8.0 (API 26), target API 34, arm64-v8a.
Package `com.puremusic.player`, versi terakhir 14 (14.0-kanji-romaji).

## Fitur
Download MP3 yt-dlp asli (Python+ffmpeg terbundel), lirik sinkron + romaji/kanji,
metadata+cover iTunes/Deezer + pilih manual, playlist/favorit/antrian, notifikasi
media, widget, sleep timer, crossfade/gapless, equalizer, normalisasi volume,
cadangan playlist JSON, swipe ganti lagu, seek bisa digeser.

## Build
Butuh: JDK 17, Android SDK (platform 34 + build-tools 34.0.0), dan library
**youtubedl-android 0.18.1** dari Maven Central
(`io.github.junkfood02.youtubedl-android:library/ffmpeg/common:0.18.1`)
yang diekstrak ke folder `libs-v2/` (tidak disertakan di repo karena besar;
struktur yang diharapkan script: `libs-v2/x/{library,ffmpeg,common}/...`
plus jar kotlin-stdlib, jackson, commons-io, commons-compress).

Sesuaikan path toolchain di `build-v14.sh` (`TC=...`), siapkan `debug.keystore`
sendiri (`keytool -genkeypair -keystore debug.keystore -alias androiddebugkey
-storepass android -keypass android -dname "CN=Android Debug"`), lalu:

    ./build-v14.sh

Hasil: `PureMusicPlayer-YtDlp-v14.apk` (±53 MB).
