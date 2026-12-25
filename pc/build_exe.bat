@echo off
cd /d %~dp0
echo === Pure Music Player: build .exe ===
python --version || (echo Python tidak ditemukan. Install Python 3.11+ dari python.org, centang "Add python.exe to PATH". & pause & exit /b 1)
python -m pip install --upgrade pip
python -m pip install -r requirements.txt pyinstaller || (echo Gagal install dependensi. & pause & exit /b 1)
echo.
echo === Mengunduh ffmpeg resmi (gyan.dev) untuk dibundel ke exe ===
python fetch_ffmpeg.py || (echo Gagal mengunduh ffmpeg. Periksa koneksi internet lalu coba lagi. & pause & exit /b 1)
echo.
echo === Membangun PureMusicPlayer.exe (ffmpeg sudah di dalamnya) ===
python -m PyInstaller --noconfirm PureMusicPlayer.spec || (echo Build gagal. & pause & exit /b 1)
echo.
echo Selesai! File exe ada di folder dist\PureMusicPlayer.exe
echo Exe ini sudah membawa ffmpeg, tidak perlu install ffmpeg manual.
pause
