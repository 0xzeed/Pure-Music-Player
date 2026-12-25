# PyInstaller spec — build di Windows: python -m PyInstaller --noconfirm PureMusicPlayer.spec
# ffmpeg.exe + ffprobe.exe dari tools/ (diunduh fetch_ffmpeg.py) dibundel ke
# dalam exe onefile di folder tools/, dicari aplikasi lewat sys._MEIPASS.
import os

_binaries = []
for _name in ("ffmpeg.exe", "ffprobe.exe"):
    _p = os.path.join("tools", _name)
    if os.path.exists(_p):
        _binaries.append((_p, "tools"))
    else:
        print(f"PERINGATAN: {_p} tidak ada — exe tidak akan membawa ffmpeg. "
              "Jalankan dulu: python fetch_ffmpeg.py")

a = Analysis(['app.py'], pathex=[], binaries=_binaries, datas=[('icon.ico','.'),('icon.png','.')],
             hiddenimports=['yt_dlp', 'mutagen'], hookspath=[], runtime_hooks=[],
             excludes=[], noarchive=False)
pyz = PYZ(a.pure)
exe = EXE(pyz, a.scripts, a.binaries, a.datas, [], name='PureMusicPlayer',
          debug=False, strip=False, upx=True, console=False, icon='icon.ico')
