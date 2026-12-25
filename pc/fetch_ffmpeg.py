#!/usr/bin/env python3
"""Unduh ffmpeg Windows resmi (gyan.dev essentials) ke folder tools/.

Dipakai otomatis oleh build_exe.bat dan run.bat, jadi pengguna tidak perlu
install ffmpeg manual. Aman dijalankan berulang: bila tools/ffmpeg.exe dan
tools/ffprobe.exe sudah ada, unduhan dilewati.

    python fetch_ffmpeg.py            # ke ./tools
    python fetch_ffmpeg.py --force    # unduh ulang
    python fetch_ffmpeg.py --dir X    # folder tujuan lain

Checksum SHA-256 dari gyan.dev diverifikasi sebelum ekstrak; bila checksum
tidak cocok, file dibuang dan script berhenti dengan error.
Hanya ffmpeg.exe + ffprobe.exe yang diambil dari zip (bukan ffplay).
"""
import argparse
import hashlib
import shutil
import sys
import urllib.request
import zipfile
from pathlib import Path

ZIP_URL = "https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip"
SHA_URL = ZIP_URL + ".sha256"
WANTED = ("ffmpeg.exe", "ffprobe.exe")
UA = {"User-Agent": "PureMusicPlayer-PC/1.0 (fetch_ffmpeg)"}


def _get(url, timeout=120):
    req = urllib.request.Request(url, headers=UA)
    return urllib.request.urlopen(req, timeout=timeout)


def download(url, dest):
    print(f"Mengunduh {url} ...")
    with _get(url) as r, open(dest, "wb") as f:
        total = int(r.headers.get("Content-Length") or 0)
        done = 0
        while True:
            chunk = r.read(1 << 20)
            if not chunk:
                break
            f.write(chunk)
            done += len(chunk)
            if total:
                print(f"\r  {done/1e6:.1f} / {total/1e6:.1f} MB ({done*100//total}%)",
                      end="", flush=True)
    print()
    return dest


def verify_sha256(path):
    """True bila cocok; berhenti (SystemExit) bila checksum resmi tidak cocok."""
    try:
        with _get(SHA_URL, timeout=30) as r:
            expected = r.read().decode("utf-8", "replace").split()[0].strip().lower()
    except Exception as e:
        print(f"Peringatan: checksum resmi tidak bisa diambil ({e}); lanjut tanpa verifikasi.")
        return False
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    actual = h.hexdigest().lower()
    if actual != expected:
        path.unlink(missing_ok=True)
        raise SystemExit(
            "ERROR: checksum ffmpeg tidak cocok, file dibuang.\n"
            f"  diharapkan: {expected}\n  didapat   : {actual}\n"
            "Coba lagi; bila tetap gagal, periksa koneksi/antivirus.")
    print(f"Checksum SHA-256 cocok: {actual[:16]}...")
    return True


def extract_tools(zip_path, tools_dir):
    tools_dir.mkdir(parents=True, exist_ok=True)
    found = {}
    with zipfile.ZipFile(zip_path) as z:
        for name in z.namelist():
            base = Path(name).name.lower()
            if base in WANTED and "/bin/" in name.replace("\\", "/"):
                found[base] = name
        missing = [w for w in WANTED if w not in found]
        if missing:
            raise SystemExit(f"ERROR: {missing} tidak ada di dalam zip ffmpeg.")
        for base, name in found.items():
            dest = tools_dir / base
            with z.open(name) as src, open(dest, "wb") as out:
                shutil.copyfileobj(src, out)
            print(f"  {dest} ({dest.stat().st_size/1e6:.1f} MB)")
    return [tools_dir / w for w in WANTED]


def fetch(tools_dir, force=False):
    tools_dir = Path(tools_dir)
    if not force and all((tools_dir / w).exists() and (tools_dir / w).stat().st_size > 0
                         for w in WANTED):
        print(f"ffmpeg sudah ada di {tools_dir}, unduhan dilewati.")
        return [tools_dir / w for w in WANTED]
    tools_dir.mkdir(parents=True, exist_ok=True)
    zip_path = tools_dir / "ffmpeg-release-essentials.zip"
    download(ZIP_URL, zip_path)
    try:
        verify_sha256(zip_path)
        return extract_tools(zip_path, tools_dir)
    finally:
        zip_path.unlink(missing_ok=True)


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--dir", default=str(Path(__file__).resolve().parent / "tools"),
                    help="folder tujuan (default: tools/ di samping script ini)")
    ap.add_argument("--force", action="store_true", help="unduh ulang walau sudah ada")
    args = ap.parse_args()
    try:
        fetch(args.dir, force=args.force)
    except SystemExit:
        raise
    except Exception as e:
        raise SystemExit(f"ERROR mengunduh ffmpeg: {e}\n"
                         "Periksa koneksi internet lalu jalankan lagi.")
    print("ffmpeg siap.")
