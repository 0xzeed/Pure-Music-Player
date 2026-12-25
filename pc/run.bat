@echo off
cd /d %~dp0
python --version || (echo Python tidak ditemukan. Install Python 3.11+ dari python.org, centang "Add python.exe to PATH". & pause & exit /b 1)
python -m pip install -r requirements.txt || (echo Gagal install dependensi. & pause & exit /b 1)
python fetch_ffmpeg.py
if errorlevel 1 echo Peringatan: ffmpeg gagal diunduh, fitur download MP3 mungkin tidak jalan.
python app.py
pause
