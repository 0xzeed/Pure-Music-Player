# Pure Music Player — Versi PC

Aplikasi musik desktop (Windows/Linux/macOS) dengan tampilan sidebar + kartu cover +
player bar bawah, pasangan versi Android-nya.

![Home](screenshot-home.png)

## Fitur

- **Home / Browse**: chip kategori, baris kartu "Made For You" dan "Terbaru Ditambahkan"
- **Search online**: cari lagu pakai yt-dlp, klik dua kali hasil untuk download MP3
  (kualitas Hemat/Standar/Tertinggi di Settings), metadata+cover resmi otomatis ditanam.
  Klik kanan lagu → **Pilih metadata…** untuk memilih kandidat iTunes/Deezer
  sendiri (cover, album, tahun, durasi), pencarian manual judul/artis,
  **Pakai thumbnail YouTube saja**, atau **Hapus metadata/cover**;
  **Lengkapi metadata** untuk otomatis. Cache lirik lama dibersihkan setelah
  metadata berubah agar lirik tidak ikut salah. Bila lagu yang diubah sedang
  diputar, lagu dijeda dan file-nya dilepas sebentar saat menulis (menghindari
  WinError 5 di Windows), lalu dilanjutkan dari posisi yang sama; penimpaan
  file juga di-retry bila terkunci antivirus/indexer.
- **Library & Local Tracks**: pindai folder musik, cari lokal, sortir nama/artis/album/durasi
- **Downloads**: progress download terlihat (persen + bar + kecepatan, bisa
  dibatalkan), folder tujuan tampil jelas (default `Music/PureMusicPlayer`),
  tombol **Buka Folder Download** dan **Ganti Folder**, hasil selesai langsung
  masuk library dan tampil beserta path-nya; ada notifikasi toast selesai/gagal
- **Favorites, Playlists, Queue** (antrian, putar berikutnya)
- Player bar di bawah **selalu tampil** di semua halaman
- **Player bar bawah selalu tampil**: cover+judul kiri, kontrol tengah
  (shuffle/prev/play/next/repeat), seekbar bisa digeser/ketuk, volume kanan
- **Keyboard**: Spasi = play/pause, ←/→ = lagu sebelum/berikutnya
- **Lyrics**: lirik sinkron LRCLIB, baris aktif di tengah layar, pilihan Asli/Romaji
  untuk lagu Jepang (kanji umum ikut diromajikan). Lirik salah? Klik
  **"Lirik salah? Pilih lirik"** (atau klik kanan lagu → "Pilih Lirik…") untuk
  memilih dari daftar kandidat LRCLIB — ada label ROMAJI, pencarian manual
  judul/artis, dan pilihan disimpan per lagu
- **Metadata**: otomatis iTunes/Deezer, atau klik kanan lagu → "Pilih Metadata…"
- **Settings**: warna aksen, tema gelap/terang, kualitas download, folder download, sleep timer
- **Equalizer** 5 band (60 Hz–14 kHz, ±12 dB) + preset Flat/Bass/Treble/Vokal/
  Rock/Pop/Jazz/Klasik di Settings. Jujur: QMediaPlayer tidak punya EQ
  langsung, jadi lagu dirender ulang sebentar memakai filter ffmpeg lalu
  diputar dari hasil render (posisi dipertahankan, hasil di-cache);
  Flat = file asli tanpa render
- **Crossfade** 0/3/6/10 detik antar lagu (Settings)
- **Kontrol media Windows**: tombol media keyboard (play/pause/next/prev/stop)
  didaftarkan global di Windows, judul lagu tampil di taskbar/thumbnail.
  Panel media Windows (SMTC) penuh belum terhubung ke pemutar Qt —
  paket `winsdk` terdeteksi bila terpasang, tapi kontrol utamanya media keys
- **Mini player melayang** always-on-top (tombol **Mini** di player bar):
  cover, judul, prev/play/next, tutup untuk kembali
- **Sinkron playlist Android–PC**: Ekspor/Impor JSON di Settings, format sama
  dengan cadangan Android v12 (`pure-music-backup.json`, gabung/ganti semua).
  Catatan: favorit/playlist berisi path/URI, lagu di perangkat lain perlu
  path yang cocok agar langsung terbaca
- **Lirik terjemahan** Indonesia/English di halaman Lyrics (MyMemory gratis
  tanpa key, hasil di-cache, tampil di bawah baris asli/romaji). Kuota
  gratis MyMemory terbatas per hari; bila habis, baris asli tetap tampil

## Cara menjalankan (tanpa exe)

1. Install **Python 3.11+** dari https://www.python.org/downloads/
   — saat install **centang "Add python.exe to PATH"**.
2. Klik dua kali **`run.bat`** — ia memasang dependensi, **otomatis mengunduh
   ffmpeg resmi** (gyan.dev essentials, checksum SHA-256 diverifikasi) ke
   folder `tools\` bila belum ada, lalu membuka aplikasi.
   Atau manual:
   ```
   pip install -r requirements.txt
   python fetch_ffmpeg.py
   python app.py
   ```
   ffmpeg tidak perlu install manual dan tidak perlu masuk PATH; aplikasi
   mencari `tools\ffmpeg.exe` lebih dulu, baru ffmpeg di PATH bila ada.

## Cara membuat PureMusicPlayer.exe

> PyInstaller tidak bisa membuat exe Windows dari Linux/Mac — build harus di PC Windows.

1. Pastikan Python terpasang (langkah di atas). ffmpeg tidak perlu.
2. Klik dua kali **`build_exe.bat`** — ia otomatis mengunduh ffmpeg resmi
   (gyan.dev, checksum diverifikasi) lalu membundel `ffmpeg.exe` +
   `ffprobe.exe` ke dalam exe.
3. Tunggu selesai, hasilnya **`dist\PureMusicPlayer.exe`** (satu file, tinggal klik).
   - Exe ini **sudah membawa ffmpeg di dalamnya**, jadi fitur download MP3
     jalan di PC mana pun tanpa install apa-apa lagi. Ukuran exe lebih besar
     (ffmpeg essentials ±110 MB per binary sebelum kompresi PyInstaller).
   - Windows SmartScreen mungkin memperingatkan karena exe tidak ditandatangani:
     klik "More info" → "Run anyway".

## Troubleshooting

- `python tidak ditemukan` → install ulang Python, centang "Add to PATH", restart terminal.
- Download gagal / "ffmpeg not found" → jalankan `python fetch_ffmpeg.py`
  di folder `pc` (butuh internet sekali, ±120 MB), atau build ulang dengan
  `build_exe.bat` agar ffmpeg terbundel di exe.
- Lagu tidak bersuara → cek volume di player bar kanan bawah dan output audio Windows.
- yt-dlp error 403 → aplikasi otomatis mencoba client YouTube lain
  (default → mweb,web → android_vr,ios,web_safari,web).
  yt-dlp **tidak** diperbarui otomatis; update hanya lewat tombol manual
  **Update yt-dlp** di Settings (versi saat ini ditampilkan di sana).
  Bila tetap 403: pilih versi/upload lain lagu yang sama, atau ganti jaringan.
  Untuk exe: build ulang agar yt-dlp terbundel ikut terbaru.
- Data aplikasi (favorit, playlist, pengaturan) tersimpan di `%USERPROFILE%\.pure-music-player\`.
  Hasil download masuk ke `Music\PureMusicPlayer`.

## Struktur kode

- `app.py` — UI PySide6 (sidebar, halaman, player bar)
- `core.py` — logika murni: lirik sinkron, romaji, metadata iTunes/Deezer, LRCLIB
- `fetch_ffmpeg.py` — unduh ffmpeg Windows resmi (gyan.dev) + verifikasi
  checksum SHA-256 ke `tools/`; dipakai otomatis oleh `run.bat`/`build_exe.bat`
- `PureMusicPlayer.spec` — resep PyInstaller (onefile, windowed, ikon,
  membundel `tools/ffmpeg.exe` + `tools/ffprobe.exe` ke dalam exe)
