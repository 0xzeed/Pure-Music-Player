# Panduan Port ke PC & Build .exe

Versi Android ditulis Java; versi PC ditulis ulang Python + PySide6 dengan
fitur inti yang sama (logika lirik/romaji/metadata di `pc/core.py`).

## Kenapa exe tidak dibuatkan sekalian?
PyInstaller hanya bisa membuat executable untuk sistem operasi tempat ia
dijalankan. Exe Windows harus di-build di Windows — karena itu repo ini
menyediakan `pc/build_exe.bat` yang tinggal diklik di PC Windows.

## Langkah di PC Windows
1. Install Python 3.11+ dari python.org — centang "Add python.exe to PATH".
   ffmpeg **tidak perlu install manual**.
2. Ekstrak zip repo, buka folder `pc`.
3. Klik dua kali `run.bat` untuk mencoba, atau `build_exe.bat` untuk
   membuat `dist\PureMusicPlayer.exe`. Keduanya otomatis mengunduh ffmpeg
   resmi dari gyan.dev (checksum SHA-256 diverifikasi, ±120 MB, sekali saja
   ke folder `pc\tools\`).
4. Exe hasil build **sudah membawa ffmpeg di dalamnya**, jadi download MP3
   jalan tanpa install apa-apa lagi di PC tujuan.

## Publikasi ke GitHub
1. Buka github.com → New repository → beri nama, misalnya `pure-music-player`.
2. Cara mudah: ekstrak zip, lalu di halaman repo kosong pilih
   "uploading an existing file", seret semua isi folder repo, Commit.
3. Cara git (di folder repo hasil ekstrak):
       git init
       git add .
       git commit -m "Pure Music Player Android + PC"
       git branch -M main
       git remote add origin https://github.com/USERNAME/pure-music-player.git
       git push -u origin main

## Push ke GitHub lewat VSCode (cara termudah)
1. Ekstrak zip repo ke folder, misalnya `Documents\pure-music-player`.
2. Buka VSCode → File → Open Folder → pilih folder hasil ekstrak.
3. Klik ikon Source Control di sidebar kiri (ikon cabang).
4. Klik **Publish to GitHub** (atau "Publish Branch").
5. Login akun GitHub bila diminta (browser akan terbuka untuk otorisasi).
6. Pilih **Publish to GitHub public repository** atau **private repository**,
   beri nama repo, lalu Publish. Semua file langsung ter-upload.
7. Perubahan berikutnya: Source Control → tulis pesan commit → Commit → Sync/Push.

## Build exe dari terminal VSCode
1. Terminal → New Terminal (di folder repo).
2. Jalankan aplikasi: `python -m pip install -r pc/requirements.txt` lalu `python pc/app.py`
   — atau Terminal → Run Task → "Run PC (Pure Music Player)".
3. Buat exe: Terminal → Run Task → "Build EXE (Windows)",
   atau ketik `pc\build_exe.bat`. Hasilnya `pc\dist\PureMusicPlayer.exe`.
