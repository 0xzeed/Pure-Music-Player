# Pure Music Player

Pemutar musik dengan pencarian & download MP3 via **yt-dlp asli**, lirik sinkron,
metadata + cover otomatis, playlist, dan favorit — tersedia untuk **Android** dan **PC**.

![Pure Music Player PC](pc/screenshot-home.png)

## Fitur

- Cari & download lagu sebagai MP3 lewat yt-dlp (kualitas bisa dipilih)
- Metadata + cover album otomatis (iTunes/Deezer), bisa dipilih manual kalau salah
- Lirik sinkron (LRCLIB) auto-scroll, baris aktif di tengah; lagu Jepang bisa
<<<<<<< HEAD
  ditampilkan **romaji** termasuk kanji umum; lirik salah bisa **dipilih manual**
  dari kandidat LRCLIB (Android & PC)
=======
  ditampilkan **romaji** termasuk kanji umum
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
- Playlist, favorit, antrian lagu, sleep timer
- Tema gelap/terang + warna aksen
- Android: notifikasi media, widget, crossfade/gapless, equalizer, swipe ganti lagu
- PC: sidebar + kartu cover + player bar bawah, shortcut keyboard

## Struktur repo

```
android/   Aplikasi Android (Java, tanpa AndroidX) — lihat android/README.md
pc/        Aplikasi PC (Python + PySide6) — lihat pc/README.md
docs/      Panduan port & build
```

## Build cepat

**PC (Windows)** — cukup install Python 3.11+ (centang *Add to PATH*).
ffmpeg **tidak perlu install manual**: `run.bat`/`build_exe.bat` otomatis
mengunduh ffmpeg resmi (gyan.dev, checksum SHA-256 diverifikasi) dan
build exe membundelnya ke dalam `PureMusicPlayer.exe`. Lalu:

```
cd pc
run.bat            :: menjalankan aplikasi
build_exe.bat      :: membuat dist\PureMusicPlayer.exe
```

**Android** — butuh JDK 17 + Android SDK build-tools 34 + library
youtubedl-android 0.18.1 (lihat `android/README.md`), lalu `./build-v14.sh`.

## Lisensi

MIT — lihat [LICENSE](LICENSE).
