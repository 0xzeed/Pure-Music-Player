"""Perbarui yt-dlp berkala (maksimal seminggu sekali) agar download tidak
kena HTTP 403 karena yt-dlp usang. Dipanggil run.bat; aman dijalankan ulang.
Pakai --force untuk memaksa sekarang."""
import subprocess, sys, time
from pathlib import Path

STAMP = Path(__file__).with_name(".ytdlp-last-update")
WEEK = 7 * 24 * 3600

def main():
    force = "--force" in sys.argv
    try:
        last = float(STAMP.read_text().strip())
    except Exception:
        last = 0
    if not force and time.time() - last < WEEK:
        return 0
    print("Memeriksa pembaruan yt-dlp (anti HTTP 403)…")
    r = subprocess.run([sys.executable, "-m", "pip", "install", "--upgrade",
                        "yt-dlp[default]>=2026.12.12"])
    if r.returncode == 0:
        try: STAMP.write_text(str(time.time()))
        except Exception: pass
    else:
        print("Peringatan: gagal memperbarui yt-dlp, aplikasi tetap dibuka.")
    return 0  # jangan pernah menghalangi aplikasi jalan

if __name__ == "__main__":
    sys.exit(main())
