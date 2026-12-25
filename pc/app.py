#!/usr/bin/env python3
"""Pure Music Player — versi PC (Windows/Linux/macOS), PySide6.
UI: sidebar kiri, browse kartu cover, player bar bawah (gaya aplikasi musik desktop).
Jalankan: python app.py   |   Build exe: lihat README.md / build_exe.bat
"""
import os, sys, json, random, shutil, threading, time, hashlib, subprocess, time
from pathlib import Path

from PySide6.QtCore import Qt, QUrl, QTimer, QSize, Signal, QObject
from PySide6.QtGui import (QPixmap, QImage, QShortcut, QKeySequence, QAction,
    QDesktopServices, QIcon, QPainter, QPen, QBrush, QColor, QPolygonF)
from PySide6.QtCore import QPointF, QRectF
from PySide6.QtMultimedia import QMediaPlayer, QAudioOutput
from PySide6.QtWidgets import (QApplication, QMainWindow, QWidget, QVBoxLayout, QHBoxLayout,
    QListWidget, QListWidgetItem, QLabel, QPushButton, QLineEdit, QSlider, QStackedWidget,
    QScrollArea, QFrame, QMenu, QMessageBox, QFileDialog, QInputDialog, QComboBox,
    QDialog, QCheckBox, QGridLayout, QProgressBar, QSizePolicy, QSystemTrayIcon)

import core

def make_icon(name, color="#ffffff", size=48):
    """Ikon vektor digambar QPainter — tidak bergantung font emoji Windows."""
    pm = QPixmap(size, size); pm.fill(Qt.transparent)
    pt = QPainter(pm); pt.setRenderHint(QPainter.Antialiasing)
    c = QColor(color); pt.setPen(QPen(c, size*0.09, Qt.SolidLine, Qt.RoundCap, Qt.RoundJoin))
    pt.setBrush(QBrush(c)); u = size/48.0
    def poly(pts): pt.drawPolygon(QPolygonF([QPointF(x*u, y*u) for x, y in pts]))
    def line(x1,y1,x2,y2): pt.drawLine(QPointF(x1*u,y1*u), QPointF(x2*u,y2*u))
    def rect(x,y,w,h): pt.drawRect(QRectF(x*u,y*u,w*u,h*u))
    if name == "play": poly([(16,10),(16,38),(38,24)])
    elif name == "pause": rect(14,11,7,26); rect(27,11,7,26)
    elif name == "prev": rect(10,11,5,26); poly([(38,11),(38,37),(19,24)])
    elif name == "next": rect(33,11,5,26); poly([(10,11),(10,37),(29,24)])
    elif name == "shuffle":
        pt.setBrush(Qt.NoBrush)
        for a,b in [(12,36),(36,12)]: pass
        line(8,14,20,14); line(20,14,32,34); line(32,34,40,34)
        line(8,34,20,34); line(20,34,32,14); line(32,14,40,14)
        poly([(34,8),(42,14),(34,20)]); poly([(34,28),(42,34),(34,40)])
    elif name == "repeat":
        pt.setBrush(Qt.NoBrush); pt.drawArc(QRectF(10*u,12*u,28*u,24*u), 30*16, 300*16)
        poly([(34,6),(42,14),(31,16)])
    elif name in ("heart", "heart_fill"):
        pt.setBrush(QBrush(c) if name=="heart_fill" else Qt.NoBrush)
        path_pts=[(24,40),(10,27),(8,17),(14,10),(21,12),(24,17),(27,12),(34,10),(40,17),(38,27)]
        poly(path_pts)
    elif name == "volume":
        poly([(8,19),(16,19),(27,10),(27,38),(16,29),(8,29)])
        pt.setBrush(Qt.NoBrush); pt.drawArc(QRectF(28*u,15*u,14*u,18*u), -60*16, 120*16)
    elif name == "lyrics":
        pt.setBrush(Qt.NoBrush)
        for y,w in [(13,26),(22,32),(31,20)]: line(9,y,9+w,y)
        pt.setBrush(QBrush(c)); pt.drawEllipse(QPointF(35*u,34*u),5*u,4*u); line(40,34,40,20)
    elif name == "home":
        pt.setBrush(Qt.NoBrush); poly([(8,24),(24,9),(40,24)]); line(13,21,13,39); line(35,21,35,39); line(13,39,35,39)
    elif name == "search":
        pt.setBrush(Qt.NoBrush); pt.drawEllipse(QPointF(21*u,21*u),11*u,11*u); line(29,29,40,40)
    elif name == "library":
        pt.setBrush(Qt.NoBrush); rect(10,10,7,28); rect(21,10,7,28); line(33,12,40,36)
    elif name == "playlist":
        pt.setBrush(Qt.NoBrush)
        for y in (13,22,31): line(8,y,28,y)
        pt.setBrush(QBrush(c)); pt.drawEllipse(QPointF(33*u,35*u),5*u,4*u); line(38,35,38,22); poly([(38,22),(44,25),(38,28)])
    elif name == "download":
        pt.setBrush(Qt.NoBrush); line(24,8,24,30); poly([(15,22),(24,32),(33,22)]); line(10,40,38,40)
    elif name == "queue":
        pt.setBrush(Qt.NoBrush)
        for y in (13,24,35): line(14,y,40,y); pt.drawEllipse(QPointF(8*u,y*u),2*u,2*u)
    elif name == "settings":
        pt.setBrush(Qt.NoBrush); pt.drawEllipse(QPointF(24*u,24*u),7*u,7*u)
        import math
        for a in range(0,360,45):
            r=math.radians(a); line(24+11*math.cos(r),24+11*math.sin(r),24+16*math.cos(r),24+16*math.sin(r))
    elif name == "folder":
        pt.setBrush(Qt.NoBrush); poly([(7,14),(20,14),(25,20),(41,20),(41,38),(7,38)])
    elif name == "check":
        pt.setBrush(Qt.NoBrush); line(10,25,20,36); line(20,36,39,13)
    elif name == "x":
        pt.setBrush(Qt.NoBrush); line(13,13,35,35); line(35,13,13,35)
    elif name == "chevron_down":
        pt.setBrush(Qt.NoBrush); line(13,18,24,30); line(24,30,35,18)
    elif name == "note":
        pt.drawEllipse(QPointF(17*u,35*u),6*u,5*u); line(23,35,23,12); poly([(23,12),(37,16),(37,24),(23,20)])
    pt.end(); return QIcon(pm)

def app_icon():
    """Cari icon.ico/png: terbundel exe, samping exe, samping app.py (run.bat)."""
    bases = [getattr(sys, "_MEIPASS", ""), os.path.dirname(os.path.abspath(sys.executable)),
             os.path.dirname(os.path.abspath(__file__)), os.getcwd(),
             os.path.join(os.getcwd(), "pc")]
    for base in bases:
        if not base: continue
        for name in ("icon.ico", "icon.png"):
            path = os.path.join(base, name)
            if os.path.exists(path):
                icon = QIcon(path)
                if not icon.isNull(): return icon
    return QIcon()


APP_DIR = Path.home() / ".pure-music-player"
APP_DIR.mkdir(exist_ok=True)
STATE_FILE = APP_DIR / "state.json"
DOWNLOAD_DIR = Path.home() / "Music" / "PureMusicPlayer"
AUDIO_EXT = {".mp3", ".m4a", ".flac", ".ogg", ".wav", ".opus", ".aac"}
ACCENTS = {"Hijau": "#1db954", "Biru": "#2e77d0", "Ungu": "#8b5cf6", "Merah": "#e13300",
           "Oranye": "#f59e0b", "Pink": "#ec4899", "Teal": "#14b8a6"}

def find_ffmpeg_dir():
    """Folder berisi ffmpeg(.exe): terbundel dulu, baru PATH sistem.

    Urutan: 1) di dalam exe PyInstaller (sys._MEIPASS/tools),
    2) tools/ di samping exe/script (hasil fetch_ffmpeg.py),
    3) ffmpeg di PATH. None bila tidak ketemu di mana pun.
    """
    exe = "ffmpeg.exe" if sys.platform.startswith("win") else "ffmpeg"
    candidates = []
    meipass = getattr(sys, "_MEIPASS", None)
    if meipass:
        candidates += [Path(meipass) / "tools", Path(meipass)]
    here = Path(sys.executable).resolve().parent if getattr(sys, "frozen", False) \
        else Path(__file__).resolve().parent
    candidates += [here / "tools", here]
    for d in candidates:
        if (d / exe).exists():
            return str(d)
    found = shutil.which("ffmpeg")
    return str(Path(found).parent) if found else None

def load_state():
    try: return json.loads(STATE_FILE.read_text(encoding="utf-8"))
    except Exception: return {}
def save_state(s):
    try: STATE_FILE.write_text(json.dumps(s, ensure_ascii=False, indent=1), encoding="utf-8")
    except Exception: pass

def read_tags(path):
    """Judul/artis/album/durasi/cover dari file audio (mutagen bila ada)."""
    info = {"path": str(path), "title": core.clean_title(Path(path).stem),
            "artist": "", "album": "", "duration": 0, "cover": None}
    a, t = core.split_artist_title(info["title"])
    if a: info["artist"], info["title"] = a, t
    try:
        from mutagen import File as MutagenFile
        f = MutagenFile(str(path))
        if f is not None:
            if getattr(f, "info", None) and getattr(f.info, "length", None):
                info["duration"] = int(f.info.length)
            tags = f.tags or {}
            def get(*keys):
                for k in keys:
                    v = tags.get(k)
                    if v: return str(v[0]) if isinstance(v, list) else str(v)
                return ""
            info["title"] = get("TIT2", "title", "\xa9nam") or info["title"]
            info["artist"] = get("TPE1", "artist", "\xa9ART") or info["artist"]
            info["album"] = get("TALB", "album", "\xa9alb")
            for k in list(tags.keys()):
                if k.startswith("APIC"):
                    info["cover"] = tags[k].data; break
            if info["cover"] is None and hasattr(f, "pictures") and f.pictures:
                info["cover"] = f.pictures[0].data
    except Exception:
        pass
    return info

def _is_locked_error(e):
    """WinError 5 (Access denied) / 32 (sharing violation) di Windows,
    atau EACCES/EPERM/EBUSY: file sedang dipegang proses lain
    (player, antivirus, indexer)."""
    if getattr(e, "winerror", None) in (5, 32):
        return True
    import errno
    return getattr(e, "errno", None) in (errno.EACCES, errno.EPERM, errno.EBUSY)

def _replace_with_retry(tmp, path, attempts=10):
    """os.replace dengan retry: di Windows file yang baru dilepas player
    atau sedang dipindai antivirus/indexer bisa terkunci sesaat
    (WinError 5/32). Tunggu makin lama antar percobaan (~7 detik total)."""
    delays = [0.15, 0.3, 0.5, 0.8, 1.0, 1.2, 1.5, 1.5, 2.0]
    last = None
    for i in range(attempts):
        try:
            os.replace(tmp, path)
            return
        except OSError as e:
            last = e
            if not _is_locked_error(e) or i == attempts - 1:
                break
            time.sleep(delays[min(i, len(delays) - 1)])
    if last is not None and _is_locked_error(last):
        raise Exception(
            "File lagu masih terkunci proses lain (Windows menolak "
            "menimpa file yang sedang dipakai). Metadata belum berubah "
            "dan file asli utuh. Tutup aplikasi lain yang membuka lagu "
            "ini, tunggu sebentar, lalu coba lagi.") from last
    raise last

def _write_tags_safely(path, mutate):
    """Tulis tag via file sementara + validasi; file asli utuh bila gagal.
    Penimpaan file asli di-retry bila terkunci sesaat (antivirus/indexer)."""
    import shutil, tempfile
    from mutagen.mp3 import MP3
    path = Path(path)
    if path.suffix.lower() != ".mp3":
        raise Exception("Hanya MP3 yang didukung untuk menulis metadata.")
    fd, tmp = tempfile.mkstemp(suffix=".mp3", dir=str(path.parent))
    os.close(fd)
    try:
        shutil.copyfile(path, tmp)
        audio = MP3(tmp)
        if audio.tags is None: audio.add_tags()
        mutate(audio.tags)
        audio.save(tmp)
        check = MP3(tmp)  # validasi: terbaca & durasi masuk akal
        if not check.info or not check.info.length:
            raise Exception("File hasil tulis tidak valid.")
        _replace_with_retry(tmp, path)
    except Exception:
        try: os.unlink(tmp)
        except Exception: pass
        raise

def embed_metadata(path, cand):
    """Tanam metadata+cover ke MP3 (aman: file sementara + validasi)."""
    import urllib.request
    from mutagen.id3 import TIT2, TPE1, TALB, TDRC, TCON, TRCK, APIC
    cover_data = cand.get("cover_bytes")
    if not cover_data and cand.get("cover"):
        try:
            req = urllib.request.Request(cand["cover"], headers={"User-Agent": "PureMusicPlayer-PC/1.0"})
            cover_data = urllib.request.urlopen(req, timeout=20).read()
        except Exception:
            cover_data = None
    def mutate(tags):
        if cand.get("title"): tags.setall("TIT2", [TIT2(encoding=3, text=cand["title"])])
        if cand.get("artist"): tags.setall("TPE1", [TPE1(encoding=3, text=cand["artist"])])
        if cand.get("album"): tags.setall("TALB", [TALB(encoding=3, text=cand["album"])])
        if cand.get("year"): tags.setall("TDRC", [TDRC(encoding=3, text=str(cand["year"]))])
        if cand.get("genre"): tags.setall("TCON", [TCON(encoding=3, text=cand["genre"])])
        if cand.get("track"): tags.setall("TRCK", [TRCK(encoding=3, text=str(cand["track"]))])
        for frame in cand.get("clear_fields") or []:
            tags.delall(frame)
        if cover_data:
            mime = "image/png" if cover_data[:8] == b"\x89PNG\r\n\x1a\n" else "image/jpeg"
            tags.setall("APIC", [APIC(encoding=3, mime=mime, type=3, desc="Cover", data=cover_data)])
    _write_tags_safely(path, mutate)

def clear_metadata(path):
    """Hapus semua tag ID3 + cover (aman: file sementara + validasi)."""
    _write_tags_safely(path, lambda tags: tags.clear())

class Signals(QObject):
    search_done = Signal(list)
    download_done = Signal(object)     # {key, path, msg, ok}
    download_progress = Signal(object) # {key, title, percent, status, speed, eta}
    lyrics_done = Signal(object)
    lyrics_candidates_done = Signal(object)  # {path, candidates}
    eq_done = Signal(object)        # {path, rendered, pos}
    translation_done = Signal(object)  # {path, target, lines}
    metadata_candidates_done = Signal(object)  # {token, cands, error}
    metadata_cover_done = Signal(object)       # {token, index, url, data}
    metadata_apply_done = Signal(object)       # {ok, msg, song, restore}
    metadata_write_ready = Signal(object)      # {song, kind, cand, ok_msg}
    ytdlp_update_done = Signal(object)         # {ok, msg}
    status = Signal(str)

class SongCard(QFrame):
    def __init__(self, song, accent, on_click, on_menu):
        super().__init__()
        self.song = song
        self.setFixedSize(170, 228); self.setCursor(Qt.PointingHandCursor)
        self.setStyleSheet("QFrame{background:#181818;border-radius:10px;} QFrame:hover{background:#282828;}")
        lay = QVBoxLayout(self); lay.setContentsMargins(12, 12, 12, 12)
        cover = QLabel(); cover.setFixedSize(146, 146); cover.setAlignment(Qt.AlignCenter)
        cover.setStyleSheet(f"background:{accent};border-radius:8px;color:white;font-size:44px;font-weight:bold;")
        pm = pixmap_from_bytes(song.get("cover"), 146)
        if pm: cover.setPixmap(pm)
        else: cover.setText((song["title"][:1] or "♪").upper())
        title = QLabel(song["title"]); title.setWordWrap(True)
        title.setStyleSheet("color:white;font-weight:bold;font-size:14px;background:transparent;")
        artist = QLabel(song["artist"] or "Artis tidak diketahui")
        artist.setStyleSheet("color:#b3b3b3;font-size:12px;background:transparent;")
        lay.addWidget(cover); lay.addWidget(title); lay.addWidget(artist)
        self._click, self._menu = on_click, on_menu
    def mousePressEvent(self, e):
        if e.button() == Qt.LeftButton: self._click(self.song)
        elif e.button() == Qt.RightButton: self._menu(self.song, e.globalPosition().toPoint())

def pixmap_from_bytes(data, size):
    if not data: return None
    img = QImage.fromData(data)
    if img.isNull(): return None
    return QPixmap.fromImage(img).scaled(size, size, Qt.KeepAspectRatioByExpanding, Qt.SmoothTransformation)

class MainWindow(QMainWindow):
    def __init__(self):
        super().__init__()
        self.setWindowTitle("Pure Music Player")
        self.resize(1280, 800)
        self.state = load_state()
        self.accent = self.state.get("accent", "#1db954")
        self.dark = self.state.get("dark", True)
        self.songs = []            # semua lagu lokal
        self.queue = []            # antrean putar (list song)
        self.qindex = -1
        self.current = None
        self.favorites = set(self.state.get("favorites", []))
        self.playlists = self.state.get("playlists", {})
        self.folders = self.state.get("folders", [str(Path.home() / "Music")])
        self.shuffle = False; self.repeat = 0  # 0 off 1 all 2 one
        self.lyrics = None; self.lyric_mode = self.state.get("lyric_mode", "asli")
        # Pilihan lirik manual per path lagu: tidak ditimpa pencarian otomatis.
        self.lyric_choices = self.state.get("lyric_choices", {})
        self._lyric_dialog = None
        self.download_dir = Path(self.state.get("download_dir") or DOWNLOAD_DIR)
        self.downloads = {}        # key -> {title,status,percent,path,error,cancel}
        self.eq_gains = self.state.get("eq_gains", [0, 0, 0, 0, 0])
        self.eq_preset = self.state.get("eq_preset", "Flat")
        self.crossfade_sec = int(self.state.get("crossfade_sec", 0) or 0)
        self.lyric_translation = self.state.get("lyric_translation", "off")  # off|id-santai|id|en
        self.translation_cache = self.state.get("translation_cache", {})
        self.tray_enabled = bool(self.state.get("tray_enabled", True))
        self._quitting = False
        self._tray_notified = False
        self.tray = None
        self.translated_lines = None
        self._eq_rendering = set()
        self._fading = False
        self._mini = None
        self.current_page = "home"
        self._showing_page = False
        self._toast = None
        self.sleep_timer = QTimer(self); self.sleep_timer.setSingleShot(True)
        self.sleep_timer.timeout.connect(lambda: (self.player.pause(), self.set_status("Sleep timer: musik berhenti.")))
        self.sig = Signals()
        self.sig.search_done.connect(self.show_search_results)
        self.sig.download_done.connect(self.on_download_done)
        self.sig.download_progress.connect(self.on_download_progress)
        self.sig.lyrics_done.connect(self.on_lyrics)
        self.sig.lyrics_candidates_done.connect(self.on_lyric_candidates)
        self.sig.status.connect(self.set_status)
        self.sig.eq_done.connect(self.on_eq_done)
        self.sig.translation_done.connect(self.on_translation)
        self._metadata_state = None
        self._metadata_writing = False  # player dilepas saat menulis metadata
        self._pending_restore_seek = None  # {pos, was_playing} menunggu media termuat
        self._lyric_autoscroll_pause_until = 0.0  # scroll manual: auto-scroll berhenti sebentar
        self._pending_lyric_seek = None
        self.sig.metadata_candidates_done.connect(self.on_metadata_candidates)
        self.sig.metadata_write_ready.connect(self.on_metadata_write_ready)
        self.sig.metadata_cover_done.connect(self.on_metadata_cover)
        self.sig.metadata_apply_done.connect(self.on_metadata_apply)
        self.sig.ytdlp_update_done.connect(self.on_ytdlp_update_done)

        self.player = QMediaPlayer(self)
        self.audio = QAudioOutput(self); self.audio.setVolume(0.8)
        self.player.setAudioOutput(self.audio)
        self.player.positionChanged.connect(self.on_position)
        self.player.durationChanged.connect(self.on_duration)
        self.player.mediaStatusChanged.connect(self.on_media_status)
        self.player.playbackStateChanged.connect(self.on_play_state)
        self.player2 = QMediaPlayer(self)
        self.audio2 = QAudioOutput(self); self.audio2.setVolume(0)
        self.player2.setAudioOutput(self.audio2)
        self._fade_timer = QTimer(self); self._fade_timer.setInterval(100)
        self._fade_timer.timeout.connect(self._fade_tick)

        self.build_ui()
        self.setup_tray()
        _ic = app_icon()
        if not _ic.isNull(): self.setWindowIcon(_ic)
        self.apply_theme()
        self.scan_library()
        self.show_page("home")

    # ---------------- UI ----------------
    def build_ui(self):
        root = QWidget(); self.setCentralWidget(root)
        outer = QVBoxLayout(root); outer.setContentsMargins(0, 0, 0, 0); outer.setSpacing(0)
        body = QHBoxLayout(); body.setSpacing(0)

        # Sidebar
        side = QWidget(); side.setFixedWidth(230); self.sidebar = side; side.setObjectName("sidebar")
        sl = QVBoxLayout(side); sl.setContentsMargins(16, 18, 16, 18)
        logo_row = QHBoxLayout(); logo_row.setSpacing(8)
        self.logo_icon = QLabel(""); self.logo_icon.setFixedSize(24, 24)
        logo = QLabel("Pure Music Player"); logo.setObjectName("logo")
        logo_row.addWidget(self.logo_icon); logo_row.addWidget(logo); logo_row.addStretch(1)
        sl.addLayout(logo_row)
        sl.addSpacing(14)
        self.nav = QListWidget(); self.nav.setObjectName("nav")
        self.nav_items = [("Home", "home", "home"), ("Search", "search", "search"),
                          ("Library", "library", "library"), ("Playlists", "playlists", "playlist"),
                          ("Favorites", "favorites", "heart"), ("Local Tracks", "local", "note"),
                          ("Downloads", "downloads", "download"), ("Queue", "queue", "queue"),
                          ("Lyrics", "lyrics", "lyrics"), ("Settings", "settings", "settings")]
        self.nav.setIconSize(QSize(20, 20)); self.nav.setFocusPolicy(Qt.NoFocus)
        self.nav.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        self.nav.setVerticalScrollBarPolicy(Qt.ScrollBarAsNeeded)
        self.nav.setVerticalScrollMode(QListWidget.ScrollPerPixel)
        self.nav.setUniformItemSizes(True)
        for label, _, _icon in self.nav_items:
            item = QListWidgetItem(label); self.nav.addItem(item)
        self.nav.currentRowChanged.connect(lambda r: (self.show_page(self.nav_items[r][1]), self._refresh_icons()) if r >= 0 else None)
        sl.addWidget(self.nav, 1)
        self.status_label = QLabel(""); self.status_label.setWordWrap(True)
        self.status_label.setStyleSheet("color:#b3b3b3;font-size:11px;")
        sl.addWidget(self.status_label)
        body.addWidget(side)

        # Area kanan: halaman bertumpuk. Ukuran vertikal diabaikan agar
        # konten halaman yang tinggi tidak mendorong player bar keluar layar.
        self.pages = QStackedWidget()
        self.pages.setSizePolicy(QSizePolicy.Expanding, QSizePolicy.Ignored)
        self.pages.setMinimumHeight(0)
        self.page_widgets = {}
        for name in ("home", "search", "library", "playlists", "favorites", "local",
                     "downloads", "queue", "lyrics", "settings"):
            w = QWidget(); w.setLayout(QVBoxLayout()); w.layout().setContentsMargins(28, 22, 28, 22)
            w.setSizePolicy(QSizePolicy.Expanding, QSizePolicy.Ignored)
            w.setMinimumHeight(0)
            self.page_widgets[name] = w; self.pages.addWidget(w)
        body.addWidget(self.pages, 1)
        outer.addLayout(body, 1)
        self.player_bar = self.build_player_bar()
        outer.addWidget(self.player_bar, 0)  # selalu tampil di semua halaman

        # Shortcut keyboard: spasi play/pause, panah kiri/kanan prev/next (saat tidak mengetik)
        QShortcut(QKeySequence("Space"), self, activated=self.toggle_play)
        QShortcut(QKeySequence("Right"), self, activated=lambda: self.step(1))
        QShortcut(QKeySequence("Left"), self, activated=lambda: self.step(-1))
        # Tombol media keyboard (bekerja saat aplikasi fokus; di Windows
        # juga didaftarkan global lewat RegisterHotKey di main()).
        for seq, fn in (("Media Play", self.toggle_play), ("Media Next", lambda: self.step(1)),
                        ("Media Previous", lambda: self.step(-1)),
                        ("Media Stop", lambda: self.player.pause())):
            try: QShortcut(QKeySequence(seq), self, activated=fn)
            except Exception: pass

    def build_player_bar(self):
        bar = QWidget(); bar.setFixedHeight(92); bar.setObjectName("playerbar")
        lay = QHBoxLayout(bar); lay.setContentsMargins(16, 8, 16, 8)
        self.bar_cover = QLabel("♪"); self.bar_cover.setFixedSize(56, 56)
        self.bar_cover.setAlignment(Qt.AlignCenter)
        self.bar_cover.setStyleSheet(f"background:{self.accent};border-radius:6px;color:white;font-size:24px;")
        info = QVBoxLayout()
        self.bar_title = QLabel("Belum ada lagu"); self.bar_title.setObjectName("bartitle")
        self.bar_title.setMinimumWidth(0); self.bar_title.setSizePolicy(QSizePolicy.Ignored, QSizePolicy.Preferred)
        self.bar_artist = QLabel(""); self.bar_artist.setObjectName("barartist")
        self.bar_artist.setMinimumWidth(0); self.bar_artist.setSizePolicy(QSizePolicy.Ignored, QSizePolicy.Preferred)
        info.addWidget(self.bar_title); info.addWidget(self.bar_artist)
        self.btn_fav = QPushButton(""); self.btn_fav.setFixedSize(36, 36)
        self.btn_fav.clicked.connect(self.toggle_favorite_current)
        lay.addWidget(self.bar_cover); lay.addLayout(info, 1); lay.addWidget(self.btn_fav)

        center = QVBoxLayout()
        controls = QHBoxLayout(); controls.setAlignment(Qt.AlignCenter)
        self.btn_shuffle = QPushButton(""); self.btn_prev = QPushButton("")
        self.btn_play = QPushButton(""); self.btn_next = QPushButton(""); self.btn_repeat = QPushButton("")
        for b in (self.btn_shuffle, self.btn_prev, self.btn_next, self.btn_repeat):
            b.setFixedSize(40, 40); b.setObjectName("ctrl")
        self.btn_play.setFixedSize(48, 48); self.btn_play.setObjectName("playbtn")
        self.btn_shuffle.clicked.connect(self.toggle_shuffle)
        self.btn_repeat.clicked.connect(self.cycle_repeat)
        self.btn_prev.clicked.connect(lambda: self.step(-1))
        self.btn_next.clicked.connect(lambda: self.step(1))
        self.btn_play.clicked.connect(self.toggle_play)
        for b in (self.btn_shuffle, self.btn_prev, self.btn_play, self.btn_next, self.btn_repeat):
            controls.addWidget(b)
        seek_row = QHBoxLayout()
        self.time_now = QLabel("0:00"); self.time_total = QLabel("0:00")
        for t in (self.time_now, self.time_total): t.setObjectName("bartime")
        self.seek = QSlider(Qt.Horizontal); self.seek.setRange(0, 0)
        self.seek.sliderMoved.connect(lambda v: self.time_now.setText(core.fmt_ms(v)))
        self.seek.sliderReleased.connect(lambda: self.player.setPosition(self.seek.value()))
        seek_row.addWidget(self.time_now); seek_row.addWidget(self.seek, 1); seek_row.addWidget(self.time_total)
        center.addLayout(controls); center.addLayout(seek_row)
        lay.addLayout(center, 2)

        self.btn_lyrics = QPushButton(""); self.btn_lyrics.setFixedSize(36, 36); self.btn_lyrics.setObjectName("ctrl")
        self.btn_lyrics.clicked.connect(lambda: self.show_page("lyrics"))
        self.volume = QSlider(Qt.Horizontal); self.volume.setRange(0, 100); self.volume.setValue(80)
        self.volume.setMinimumWidth(60); self.volume.setMaximumWidth(110)
        self.volume.valueChanged.connect(lambda v: self.audio.setVolume(v / 100.0))
        self.btn_mini = QPushButton("Mini"); self.btn_mini.setFixedHeight(36)
        self.btn_mini.clicked.connect(self.show_mini_player)
        lay.addWidget(self.btn_mini)
        self.vol_icon = QLabel(""); self.vol_icon.setFixedSize(22,22); self.vol_icon.setScaledContents(True)
        lay.addWidget(self.btn_lyrics); lay.addWidget(self.vol_icon); lay.addWidget(self.volume)
        return bar

    def resizeEvent(self, event):
        super().resizeEvent(event)
        w = self.width()
        if hasattr(self, "sidebar"):
            self.sidebar.setFixedWidth(230 if w >= 1000 else 185 if w >= 760 else 150)
        if hasattr(self, "volume"):
            self.volume.setVisible(w >= 900); self.vol_icon.setVisible(w >= 900)
            self.btn_mini.setVisible(w >= 760)
            self.btn_shuffle.setVisible(w >= 640); self.btn_repeat.setVisible(w >= 640)
            self.btn_fav.setVisible(w >= 560); self.bar_cover.setVisible(w >= 480)

    def _scrollbar_css(self):
        """Scrollbar gaya Spotify: hanya garis tipis membulat, track
        transparan, thumb abu halus; saat hover/ditekan garis membesar
        dan berwarna aksen. Tanpa panah."""
        thumb = "rgba(255,255,255,90)" if self.dark else "rgba(0,0,0,70)"
        return f"""
            QScrollBar:vertical {{ background:transparent; width:10px; margin:4px 0; border:none; }}
            QScrollBar::handle:vertical {{ background:{thumb}; min-height:48px; border-radius:2px; margin:0 3px; }}
            QScrollBar::handle:vertical:hover {{ background:{self.accent}; border-radius:4px; margin:0 1px; }}
            QScrollBar::handle:vertical:pressed {{ background:{self.accent}; border-radius:4px; margin:0 1px; }}
            QScrollBar:horizontal {{ background:transparent; height:10px; margin:0 4px; border:none; }}
            QScrollBar::handle:horizontal {{ background:{thumb}; min-width:48px; border-radius:2px; margin:3px 0; }}
            QScrollBar::handle:horizontal:hover {{ background:{self.accent}; border-radius:4px; margin:1px 0; }}
            QScrollBar::handle:horizontal:pressed {{ background:{self.accent}; border-radius:4px; margin:1px 0; }}
            QScrollBar::add-line, QScrollBar::sub-line {{ width:0; height:0; border:none; background:none; }}
            QScrollBar::add-page, QScrollBar::sub-page {{ background:transparent; border:none; }}
            QScrollBar::up-arrow, QScrollBar::down-arrow,
            QScrollBar::left-arrow, QScrollBar::right-arrow {{ image:none; width:0; height:0; border:none; background:none; }}
        """

    def _chevron_path(self):
        """PNG chevron kecil untuk panah QComboBox (stylesheet butuh file)."""
        col = "#b3b3b3" if self.dark else "#444444"
        path = APP_DIR / ("chevron-%s.png" % ("dark" if self.dark else "light"))
        try:
            make_icon("chevron_down", col, 48).pixmap(48, 48).save(str(path))
            return path.as_posix()
        except Exception:
            return ""

    def apply_theme(self):
        if self.dark:
            bg, side, text, muted = "#121212", "#000000", "#ffffff", "#b3b3b3"
            card, btn, btn_hover, field, border = "#1a1a1a", "#282828", "#3a3a3a", "#242424", "#333333"
            sel, hover, bar, groove = "#2a2a2a", "#1f1f1f", "#181818", "#4d4d4d"
        else:
            bg, side, text, muted = "#ffffff", "#f0f0f0", "#111111", "#333333"
            card, btn, btn_hover, field, border = "#f7f7f7", "#e8e8e8", "#dcdcdc", "#ffffff", "#cccccc"
            sel, hover, bar, groove = "#e6f4ec", "#eeeeee", "#f5f5f5", "#c9c9c9"
        self.setStyleSheet(f"""
            QMainWindow, QWidget {{ background:{bg}; color:{text}; font-family:'Segoe UI',sans-serif; }}
            #sidebar {{ background:{side}; border-right:1px solid {border}; }}
            #logo {{ color:{text}; font-size:17px; font-weight:bold; background:transparent; }}
            #nav {{ background:transparent; border:none; font-size:14px; outline:none; }}
            QListWidget, QPushButton, QComboBox, QSlider, QCheckBox {{ outline:none; }}
            QListWidget:focus, QPushButton:focus, QComboBox:focus {{ outline:none; border:none; }}
            #nav::item {{ padding:7px 10px; border-radius:6px; color:{muted}; }}
            #nav::item:hover {{ color:{text}; background:{hover}; }}
            #nav::item:selected {{ background:{self.accent}; color:white; font-weight:bold; }}
            #nav::item:selected:hover {{ background:{self.accent}; color:white; font-weight:bold; }}
            #playerbar {{ background:{bar}; border-top:1px solid {border}; }}
            #playerbar QWidget, #playerbar QLabel {{ background:transparent; }}
            #bartitle {{ color:{text}; font-weight:bold; font-size:14px; }}
            #barartist {{ color:{muted}; font-size:12px; }}
            #bartime {{ color:{muted}; font-size:11px; }}
            #ctrl {{ background:transparent; border:none; color:{muted}; font-size:17px; }}
            #ctrl:hover {{ color:{text}; }}
            #playerbar #playbtn, #playbtn {{ background:{self.accent}; color:white; border:none; border-radius:24px; font-size:19px; }}
            QPushButton {{ outline:none; background:{btn}; color:{text}; border:1px solid {border}; border-radius:18px; padding:8px 16px; min-height:20px; }}
            QPushButton:hover {{ background:{btn_hover}; }}
            QLineEdit {{ background:{field}; color:{text}; border:1px solid {border}; border-radius:20px; padding:10px 16px; font-size:14px; }}
            QListWidget {{ background:transparent; border:none; font-size:14px; color:{text}; }}
            QListWidget::item {{ padding:8px 10px; border-radius:6px; color:{text}; }}
            QListWidget::item:selected {{ background:{sel}; color:{text}; }}
            QListWidget::item:hover {{ background:{hover}; }}
            QSlider {{ background:transparent; }}
            QSlider::groove:horizontal {{ height:4px; background:{groove}; border-radius:2px; }}
            QSlider::sub-page:horizontal {{ background:{self.accent}; border-radius:2px; }}
            QSlider::handle:horizontal {{ width:14px; height:14px; margin:-5px 0; background:{text}; border-radius:7px; }}
            QScrollArea {{ border:none; background:transparent; }}
            QScrollArea > QWidget > QWidget {{ background:transparent; }}
            QComboBox {{ background:{field}; color:{text}; border:1px solid {border}; border-radius:20px; padding:8px 38px 8px 16px; min-height:24px; font-size:13px; }}
            QComboBox:hover {{ border-color:{self.accent}; }}
            QComboBox:focus, QComboBox:on {{ border:1px solid {self.accent}; }}
            QComboBox::drop-down {{ subcontrol-origin:padding; subcontrol-position:center right; width:34px; border:none; background:transparent; }}
            QComboBox::down-arrow {{ image:url({self._chevron_path()}); width:15px; height:15px; }}
            QComboBox QAbstractItemView {{ background:{card}; color:{text}; border:1px solid {border}; border-radius:12px; padding:6px; outline:none; selection-background-color:{self.accent}; selection-color:white; }}
            QComboBox QAbstractItemView::item {{ padding:9px 12px; border-radius:8px; min-height:22px; color:{text}; }}
            QComboBox QAbstractItemView::item:hover {{ background:{hover}; color:{text}; }}
            QComboBox QAbstractItemView::item:selected {{ background:{self.accent}; color:white; }}
            QComboBox QAbstractItemView::item:focus {{ background:{self.accent}; color:white; border:none; outline:none; }}
            QCheckBox {{ color:{text}; spacing:8px; }}
            #settingsCard {{ background:{card}; border:1px solid {border}; border-radius:14px; }}
            #settingsCard QWidget {{ background:transparent; }}
            #settingsCard QPushButton {{ background:{btn}; }}
            QCheckBox::indicator {{ width:18px; height:18px; border:2px solid {muted}; border-radius:4px; background:{field}; }}
            QCheckBox::indicator:checked {{ background:{self.accent}; border-color:{self.accent}; }}
            #cardTitle {{ font-size:16px; font-weight:bold; color:{text}; }}
            #muted {{ color:{muted}; font-size:12px; }}
        """ + self._scrollbar_css())
        if hasattr(self, "status_label"):
            self.status_label.setStyleSheet(f"color:{muted};font-size:11px;background:transparent;")
        if hasattr(self, "bar_cover"):
            self.bar_cover.setStyleSheet(f"background:{self.accent};border-radius:6px;color:white;font-size:24px;")
        self._refresh_icons()

    def _refresh_icons(self):
        text = "#ffffff" if self.dark else "#222222"
        muted = "#b3b3b3" if self.dark else "#444444"
        playing = self.player.playbackState() == QMediaPlayer.PlayingState
        fav = bool(self.current and self.current["path"] in self.favorites)
        pairs = [(getattr(self,"btn_prev",None),"prev",text),(getattr(self,"btn_next",None),"next",text),
                 (getattr(self,"btn_play",None),"pause" if playing else "play","#ffffff"),
                 (getattr(self,"btn_shuffle",None),"shuffle",self.accent if getattr(self,"shuffle",False) else muted),
                 (getattr(self,"btn_repeat",None),"repeat",self.accent if getattr(self,"repeat",0) else muted),
                 (getattr(self,"btn_fav",None),"heart_fill" if fav else "heart",self.accent if fav else muted),
                 (getattr(self,"btn_lyrics",None),"lyrics",muted),
                 (getattr(self,"mini_prev",None),"prev",text),(getattr(self,"mini_next",None),"next",text),
                 (getattr(self,"mini_play",None),"pause" if playing else "play",text),
                 (getattr(self,"mini_close",None),"x",muted)]
        for btn, name, col in pairs:
            if btn is not None:
                btn.setIcon(make_icon(name, col)); btn.setIconSize(QSize(22, 22))
        if hasattr(self, "vol_icon"):
            self.vol_icon.setPixmap(make_icon("volume", muted).pixmap(22, 22))
        if hasattr(self, "nav"):
            for i, (_label, _page, icon_name) in enumerate(self.nav_items):
                col = "#ffffff" if i == self.nav.currentRow() else muted
                self.nav.item(i).setIcon(make_icon(icon_name, col))
        if hasattr(self, "logo_icon"):
            self.logo_icon.setPixmap(make_icon("note", self.accent).pixmap(24, 24))

    def set_status(self, msg): self.status_label.setText(msg)

    def show_toast(self, msg):
        """Notifikasi kecil melayang di kanan bawah, hilang sendiri."""
        if self._toast is None:
            self._toast = QLabel(self.centralWidget())
            self._toast.setWordWrap(True); self._toast.setMaximumWidth(420)
            self._toast.setStyleSheet(
                "background:#282828;color:white;border:1px solid #3a3a3a;"
                "border-radius:10px;padding:12px 16px;font-size:13px;")
            self._toast_timer = QTimer(self); self._toast_timer.setSingleShot(True)
            self._toast_timer.timeout.connect(self._toast.hide)
        self._toast.setText(msg); self._toast.adjustSize()
        cw = self.centralWidget()
        self._toast.move(max(8, cw.width() - self._toast.width() - 20),
                         max(8, cw.height() - self._toast.height() - 112))
        self._toast.show(); self._toast.raise_()
        self._toast_timer.start(5000)

    # ---------------- halaman ----------------
    def clear_page(self, name):
        lay = self.page_widgets[name].layout()
        def wipe(layout):
            while layout.count():
                item = layout.takeAt(0)
                if item.widget():
                    w=item.widget(); w.setParent(None); w.deleteLater()
                elif item.layout():
                    wipe(item.layout())
        wipe(lay)
        return lay

    def heading(self, lay, text, sub=""):
        h = QLabel(text); h.setStyleSheet("font-size:28px;font-weight:bold;")
        lay.addWidget(h)
        if sub:
            s = QLabel(sub); s.setObjectName("muted"); s.setWordWrap(True); lay.addWidget(s)
        lay.addSpacing(10)

    def song_list_widget(self, songs, show_path=False):
        lst = QListWidget()
        for s in songs:
            fav = "♥ " if s["path"] in self.favorites else ""
            dur = core.fmt_ms(s["duration"] * 1000) if s.get("duration") else ""
            text = f"{fav}{s['title']}   —   {s['artist'] or 'Tidak diketahui'}    {dur}"
            if show_path: text += f"\nFolder: {s['path']}"
            item = QListWidgetItem(text)
            item.setToolTip(s["path"])
            item.setData(Qt.UserRole, s); lst.addItem(item)
        lst.itemDoubleClicked.connect(lambda it: self.play_from(songs, songs.index(it.data(Qt.UserRole))))
        lst.setContextMenuPolicy(Qt.CustomContextMenu)
        lst.customContextMenuRequested.connect(
            lambda pos: self.song_menu(lst.itemAt(pos).data(Qt.UserRole), lst.mapToGlobal(pos)) if lst.itemAt(pos) else None)
        return lst

    def card_row(self, lay, title, songs):
        if not songs: return
        h = QLabel(title); h.setStyleSheet("font-size:20px;font-weight:bold;"); lay.addWidget(h)
        scroll = QScrollArea(); scroll.setWidgetResizable(True); scroll.setFixedHeight(252)
        scroll.setHorizontalScrollBarPolicy(Qt.ScrollBarAsNeeded)
        scroll.setVerticalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        inner = QWidget(); row = QHBoxLayout(inner); row.setSpacing(14)
        for s in songs[:20]:
            row.addWidget(SongCard(s, self.accent,
                lambda song: self.play_from(songs, songs.index(song)),
                lambda song, pos: self.song_menu(song, pos)))
        row.addStretch(1); scroll.setWidget(inner); lay.addWidget(scroll)

    def show_page(self, name):
        if self._showing_page: return
        self._showing_page = True
        try:
            self.current_page = name
            for i, (_l, key, _i) in enumerate(self.nav_items):
                if key == name:
                    self.nav.blockSignals(True); self.nav.setCurrentRow(i)
                    self.nav.blockSignals(False)
            self.pages.setCurrentWidget(self.page_widgets[name])
            getattr(self, "page_" + name)()
            self.player_bar.show()  # jaga-jaga: bar tidak pernah disembunyikan
            self._refresh_icons()
        finally:
            self._showing_page = False

    def page_home(self):
        outer = self.clear_page("home")
        scroll = QScrollArea(); scroll.setWidgetResizable(True)
        scroll.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        inner = QWidget(); lay = QVBoxLayout(inner)
        scroll.setWidget(inner); outer.addWidget(scroll, 1)
        self.heading(lay, "Browse", "Selamat datang di Pure Music Player")
        chips = QHBoxLayout()
        for label, page in [("Semua", "local"), ("Favorit", "favorites"), ("Playlist", "playlists"),
                            ("Download", "downloads"), ("Cari Online", "search")]:
            b = QPushButton(label); b.clicked.connect(lambda _, p=page: self.show_page(p)); chips.addWidget(b)
        chips.addStretch(1); lay.addLayout(chips); lay.addSpacing(8)
        if not self.songs:
            lay.addWidget(QLabel("Belum ada lagu lokal. Tambahkan folder di Settings, "
                                 "atau cari & download lagu di Search."))
        favs = [s for s in self.songs if s["path"] in self.favorites]
        self.card_row(lay, "Made For You", favs or self.songs)
        recent = sorted(self.songs, key=lambda s: os.path.getmtime(s["path"]) if os.path.exists(s["path"]) else 0,
                        reverse=True)
        self.card_row(lay, "Terbaru Ditambahkan", recent)
        lay.addStretch(1)

    def page_search(self):
        lay = self.clear_page("search")
        self.heading(lay, "Search", "Cari lagu online (yt-dlp) lalu download sebagai MP3")
        row = QHBoxLayout()
        self.search_input = QLineEdit(); self.search_input.setPlaceholderText("Ketik judul / artis…")
        self.search_input.returnPressed.connect(self.do_search)
        btn = QPushButton("Cari"); btn.clicked.connect(self.do_search)
        row.addWidget(self.search_input, 1); row.addWidget(btn); lay.addLayout(row)
        self.search_results = QListWidget(); lay.addWidget(self.search_results, 1)
        hint = QLabel(f"Klik dua kali hasil untuk download ke {self.download_dir}. "
                      "Progress-nya terlihat di halaman Downloads.")
        hint.setStyleSheet("color:#b3b3b3;font-size:12px;"); lay.addWidget(hint)

    def page_library(self):
        lay = self.clear_page("library")
        self.heading(lay, "Library", f"{len(self.songs)} lagu")
        row = QHBoxLayout()
        self.lib_filter = QLineEdit(); self.lib_filter.setPlaceholderText("Cari di library… judul, artis, album")
        self.lib_filter.textChanged.connect(lambda _: self.refresh_library())
        self.lib_sort = QComboBox(); self.lib_sort.addItems(
            ["Nama A–Z", "Nama Z–A", "Artis A–Z", "Album A–Z", "Terbaru", "Durasi terpendek", "Durasi terpanjang"])
        self.lib_sort.currentIndexChanged.connect(lambda _: self.refresh_library())
        row.addWidget(self.lib_filter, 1); row.addWidget(self.lib_sort); lay.addLayout(row)
        self.lib_list_holder = QVBoxLayout(); lay.addLayout(self.lib_list_holder, 1)
        self.refresh_library()

    def refresh_library(self):
        songs = list(self.songs)
        q = self.lib_filter.text().lower().strip()
        if q:
            songs = [s for s in songs if all(w in f"{s['title']} {s['artist']} {s['album']}".lower()
                                             for w in q.split())]
        mode = self.lib_sort.currentText()
        key = {"Nama A–Z": lambda s: s["title"].lower(), "Nama Z–A": lambda s: s["title"].lower(),
               "Artis A–Z": lambda s: s["artist"].lower(), "Album A–Z": lambda s: s["album"].lower(),
               "Terbaru": lambda s: -(os.path.getmtime(s["path"]) if os.path.exists(s["path"]) else 0),
               "Durasi terpendek": lambda s: s["duration"], "Durasi terpanjang": lambda s: -s["duration"]}[mode]
        songs.sort(key=key, reverse=(mode == "Nama Z–A"))
        while self.lib_list_holder.count():
            w = self.lib_list_holder.takeAt(0).widget()
            if w: w.deleteLater()
        self.lib_list_holder.addWidget(self.song_list_widget(songs))

    def page_local(self):
        lay = self.clear_page("local")
        self.heading(lay, "Local Tracks", "Folder: " + ", ".join(self.folders))
        row = QHBoxLayout()
        b1 = QPushButton("+ Tambah Folder"); b1.clicked.connect(self.add_folder)
        b2 = QPushButton("+ Tambah File"); b2.clicked.connect(self.add_files)
        b3 = QPushButton("Pindai Ulang"); b3.clicked.connect(lambda: (self.scan_library(), self.show_page("local")))
        for b in (b1, b2, b3): row.addWidget(b)
        row.addStretch(1); lay.addLayout(row)
        lay.addWidget(self.song_list_widget(self.songs), 1)

    def page_downloads(self):
        lay = self.clear_page("downloads")
        self.heading(lay, "Downloads", f"Folder tujuan: {self.download_dir}")
        row = QHBoxLayout()
        b_open = QPushButton("Buka Folder Download"); b_open.clicked.connect(self.open_download_folder)
        b_change = QPushButton("Ganti Folder…"); b_change.clicked.connect(self.change_download_folder)
        row.addWidget(b_open); row.addWidget(b_change); row.addStretch(1); lay.addLayout(row)
        active = [d for d in self.downloads.values() if d["status"] in ("menunggu", "mengunduh", "memproses")]
        if active:
            lay.addWidget(QLabel("Sedang diunduh:"))
            for d in active:
                r = QHBoxLayout()
                label = QLabel(f"Unduh: {d['title']} — {d['status']} {d['percent']}%"
                               + (f"  ({d['speed']})" if d.get("speed") else ""))
                bar = QProgressBar(); bar.setRange(0, 100); bar.setValue(d["percent"])
                bar.setFixedWidth(260)
                btn = QPushButton("Batalkan")
                btn.clicked.connect(lambda _, k=d["key"]: self.cancel_download(k))
                r.addWidget(label, 1); r.addWidget(bar); r.addWidget(btn); lay.addLayout(r)
        recent = [d for d in self.downloads.values() if d["status"] in ("selesai", "gagal", "dibatalkan")]
        for d in recent[-5:]:
            icon = "✅" if d["status"] == "selesai" else "❌"
            txt = f"{icon} {d['title']} — {d['status']}"
            if d.get("path"): txt += f"\nFolder: {d['path']}"
            if d.get("error"): txt += f": {d['error']}"
            lab = QLabel(txt); lab.setWordWrap(True)
            lab.setStyleSheet("color:#b3b3b3;font-size:12px;"); lay.addWidget(lab)
        songs = [s for s in self.songs
                 if str(self.download_dir) in s["path"]]
        lay.addWidget(QLabel(f"Hasil download ({len(songs)} lagu):"))
        if not songs:
            lay.addWidget(QLabel("Belum ada hasil download. Cari lagu di Search, "
                                 "klik dua kali untuk mengunduh ke folder di atas."))
        lay.addWidget(self.song_list_widget(songs, show_path=True), 1)

    def page_favorites(self):
        lay = self.clear_page("favorites")
        self.heading(lay, "Favorites")
        songs = [s for s in self.songs if s["path"] in self.favorites]
        if not songs: lay.addWidget(QLabel("Belum ada favorit. Klik kanan lagu → Tambah ke Favorit."))
        lay.addWidget(self.song_list_widget(songs), 1)

    def page_playlists(self):
        lay = self.clear_page("playlists")
        self.heading(lay, "Playlists")
        row = QHBoxLayout()
        b = QPushButton("+ Playlist Baru"); b.clicked.connect(self.new_playlist); row.addWidget(b)
        row.addStretch(1); lay.addLayout(row)
        lst = QListWidget()
        for name, paths in self.playlists.items():
            item = QListWidgetItem(f"{name}   ({len(paths)} lagu)"); item.setData(Qt.UserRole, name)
            lst.addItem(item)
        lst.itemDoubleClicked.connect(lambda it: self.open_playlist(it.data(Qt.UserRole)))
        lay.addWidget(lst, 1)

    def open_playlist(self, name):
        lay = self.clear_page("playlists")
        self.heading(lay, name)
        paths = self.playlists.get(name, [])
        songs = [next((s for s in self.songs if s["path"] == p), None) for p in paths]
        songs = [s for s in songs if s]
        row = QHBoxLayout()
        play = QPushButton("Putar Semua")
        play.clicked.connect(lambda: self.play_from(songs, 0) if songs else None)
        back = QPushButton("← Semua Playlist"); back.clicked.connect(lambda: self.show_page("playlists"))
        delete = QPushButton("Hapus Playlist")
        delete.clicked.connect(lambda: (self.playlists.pop(name, None), self.persist(), self.show_page("playlists")))
        for b in (play, back, delete): row.addWidget(b)
        row.addStretch(1); lay.addLayout(row)
        lay.addWidget(self.song_list_widget(songs), 1)

    def page_queue(self):
        lay = self.clear_page("queue")
        self.heading(lay, "Queue", "Urutan putar saat ini")
        lst = QListWidget()
        for i, s in enumerate(self.queue):
            mark = "> " if i == self.qindex else "   "
            item = QListWidgetItem(f"{mark}{s['title']} — {s['artist']}"); item.setData(Qt.UserRole, i)
            lst.addItem(item)
        lst.itemDoubleClicked.connect(lambda it: self.play_index(it.data(Qt.UserRole)))
        lay.addWidget(lst, 1)

    def page_lyrics(self):
        lay = self.clear_page("lyrics")
        title = self.current["title"] if self.current else "Lyrics"
        self.heading(lay, "Lyrics", title)
        row = QHBoxLayout()
        self.btn_lyric_asli = QPushButton("Asli"); self.btn_lyric_romaji = QPushButton("Romaji")
        self.btn_lyric_asli.clicked.connect(lambda: self.set_lyric_mode("asli"))
        self.btn_lyric_romaji.clicked.connect(lambda: self.set_lyric_mode("romaji"))
        row.addWidget(self.btn_lyric_asli); row.addWidget(self.btn_lyric_romaji)
        self.btn_choose_lyrics = QPushButton("Lirik salah? Pilih lirik")
        self.btn_choose_lyrics.setEnabled(self.current is not None)
        self.btn_choose_lyrics.clicked.connect(
            lambda: self.choose_lyrics(self.current) if self.current
            else self.set_status("Putar lagu dulu untuk memilih lirik."))
        row.addWidget(self.btn_choose_lyrics)
        self.lyric_tr_combo = QComboBox()
        self.lyric_tr_combo.addItems(["Terjemahan: Indonesia (santai)",
                                      "Terjemahan: Indonesia (baku)",
                                      "Terjemahan: English",
                                      "Terjemahan: Mati"])
        self.lyric_tr_combo.setCurrentIndex(
            {"id-santai":0,"id":1,"en":2,"off":3}.get(self.lyric_translation,3))
        self.lyric_tr_combo.currentIndexChanged.connect(
            lambda i: self.set_lyric_translation(
                ["id-santai","id","en","off"][i]))
        row.addWidget(self.lyric_tr_combo); row.addStretch(1)
        for b in (self.btn_lyric_asli, self.btn_lyric_romaji, self.btn_choose_lyrics):
            b.setMinimumHeight(40)
        self.lyric_tr_combo.setMinimumHeight(40); self.lyric_tr_combo.setMaximumWidth(280)
        row.setSpacing(10); lay.addLayout(row)
        if self.current and self.current["path"] in self.lyric_choices:
            ch = self.lyric_choices[self.current["path"]]
            info = QLabel(f"Lirik pilihan manual: {ch.get('title') or ''} — "
                           f"{ch.get('artist') or ''}"
                           + ("  [ROMAJI]" if ch.get("is_romaji") else ""))
            info.setObjectName("muted"); info.setWordWrap(True); lay.addWidget(info)
        self.lyric_list = QListWidget()
        self.lyric_list.setWordWrap(True)
        self.lyric_list.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        _lc = "#ffffff" if self.dark else "#111111"
        _lm = "#a8a8a8" if self.dark else "#555555"
        self.lyric_list.setStyleSheet(
            f"QListWidget{{font-size:19px;background:transparent;border:none;}}"
            f"QListWidget::item{{padding:10px 24px;color:{_lm};}}"
            f"QListWidget::item:selected{{color:{_lc};font-weight:bold;background:transparent;}}"
            f"QListWidget::item:hover{{background:transparent;color:{_lc};}}"
            + self._scrollbar_css())
        self.lyric_list.setCursor(Qt.PointingHandCursor)
        self.lyric_list.setToolTip("Klik baris lirik untuk memutar lagu dari bagian itu")
        self.lyric_list.itemClicked.connect(self.seek_to_lyric)
        self.lyric_list.verticalScrollBar().sliderPressed.connect(self._lyric_manual_scroll)
        self.lyric_list.verticalScrollBar().actionTriggered.connect(
            lambda a: self._lyric_manual_scroll() if a else None)
        self.lyric_list.viewport().installEventFilter(self)
        lay.addWidget(self.lyric_list, 1)
        self.render_lyrics()

    def page_settings(self):
        lay = self.clear_page("settings")
        lay.setContentsMargins(0, 0, 0, 0); lay.setSpacing(0)
        scroll = QScrollArea(); scroll.setWidgetResizable(True)
        scroll.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        outer_w = QWidget(); outer = QHBoxLayout(outer_w)
        outer.setContentsMargins(28, 22, 28, 22); outer.setSpacing(0)
        content = QWidget(); content.setMaximumWidth(920); content.setMinimumWidth(0)
        content.setSizePolicy(QSizePolicy.Expanding, QSizePolicy.Preferred)
        cl = QVBoxLayout(content); cl.setContentsMargins(0, 0, 0, 0); cl.setSpacing(16)
        outer.addStretch(1); outer.addWidget(content, 10); outer.addStretch(1)
        scroll.setWidget(outer_w); lay.addWidget(scroll)
        self.heading(cl, "Settings")

        def card(title):
            frame = QFrame(); frame.setObjectName("settingsCard")
            v = QVBoxLayout(frame); v.setContentsMargins(20, 16, 20, 16); v.setSpacing(6)
            t = QLabel(title); t.setObjectName("cardTitle"); v.addWidget(t); v.addSpacing(4)
            cl.addWidget(frame); return v
        def row(parent, label, widget):
            w = QWidget(); w.setMinimumHeight(52)
            r = QHBoxLayout(w); r.setContentsMargins(0, 4, 0, 4); r.setSpacing(16)
            lab = QLabel(label); lab.setWordWrap(True); lab.setMinimumWidth(150)
            lab.setSizePolicy(QSizePolicy.Expanding, QSizePolicy.Preferred)
            if isinstance(widget, (QComboBox, QPushButton)):
                widget.setMinimumWidth(230); widget.setMaximumWidth(330); widget.setMinimumHeight(40)
            r.addWidget(lab, 1); r.addWidget(widget, 0, Qt.AlignRight)
            parent.addWidget(w); return w
        def note(parent, text):
            n = QLabel(text); n.setWordWrap(True); n.setObjectName("muted")
            n.setMinimumHeight(30); parent.addWidget(n); return n

        c1 = card("Tampilan")
        accent = QComboBox(); accent.addItems(list(ACCENTS.keys()))
        accent.setCurrentText(next((k for k, v in ACCENTS.items() if v == self.accent), "Hijau"))
        accent.currentTextChanged.connect(lambda k: (setattr(self, "accent", ACCENTS[k]),
                                                     self.apply_theme(), self.persist()))
        row(c1, "Warna aksen", accent)
        dark = QCheckBox("Tema gelap"); dark.setChecked(self.dark); dark.setMinimumHeight(40)
        dark.toggled.connect(lambda v: (setattr(self, "dark", v), self.apply_theme(), self.persist()))
        row(c1, "Tema", dark)
        tray_cb = QCheckBox("Aktifkan tray / tutup ke tray")
        tray_cb.setChecked(self.tray_enabled); tray_cb.setMinimumHeight(40)
        tray_cb.toggled.connect(self.set_tray_enabled)
        row(c1, "System tray", tray_cb)
        note(c1, "Bila aktif, tombol X menyembunyikan aplikasi ke system tray "
                 "seperti Spotify dan musik tetap jalan. Klik ikon tray untuk "
                 "membuka lagi, klik kanan untuk Play/Pause, Next, Prev, Keluar.")

        c2 = card("Download & Library")
        quality = QComboBox(); quality.addItems(["Hemat (±96 kbps)", "Standar (±192 kbps)", "Tertinggi"])
        quality.setCurrentText(self.state.get("quality", "Tertinggi"))
        quality.currentTextChanged.connect(lambda v: (self.state.update(quality=v), self.persist()))
        row(c2, "Kualitas download", quality)
        folder_btn = QPushButton("Tambah Folder Musik"); folder_btn.clicked.connect(self.add_folder)
        row(c2, "Folder library", folder_btn)
        dl_label = QLabel(str(self.download_dir)); dl_label.setWordWrap(True); dl_label.setObjectName("muted")
        dl_label.setMinimumWidth(230); dl_label.setMaximumWidth(330)
        row(c2, "Folder download", dl_label)
        b_open = QPushButton("Buka Folder Download"); b_open.clicked.connect(self.open_download_folder)
        row(c2, "", b_open)
        b_change = QPushButton("Ganti Folder Download…"); b_change.clicked.connect(self.change_download_folder)
        row(c2, "", b_change)
        meta_btn = QPushButton("Pilih Metadata Lagu Ini…"); meta_btn.clicked.connect(
            lambda: self.choose_metadata(self.current) if self.current else self.set_status("Putar lagu dulu."))
        row(c2, "Metadata & cover", meta_btn)
        # Update yt-dlp MANUAL saja (tidak ada update otomatis).
        self._ytdlp_btn = QPushButton("Update yt-dlp")
        self._ytdlp_btn.clicked.connect(self.update_ytdlp_manual)
        ver = core.ytdlp_version() or "tidak terdeteksi"
        row(c2, f"yt-dlp (versi {ver})", self._ytdlp_btn)
        self._ytdlp_status = note(c2, "yt-dlp tidak diperbarui otomatis. "
            "Klik tombol di atas bila download kena HTTP 403, lalu restart aplikasi.")

        c3 = card("Pemutaran & Equalizer")
        sleep = QComboBox(); sleep.addItems(["Mati", "15 menit", "30 menit", "60 menit"])
        sleep.currentTextChanged.connect(self.set_sleep)
        row(c3, "Sleep timer", sleep)
        cf = QComboBox(); cf.addItems(["0 detik (mati)", "3 detik", "6 detik", "10 detik"])
        cf.setCurrentIndex({0:0,3:1,6:2,10:3}.get(self.crossfade_sec,0))
        cf.currentIndexChanged.connect(lambda i: (setattr(self,"crossfade_sec",[0,3,6,10][i]), self.persist()))
        row(c3, "Crossfade antar lagu", cf)
        preset = QComboBox(); preset.addItems(list(core.EQ_PRESETS.keys()))
        preset.setCurrentText(self.eq_preset if self.eq_preset in core.EQ_PRESETS else "Flat")
        row(c3, "Equalizer preset", preset)
        self._eq_sliders = []
        for i, freq in enumerate(core.EQ_BANDS):
            w = QWidget(); w.setMinimumHeight(44)
            r = QHBoxLayout(w); r.setContentsMargins(0, 2, 0, 2); r.setSpacing(14)
            fl = QLabel(f"{freq} Hz"); fl.setFixedWidth(72); r.addWidget(fl)
            sl = QSlider(Qt.Horizontal); sl.setRange(-12, 12); sl.setMinimumHeight(32)
            sl.setValue(int(self.eq_gains[i]) if i < len(self.eq_gains) else 0)
            val = QLabel(f"{sl.value():+d} dB"); val.setFixedWidth(56)
            sl.valueChanged.connect(lambda v, lab=val: lab.setText(f"{v:+d} dB"))
            r.addWidget(sl, 1); r.addWidget(val); c3.addWidget(w)
            self._eq_sliders.append(sl)
        def apply_preset(name):
            gains = core.EQ_PRESETS.get(name, [0]*5)
            for sl, g in zip(self._eq_sliders, gains): sl.setValue(g)
            self.eq_preset = name
        preset.currentTextChanged.connect(apply_preset)
        eq_btn = QPushButton("Terapkan Equalizer")
        eq_btn.clicked.connect(lambda: self.apply_eq([sl.value() for sl in self._eq_sliders],
                                                     preset.currentText()))
        row(c3, "", eq_btn)
        note(c3, "Catatan EQ: QMediaPlayer tidak punya EQ langsung, jadi lagu dirender "
                 "ulang sebentar memakai filter ffmpeg lalu diputar dari hasil render "
                 "(posisi dipertahankan). Flat = file asli.")

        c4 = card("Sinkron & Lainnya")
        exp_btn = QPushButton("Ekspor Playlist (JSON)"); exp_btn.clicked.connect(self.export_backup)
        row(c4, "Sinkron Android–PC", exp_btn)
        imp_btn = QPushButton("Impor Playlist (JSON)"); imp_btn.clicked.connect(self.import_backup)
        row(c4, "", imp_btn)
        note(c4, "Format file sama dengan cadangan Android v12 (pure-music-backup.json). "
                 "Catatan: favorit/playlist berisi path/URI, jadi lagu yang sama di "
                 "perangkat lain perlu path yang cocok agar langsung terbaca.")
        mini_btn = QPushButton("Buka Mini Player"); mini_btn.clicked.connect(self.show_mini_player)
        row(c4, "Mini player melayang", mini_btn)
        cl.addStretch(1)


    # ---------------- system tray (seperti Spotify) ----------------
    def setup_tray(self):
        self.tray = QSystemTrayIcon(self)
        icon = app_icon()
        if icon.isNull():
            icon = make_icon("note", self.accent, 64)
        self.tray.setIcon(icon)
        self.tray.setToolTip("Pure Music Player")
        menu = QMenu()
        self._tray_play = QAction("Play", menu)
        self._tray_play.triggered.connect(self.toggle_play)
        act_next = QAction("Next", menu); act_next.triggered.connect(lambda: self.step(1))
        act_prev = QAction("Prev", menu); act_prev.triggered.connect(lambda: self.step(-1))
        act_open = QAction("Buka Pure Music Player", menu)
        act_open.triggered.connect(self.show_from_tray)
        act_quit = QAction("Keluar", menu); act_quit.triggered.connect(self.quit_app)
        menu.addAction(self._tray_play); menu.addAction(act_next); menu.addAction(act_prev)
        menu.addSeparator(); menu.addAction(act_open); menu.addSeparator()
        menu.addAction(act_quit)
        self.tray.setContextMenu(menu)
        self.tray.activated.connect(self._tray_activated)
        self._apply_tray_visibility()
        self._update_tray()

    def _apply_tray_visibility(self):
        app = QApplication.instance()
        if app is not None:
            app.setQuitOnLastWindowClosed(not self.tray_enabled)
        if self.tray is not None:
            if self.tray_enabled:
                self.tray.show()
            else:
                self.tray.hide()

    def set_tray_enabled(self, enabled):
        self.tray_enabled = bool(enabled)
        self._apply_tray_visibility()
        self.persist()
        self.set_status("System tray aktif. Tombol X akan menyembunyikan ke tray."
                        if self.tray_enabled else
                        "System tray mati. Tombol X akan menutup aplikasi.")

    def _tray_activated(self, reason):
        if reason in (QSystemTrayIcon.Trigger, QSystemTrayIcon.DoubleClick):
            if self.isVisible() and not self.isMinimized():
                self.hide()
            else:
                self.show_from_tray()

    def show_from_tray(self):
        self.showNormal(); self.raise_(); self.activateWindow()

    def quit_app(self):
        self._quitting = True
        if self.tray is not None:
            self.tray.hide()
        QApplication.instance().quit()

    def _update_tray(self):
        if getattr(self, "tray", None) is None:
            return
        playing = (hasattr(self, "player") and
                   self.player.playbackState() == QMediaPlayer.PlayingState)
        if hasattr(self, "_tray_play"):
            self._tray_play.setText("Pause" if playing else "Play")
        if getattr(self, "current", None):
            self.tray.setToolTip(f"{self.current['title']} — "
                                 f"{self.current.get('artist') or 'Pure Music Player'}")
        else:
            self.tray.setToolTip("Pure Music Player")

    def closeEvent(self, event):
        # X = sembunyi ke tray (musik tetap jalan) bila pengaturan aktif
        # dan ikon tray benar-benar tampil, supaya user bisa membuka lagi.
        if (self.tray_enabled and not self._quitting and self.tray is not None
                and self.tray.isVisible()
                and QSystemTrayIcon.isSystemTrayAvailable()):
            event.ignore()
            self.hide()
            if not self._tray_notified:
                self._tray_notified = True
                self.tray.showMessage(
                    "Pure Music Player",
                    "Aplikasi berjalan di system tray. Klik ikonnya untuk membuka, "
                    "klik kanan lalu Keluar untuk menutup.",
                    QSystemTrayIcon.Information, 4000)
            return
        super().closeEvent(event)

    # ---------------- library ----------------
    def scan_library(self):
        found = {}
        for folder in self.folders + [str(self.download_dir)]:
            p = Path(folder)
            if not p.exists(): continue
            for f in p.rglob("*"):
                if f.is_file() and f.suffix.lower() in AUDIO_EXT:
                    found[str(f)] = read_tags(f)
        self.songs = sorted(found.values(), key=lambda s: s["title"].lower())
        self.set_status(f"{len(self.songs)} lagu di library.")

    def add_folder(self):
        d = QFileDialog.getExistingDirectory(self, "Pilih folder musik")
        if d and d not in self.folders:
            self.folders.append(d); self.persist(); self.scan_library(); self.show_page("local")

    def add_files(self):
        files, _ = QFileDialog.getOpenFileNames(self, "Pilih file audio", "",
                                                "Audio (*.mp3 *.m4a *.flac *.ogg *.wav *.opus *.aac)")
        for f in files:
            folder = str(Path(f).parent)
            if folder not in self.folders: self.folders.append(folder)
        if files: self.persist(); self.scan_library(); self.show_page("local")

    def persist(self):
        self.state.update(favorites=sorted(self.favorites), playlists=self.playlists,
                          folders=self.folders, accent=self.accent, dark=self.dark,
                          lyric_mode=self.lyric_mode,
                          lyric_choices=self.lyric_choices,
                          download_dir=str(self.download_dir),
                          eq_gains=self.eq_gains, eq_preset=self.eq_preset,
                          crossfade_sec=self.crossfade_sec,
                          lyric_translation=self.lyric_translation,
                          translation_cache=self.translation_cache,
                          tray_enabled=self.tray_enabled)
        save_state(self.state)

    # ---------------- pemutaran ----------------
    def play_from(self, songs, index):
        if not songs: return
        self.queue = list(songs); self.play_index(index)

    def play_index(self, index):
        if self._metadata_writing:
            self.set_status("Sedang menulis metadata, tunggu sebentar…"); return
        if not (0 <= index < len(self.queue)): return
        self.qindex = index; self.current = self.queue[index]
        self._pending_restore_seek = None
        self._stop_fade()
        self.translated_lines = None
        self.player.setSource(QUrl.fromLocalFile(self.playback_source(self.current)))
        self.player.play()
        self.bar_title.setText(self.current["title"])
        self.bar_artist.setText(self.current["artist"] or "Artis tidak diketahui")
        pm = pixmap_from_bytes(self.current.get("cover"), 56)
        if pm: self.bar_cover.setPixmap(pm); self.bar_cover.setText("")
        else:
            self.bar_cover.setPixmap(QPixmap()); self.bar_cover.setText((self.current["title"][:1] or "♪").upper())
        self._refresh_icons()
        self.setWindowTitle(f"{self.current['title']} — Pure Music Player")
        self._update_tray()
        self.lyrics = None; self.fetch_lyrics_async()
        self._sync_mini()
        self.maybe_render_eq(self.current)

    def toggle_play(self):
        if self._metadata_writing:
            self.set_status("Sedang menulis metadata, tunggu sebentar…"); return
        if self.current is None:
            if self.songs: self.play_from(self.songs, 0)
            return
        if self.player.playbackState() == QMediaPlayer.PlayingState: self.player.pause()
        else: self.player.play()

    def step(self, delta):
        if not self.queue: return
        if self.shuffle and delta > 0:
            self.play_index(random.randrange(len(self.queue))); return
        nxt = self.qindex + delta
        if nxt >= len(self.queue):
            if self.repeat == 1: nxt = 0
            else: self.set_status("Lagu terakhir."); return
        if nxt < 0:
            if self.repeat == 1: nxt = len(self.queue) - 1
            else: self.set_status("Lagu pertama."); return
        self.play_index(nxt)

    def toggle_shuffle(self):
        self.shuffle = not self.shuffle
        self._refresh_icons()
        self.set_status("Shuffle " + ("nyala." if self.shuffle else "mati."))

    def cycle_repeat(self):
        self.repeat = (self.repeat + 1) % 3
        self.btn_repeat.setText("1" if self.repeat == 2 else ""); self._refresh_icons()
        self._refresh_icons()
        self.set_status(["Repeat mati.", "Repeat semua.", "Repeat satu lagu."][self.repeat])

    def set_sleep(self, text):
        mins = {"15 menit": 15, "30 menit": 30, "60 menit": 60}.get(text)
        if mins:
            self.sleep_timer.start(mins * 60 * 1000); self.set_status(f"Sleep timer {mins} menit.")
        else:
            self.sleep_timer.stop(); self.set_status("Sleep timer mati.")

    def on_position(self, pos):
        if not self.seek.isSliderDown():
            self.seek.setValue(pos); self.time_now.setText(core.fmt_ms(pos))
        self.highlight_lyric(pos)
        self._maybe_crossfade(pos)

    def on_duration(self, dur):
        self.seek.setRange(0, dur); self.time_total.setText(core.fmt_ms(dur))

    def on_play_state(self, state):
        self._refresh_icons()
        self._sync_mini()
        self._update_tray()

    def on_media_status(self, status):
        if self._metadata_writing:
            return  # source sengaja dilepas saat menulis metadata
        if status in (QMediaPlayer.LoadedMedia, QMediaPlayer.BufferedMedia) \
                and self._pending_restore_seek:
            self._apply_pending_restore_seek()
        if status in (QMediaPlayer.LoadedMedia, QMediaPlayer.BufferedMedia) \
                and getattr(self, "_pending_lyric_seek", None) is not None:
            t = self._pending_lyric_seek; self._pending_lyric_seek = None
            self.player.setPosition(t); self.player.play()
        if status == QMediaPlayer.EndOfMedia and not self._fading:
            if self.repeat == 2: self.play_index(self.qindex)
            else: self.step(1)

    def toggle_favorite_current(self):
        if self.current: self.toggle_favorite(self.current)

    def toggle_favorite(self, song):
        p = song["path"]
        self.favorites.discard(p) if p in self.favorites else self.favorites.add(p)
        self.persist()
        if self.current and self.current["path"] == p:
            self._refresh_icons()

    def new_playlist(self):
        name, ok = QInputDialog.getText(self, "Playlist Baru", "Nama playlist:")
        if ok and name.strip():
            self.playlists.setdefault(name.strip(), []); self.persist(); self.show_page("playlists")

    def song_menu(self, song, pos):
        menu = QMenu(self)
        menu.addAction("Putar", lambda: self.play_from(self.songs, self.songs.index(song))
                       if song in self.songs else self.play_from([song], 0))
        menu.addAction("Putar Berikutnya", lambda: self.queue.insert(self.qindex + 1, song))
        menu.addAction("Tambah ke Antrian", lambda: self.queue.append(song))
        menu.addAction("Favorit" if song["path"] not in self.favorites else "Hapus dari Favorit",
                       lambda: self.toggle_favorite(song))
        sub = menu.addMenu("Tambah ke Playlist")
        for name in self.playlists:
            sub.addAction(name, lambda n=name: self.add_to_playlist(n, song))
        sub.addAction("+ Playlist Baru…", lambda: self.new_playlist_with(song))
        menu.addAction("Pilih Lirik…", lambda: self.choose_lyrics(song))
        menu.addAction("Pilih metadata…", lambda: self.choose_metadata(song))
        menu.addAction("Lengkapi metadata", lambda: self.auto_metadata(song))
        menu.exec(pos)

    def add_to_playlist(self, name, song):
        if song["path"] not in self.playlists[name]:
            self.playlists[name].append(song["path"]); self.persist()
        self.set_status(f"Ditambahkan ke {name}.")

    def new_playlist_with(self, song):
        name, ok = QInputDialog.getText(self, "Playlist Baru", "Nama playlist:")
        if ok and name.strip():
            self.playlists.setdefault(name.strip(), []); self.add_to_playlist(name.strip(), song)

    # ---------------- search & download yt-dlp ----------------
    def do_search(self):
        q = self.search_input.text().strip()
        if not q: return
        self.set_status(f"Mencari “{q}”…")
        def work():
            try:
                import yt_dlp
                opts = core.ytdlp_base_opts(); opts.update({"extract_flat": True, "skip_download": True})
                with yt_dlp.YoutubeDL(opts) as ydl:
                    info = ydl.extract_info(f"ytsearch15:{q}", download=False)
                results = [{"id": e.get("id"), "title": e.get("title", ""), "uploader": e.get("uploader", ""),
                            "duration": e.get("duration") or 0, "url": e.get("url") or
                            f"https://www.youtube.com/watch?v={e.get('id')}"}
                           for e in (info.get("entries") or []) if e]
                self.sig.search_done.emit(results)
            except Exception as e:
                self.sig.status.emit(f"Pencarian gagal: {e}")
        threading.Thread(target=work, daemon=True).start()

    def show_search_results(self, results):
        self.search_results.clear()
        for r in results:
            item = QListWidgetItem(f"{r['title']}   —   {r['uploader']}    {core.fmt_ms(r['duration']*1000)}")
            item.setData(Qt.UserRole, r); self.search_results.addItem(item)
        try: self.search_results.itemDoubleClicked.disconnect()
        except Exception: pass
        self.search_results.itemDoubleClicked.connect(lambda it: self.download(it.data(Qt.UserRole)))
        self.set_status(f"{len(results)} hasil. Klik dua kali untuk download.")

    # ---- folder download ----
    def open_download_folder(self):
        self.download_dir.mkdir(parents=True, exist_ok=True)
        QDesktopServices.openUrl(QUrl.fromLocalFile(str(self.download_dir)))

    def change_download_folder(self):
        d = QFileDialog.getExistingDirectory(self, "Pilih folder download",
                                             str(self.download_dir))
        if d:
            self.download_dir = Path(d)
            self.download_dir.mkdir(parents=True, exist_ok=True)
            self.persist(); self.scan_library()
            self.set_status(f"Folder download: {self.download_dir}")
            self.show_toast(f"Folder download diganti:\n{self.download_dir}")
            self.show_page(self.current_page)

    def cancel_download(self, key):
        d = self.downloads.get(key)
        if d and d["status"] in ("menunggu", "mengunduh", "memproses"):
            d["cancel"] = True; d["status"] = "membatalkan"
            self.set_status(f"Membatalkan download {d['title']}…")
            if self.current_page == "downloads": self.show_page("downloads")

    def _progress_hook(self, key, title):
        def hook(info):
            d = self.downloads.get(key)
            if d and d.get("cancel"):
                raise Exception("Dibatalkan pengguna")
            if info.get("status") == "downloading":
                total = info.get("total_bytes") or info.get("total_bytes_estimate") or 0
                done = info.get("downloaded_bytes") or 0
                percent = int(done * 100 / total) if total else 0
                speed = info.get("speed") or 0
                eta = info.get("eta")
                self.sig.download_progress.emit({
                    "key": key, "title": title, "percent": percent,
                    "status": "mengunduh",
                    "speed": f"{speed/1024:.0f} KB/s" if speed else "",
                    "eta": eta})
            elif info.get("status") == "finished":
                self.sig.download_progress.emit({
                    "key": key, "title": title, "percent": 100,
                    "status": "memproses", "speed": "", "eta": None})
        return hook

    def on_download_progress(self, payload):
        d = self.downloads.get(payload["key"])
        if not d: return
        changed = (d["percent"] != payload["percent"] or d["status"] != payload["status"])
        d.update(percent=payload["percent"], status=payload["status"],
                 speed=payload.get("speed", ""))
        eta = payload.get("eta")
        self.set_status(f"Unduh: Mengunduh {d['title']}… {d['percent']}%"
                        + (f" ({d['speed']})" if d.get("speed") else "")
                        + (f", sisa ±{eta} dtk" if eta else "")
                        if d["status"] == "mengunduh"
                        else f"Memproses {d['title']} menjadi MP3…")
        self._mark_search_item(d)
        if changed and self.current_page == "downloads":
            self.show_page("downloads")

    def _mark_search_item(self, d):
        lst = getattr(self, "search_results", None)
        if lst is None: return
        for i in range(lst.count()):
            item = lst.item(i); r = item.data(Qt.UserRole) or {}
            if r.get("url") == d["key"]:
                base = f"{r['title']}   —   {r['uploader']}    {core.fmt_ms(r['duration']*1000)}"
                if d["status"] in ("mengunduh", "memproses", "menunggu"):
                    item.setText(f"Unduh: {d['percent']}%  {base}")
                elif d["status"] == "selesai":
                    item.setText(f"[Selesai] Terdownload  {base}")
                elif d["status"] in ("gagal", "dibatalkan"):
                    item.setText(f"[Gagal] {d['status']}  {base}")
                break

    def download(self, result):
        key = result.get("url") or result.get("id") or result["title"]
        existing = self.downloads.get(key)
        if existing and existing["status"] in ("menunggu", "mengunduh", "memproses"):
            self.set_status(f"Sudah sedang diunduh: {result['title']} ({existing['percent']}%)")
            self.show_page("downloads"); return
        self.download_dir.mkdir(parents=True, exist_ok=True)
        dest = self.download_dir
        quality = self.state.get("quality", "Tertinggi")
        abr = {"Hemat (±96 kbps)": "96", "Standar (±192 kbps)": "192"}.get(quality, "0")
        self.downloads[key] = {"key": key, "title": result["title"], "status": "menunggu",
                               "percent": 0, "path": "", "error": "", "cancel": False,
                               "speed": ""}
        self.set_status(f"Unduh: Mengunduh {result['title']}… 0% → {dest}")
        self.show_toast(f"Unduh: Mengunduh {result['title']}\nke {dest}\n"
                        "Progress di halaman Downloads.")
        self._mark_search_item(self.downloads[key])
        def work():
            try:
                path = core.download_audio(
                    result["url"], dest, abr=abr,
                    progress_hook=self._progress_hook(key, result["title"]),
                    ffmpeg_dir=find_ffmpeg_dir(),
                    status_cb=lambda m: self.sig.status.emit(f"Unduh: {result['title']}: {m}"),
                    cancel_check=lambda: self.downloads.get(key, {}).get("cancel"))
                try:
                    artist, title = core.split_artist_title(result["title"])
                    cands = core.metadata_candidates(artist or result["uploader"], title,
                                                     result.get("duration") or 0)
                    if cands and path.exists(): embed_metadata(path, cands[0])
                except Exception: pass
                self.sig.download_done.emit({"key": key, "path": str(path), "ok": True,
                    "msg": f"[Selesai] Selesai download: {path.name}\nFolder: {path}"})
            except Exception as e:
                cancelled = "Dibatalkan pengguna" in str(e)
                hint = "" if cancelled or find_ffmpeg_dir() else \
                    " ffmpeg tidak ditemukan: jalankan fetch_ffmpeg.py (atau build_exe.bat) dulu."
                self.sig.download_done.emit({"key": key, "path": "", "ok": False,
                    "cancelled": cancelled,
                    "msg": (f"Download dibatalkan: {result['title']}" if cancelled
                            else f"[Gagal] Download gagal: {result['title']} — {e}.{hint}")})
        threading.Thread(target=work, daemon=True).start()

    def on_download_done(self, payload):
        if isinstance(payload, str):  # kompatibilitas lama
            payload = {"key": "", "path": payload, "msg": payload, "ok": bool(payload)}
        key = payload.get("key") or ""
        d = self.downloads.get(key)
        if d:
            d["status"] = "selesai" if payload.get("ok") else \
                ("dibatalkan" if payload.get("cancelled") else "gagal")
            d["percent"] = 100 if payload.get("ok") else d["percent"]
            d["path"] = payload.get("path") or ""
            d["error"] = "" if payload.get("ok") else payload.get("msg", "")
            self._mark_search_item(d)
        self.set_status(payload.get("msg", ""))
        if key:  # hanya download sungguhan yang memunculkan toast
            self.show_toast(payload.get("msg", ""))
        self.scan_library()  # lagu langsung masuk library
        if self.current_page in ("downloads", "home", "library", "local"):
            self.show_page(self.current_page)

    # ---------------- metadata manual ----------------
    def _after_metadata_change(self, song, msg):
        """Bersihkan cache lirik lama (agar lirik tidak ikut salah),
        refresh library + player bar."""
        self.lyric_choices.pop(song["path"], None)
        for k in [k for k in self.translation_cache if song["path"] in str(k)]:
            self.translation_cache.pop(k, None)
        self.persist(); self.scan_library()
        if self.current and self.current["path"] == song["path"]:
            self.current = read_tags(song["path"])
            self.bar_title.setText(self.current["title"])
            self.bar_artist.setText(self.current["artist"] or "Artis tidak diketahui")
            pm = pixmap_from_bytes(self.current.get("cover"), 56)
            if pm: self.bar_cover.setPixmap(pm); self.bar_cover.setText("")
            else:
                self.bar_cover.setPixmap(QPixmap())
                self.bar_cover.setText((self.current["title"][:1] or "♪").upper())
            self.setWindowTitle(f"{self.current['title']} — Pure Music Player")
            self._update_tray()
            self.lyrics = None; self.translated_lines = None
            self.fetch_lyrics_async(); self._sync_mini()
        if self.current_page in ("home", "library", "local", "favorites", "playlists"):
            self.show_page(self.current_page)
        self.set_status(msg); self.show_toast(msg)

    def auto_metadata(self, song):
        self.set_status("Mencari metadata…")
        def work():
            try:
                cands = core.metadata_candidates(song["artist"], song["title"], song["duration"])
            except Exception as e:
                self.sig.status.emit(f"Gagal mencari metadata: {e}"); return
            if cands:
                # Penulisan lewat handler GUI agar player bisa dilepas dulu
                # bila lagu ini sedang diputar (WinError 5 di Windows).
                self.sig.metadata_write_ready.emit(
                    {"song": song, "kind": "embed", "cand": cands[0],
                     "ok_msg": f"Metadata dilengkapi: {cands[0]['title']} — {cands[0]['artist']}"})
            else: self.sig.status.emit("Metadata tidak ditemukan.")
        threading.Thread(target=work, daemon=True).start()

    # ---- tulis metadata tanpa mengunci file yang sedang diputar ----
    @staticmethod
    def _same_path(a, b):
        if not a or not b: return False
        return os.path.normcase(os.path.abspath(str(a))) == \
            os.path.normcase(os.path.abspath(str(b)))

    def _prepare_metadata_write(self, song):
        """Di thread GUI, sebelum menulis: bila lagu target sedang diputar
        (atau dipegang player crossfade), pause + lepas source-nya agar
        Windows mengizinkan file ditimpa. Kembalikan info pemulihan
        {path, pos, was_playing} atau None bila file tidak dipegang player."""
        target = song["path"]
        is_current = bool(self.current) and self._same_path(self.current["path"], target)
        try:
            player2_file = self.player2.source().toLocalFile()
        except Exception:
            player2_file = ""
        player2_holds = self._same_path(player2_file, target)
        if not is_current and not player2_holds:
            return None
        pos = self.player.position() if is_current else 0
        was_playing = is_current and \
            self.player.playbackState() == QMediaPlayer.PlayingState
        self._metadata_writing = True
        if self._fading or player2_holds:
            self._stop_fade()
            self.player2.stop(); self.player2.setSource(QUrl())
        if is_current:
            self.player.pause(); self.player.stop()
            self.player.setSource(QUrl())  # lepas handle file sepenuhnya
        return {"path": target, "pos": int(pos or 0),
                "was_playing": bool(was_playing), "is_current": is_current}

    def _restore_player_after_metadata(self, restore):
        """Muat ulang lagu aktif di posisi yang sama setelah penulisan
        (berhasil maupun gagal); lanjut play bila sebelumnya play."""
        if not restore:
            return
        self._metadata_writing = False
        if not restore.get("is_current"):
            return
        if not self.current or not self._same_path(self.current["path"], restore["path"]):
            return
        self.player.setSource(QUrl.fromLocalFile(self.playback_source(self.current)))
        pos = int(restore.get("pos") or 0)
        if pos > 0:
            # setPosition sebelum media termuat akan hilang (lagu mulai
            # dari 0), jadi seek ditunda sampai LoadedMedia/BufferedMedia.
            self._pending_restore_seek = {"pos": pos,
                                          "was_playing": restore.get("was_playing")}
            QTimer.singleShot(2500, lambda: self._apply_pending_restore_seek(force=True))
        elif restore.get("was_playing"):
            self.player.play()
        # mtime file berubah -> cache EQ lama tidak berlaku, render ulang.
        self.maybe_render_eq(self.current)

    def _apply_pending_restore_seek(self, force=False):
        pending = self._pending_restore_seek
        if not pending:
            return
        if not force and self.player.mediaStatus() not in (
                QMediaPlayer.LoadedMedia, QMediaPlayer.BufferedMedia):
            return
        self._pending_restore_seek = None
        self.player.setPosition(pending["pos"])
        if pending.get("was_playing"):
            self.player.play()

    def on_metadata_write_ready(self, payload):
        """Thread GUI: lepas player bila perlu, lalu tulis di thread pekerja."""
        song = payload["song"]
        restore = self._prepare_metadata_write(song)
        if restore and restore.get("is_current"):
            self.set_status("Menulis metadata… lagu dijeda sebentar, "
                            "lalu dilanjutkan dari posisi yang sama.")
        def work():
            try:
                if payload.get("kind") == "clear":
                    clear_metadata(song["path"])
                else:
                    embed_metadata(song["path"], payload["cand"])
                self.sig.metadata_apply_done.emit(
                    {"ok": True, "msg": payload["ok_msg"], "song": song,
                     "restore": restore})
            except Exception as e:
                self.sig.metadata_apply_done.emit(
                    {"ok": False, "msg": f"Gagal: {e}", "song": song,
                     "restore": restore})
        threading.Thread(target=work, daemon=True).start()

    # ---- pilih metadata manual ----
    # PENTING: hasil thread pekerja HARUS kembali ke GUI lewat Signal.
    # QTimer.singleShot dari thread tanpa event loop tidak pernah jalan,
    # itulah sebabnya dulu hanya tulisan "N kandidat metadata" yang muncul
    # di sidebar dan dialognya tidak pernah tampil.
    def on_metadata_candidates(self, payload):
        st = self._metadata_state
        if st and payload.get("token") == st["token"]:
            st["fill"](payload.get("cands") or [], payload.get("error"))

    def on_metadata_cover(self, payload):
        st = self._metadata_state
        if not st or payload.get("token") != st["token"]:
            return
        lst = st["list"]
        i = payload.get("index", -1)
        if 0 <= i < lst.count():
            item = lst.item(i)
            cand = item.data(Qt.UserRole) or {}
            if cand.get("cover") == payload.get("url"):
                pm = pixmap_from_bytes(payload.get("data"), 56)
                if pm:
                    item.setIcon(QIcon(pm))

    def on_metadata_apply(self, payload):
        st = self._metadata_state
        # Player dimuat ulang dulu (posisi sama) apa pun hasil tulisnya.
        self._restore_player_after_metadata(payload.get("restore"))
        if payload.get("ok"):
            if st:
                st["dialog"].accept()
            self._metadata_state = None
            self._after_metadata_change(payload["song"], payload["msg"])
        elif st:
            st["set_busy"](False)
            st["status"].setText(payload["msg"])
            QMessageBox.warning(st["dialog"], "Metadata", payload["msg"])
        else:
            self.set_status(payload["msg"]); self.show_toast(payload["msg"])

    def update_ytdlp_manual(self):
        """Tombol manual Settings: satu-satunya jalur update yt-dlp."""
        btn = getattr(self, "_ytdlp_btn", None)
        if btn is not None:
            btn.setEnabled(False); btn.setText("Mengupdate yt-dlp…")
        if getattr(self, "_ytdlp_status", None) is not None:
            self._ytdlp_status.setText("Mengupdate yt-dlp…")
        self.set_status("Mengupdate yt-dlp (manual)…")
        def work():
            ok, msg = core.update_ytdlp_manual()
            self.sig.ytdlp_update_done.emit({"ok": ok, "msg": msg})
        threading.Thread(target=work, daemon=True).start()

    def on_ytdlp_update_done(self, payload):
        btn = getattr(self, "_ytdlp_btn", None)
        if btn is not None:
            btn.setEnabled(True); btn.setText("Update yt-dlp")
        if getattr(self, "_ytdlp_status", None) is not None:
            self._ytdlp_status.setText(payload["msg"])
        self.set_status(payload["msg"]); self.show_toast(payload["msg"])

    def choose_metadata(self, song):
        if not song:
            self.set_status("Putar/pilih lagu dulu untuk memilih metadata.")
            return
        # Dialog langsung dibuka di thread GUI; kandidat dimuat async
        # dan daftarnya terisi begitu hasil pencarian tiba.
        self.metadata_dialog(song)

    def metadata_dialog(self, song):
        dlg = QDialog(self)
        dlg.setWindowTitle("Pilih Metadata")
        dlg.setModal(True)
        dlg.setMinimumSize(760, 560)
        dlg.resize(840, 640)
        # Tengahkan di atas jendela utama.
        geo = self.frameGeometry()
        dlg.move(geo.center().x() - dlg.width() // 2,
                 geo.center().y() - dlg.height() // 2)
        lay = QVBoxLayout(dlg)
        lay.setContentsMargins(18, 16, 18, 16); lay.setSpacing(10)
        head = QLabel(f"Pilih metadata untuk:\n{song['title']} — "
                      f"{song['artist'] or 'Artis tidak diketahui'}")
        head.setStyleSheet("font-size:16px;font-weight:bold;")
        head.setWordWrap(True)
        lay.addWidget(head)
        # pencarian manual judul/artis
        row = QHBoxLayout(); row.setSpacing(8)
        title_in = QLineEdit(song["title"]); title_in.setPlaceholderText("Judul")
        title_in.setMinimumHeight(40)
        artist_in = QLineEdit(song["artist"] or ""); artist_in.setPlaceholderText("Artis")
        artist_in.setMinimumHeight(40)
        btn_search = QPushButton("Cari Kandidat"); btn_search.setMinimumHeight(40)
        row.addWidget(title_in, 1); row.addWidget(artist_in, 1); row.addWidget(btn_search)
        lay.addLayout(row)
        status = QLabel("Mencari kandidat metadata…")
        status.setStyleSheet("font-size:13px;")
        lay.addWidget(status)
        lst = QListWidget(); lst.setIconSize(QSize(56, 56))
        lst.setSpacing(4)
        lst.setStyleSheet(
            "QListWidget::item{padding:8px 10px;border-radius:8px;}"
            + ("QListWidget::item:selected{background:%s;color:white;}" % self.accent)
            + self._scrollbar_css())
        lay.addWidget(lst, 1)
        hint = QLabel("Klik kandidat untuk memilih, klik dua kali atau tombol "
                      "\"Pakai yang Dipilih\" untuk menerapkan.")
        hint.setWordWrap(True)
        lay.addWidget(hint)

        state = {"dialog": dlg, "list": lst, "status": status, "token": 0}
        self._metadata_state = state

        btn_row = QHBoxLayout(); btn_row.setSpacing(8)
        btn = QPushButton("Pakai yang Dipilih"); btn.setMinimumHeight(44)
        btn.setEnabled(False)
        btn_yt = QPushButton("Pakai Thumbnail YouTube Saja"); btn_yt.setMinimumHeight(44)
        btn_clear = QPushButton("Hapus Metadata / Cover"); btn_clear.setMinimumHeight(44)
        btn_cancel = QPushButton("Batal"); btn_cancel.setMinimumHeight(44)
        btn_cancel.clicked.connect(dlg.reject)
        btn_row.addWidget(btn, 1); btn_row.addWidget(btn_yt)
        btn_row.addWidget(btn_clear); btn_row.addWidget(btn_cancel)
        lay.addLayout(btn_row)

        def set_busy(busy):
            for b in (btn_search, btn_yt, btn_clear):
                b.setEnabled(not busy)
            btn.setEnabled(not busy and lst.currentItem() is not None)
        state["set_busy"] = set_busy

        def fill(candidates, error=None):
            lst.clear()
            btn.setEnabled(False)
            if error:
                status.setText(f"Gagal mencari kandidat: {error} "
                               "Ubah judul/artis lalu klik Cari Kandidat.")
                set_busy(False)
                return
            if not candidates:
                status.setText("Tidak ada kandidat ditemukan. Ubah judul/artis "
                               "di atas lalu klik Cari Kandidat.")
                set_busy(False)
                return
            status.setText(f"{len(candidates)} kandidat metadata — "
                           "pilih salah satu dari daftar di bawah:")
            token = state["token"]
            for c in candidates:
                dur = core.fmt_ms(c["duration"] * 1000) if c.get("duration") else "-"
                item = QListWidgetItem(
                    f"{c['title']} — {c['artist']}\n"
                    f"Album: {c['album'] or '-'}  •  Tahun: {c['year'] or '-'}  •  "
                    f"Durasi: {dur}  •  Sumber: {c['source']}")
                item.setData(Qt.UserRole, c)
                item.setSizeHint(QSize(0, 72))
                lst.addItem(item)
            lst.setCurrentRow(0)
            set_busy(False)
            # Cover album/lagu dimuat async, kembali lewat Signal.
            def load_covers():
                import urllib.request
                for i, c in enumerate(candidates):
                    if not c.get("cover"):
                        continue
                    try:
                        req = urllib.request.Request(
                            c["cover"], headers={"User-Agent": "PureMusicPlayer-PC/1.0"})
                        data = urllib.request.urlopen(req, timeout=15).read()
                        self.sig.metadata_cover_done.emit(
                            {"token": token, "index": i,
                             "url": c["cover"], "data": data})
                    except Exception:
                        pass
            threading.Thread(target=load_covers, daemon=True).start()
        state["fill"] = fill

        def fetch():
            state["token"] += 1
            token = state["token"]
            status.setText("Mencari kandidat metadata…")
            set_busy(True)
            artist = artist_in.text().strip(); title = title_in.text().strip()
            def work():
                try:
                    cands = core.metadata_candidates(artist, title, song["duration"])
                    self.sig.metadata_candidates_done.emit(
                        {"token": token, "cands": cands, "error": None})
                except Exception as e:
                    self.sig.metadata_candidates_done.emit(
                        {"token": token, "cands": [], "error": str(e)})
            threading.Thread(target=work, daemon=True).start()
        btn_search.clicked.connect(fetch)
        title_in.returnPressed.connect(fetch)
        artist_in.returnPressed.connect(fetch)

        def apply_in_thread(kind, cand, ok_msg):
            # Lewat handler GUI: lagu aktif dijeda + source dilepas dulu
            # agar file tidak terkunci Windows (WinError 5), lalu dimuat
            # ulang di posisi yang sama setelah penulisan selesai.
            set_busy(True)
            status.setText("Menerapkan metadata…")
            self.on_metadata_write_ready(
                {"song": song, "kind": kind, "cand": cand, "ok_msg": ok_msg})

        def apply_selected(item=None):
            item = item or lst.currentItem()
            if not item:
                status.setText("Pilih dulu salah satu kandidat dari daftar.")
                return
            c = item.data(Qt.UserRole)
            apply_in_thread("embed", c,
                            f"Metadata diterapkan: {c['title']} — {c['artist']}. "
                            "Lirik dicari ulang.")
        lst.itemDoubleClicked.connect(apply_selected)
        lst.currentItemChanged.connect(
            lambda cur, _prev: btn.setEnabled(cur is not None and btn_search.isEnabled()))
        btn.clicked.connect(lambda: apply_selected())

        def youtube_only():
            set_busy(True)
            status.setText("Mencari thumbnail YouTube…")
            artist = artist_in.text().strip() or song["artist"]
            title = title_in.text().strip() or song["title"]
            def work():
                try:
                    cand = core.youtube_thumbnail_candidate(
                        artist, title, song["duration"])
                except Exception:
                    cand = None
                if not cand:
                    self.sig.metadata_apply_done.emit(
                        {"ok": False, "song": song,
                         "msg": "Thumbnail YouTube tidak ditemukan. "
                                "Cover lama dipertahankan."})
                    return
                cand = dict(cand, title=title, artist=artist,
                            clear_fields=["TALB", "TDRC", "TCON", "TRCK"])
                self.sig.metadata_write_ready.emit(
                    {"song": song, "kind": "embed", "cand": cand,
                     "ok_msg": "Cover diganti thumbnail YouTube. Lirik dicari ulang."})
            threading.Thread(target=work, daemon=True).start()
        btn_yt.clicked.connect(youtube_only)

        def clear_all():
            if QMessageBox.question(dlg, "Hapus Metadata",
                    "Hapus semua metadata dan cover lagu ini?") != QMessageBox.Yes:
                return
            apply_in_thread("clear", None, "Metadata dan cover dihapus.")
        btn_clear.clicked.connect(clear_all)

        fetch()  # langsung cari kandidat begitu dialog terbuka
        dlg.exec()
        if self._metadata_state is state:
            self._metadata_state = None

    # ---------------- lirik ----------------
    @staticmethod
    def _lyrics_to_state(data):
        """Dict lirik -> JSON-able untuk disimpan sebagai pilihan manual."""
        if not data: return None
        return {"synced": [list(x) for x in data.get("synced") or []],
                "plain": data.get("plain") or "",
                "romaji": [list(x) for x in data["romaji"]] if data.get("romaji") else None,
                "title": data.get("title"), "artist": data.get("artist"),
                "album": data.get("album"),
                "candidate_id": data.get("candidate_id"),
                "is_romaji": bool(data.get("is_romaji"))}

    @staticmethod
    def _lyrics_from_state(saved):
        if not saved: return None
        return core.sanitize_lyrics({"synced": [(int(t), x) for t, x in saved.get("synced") or []],
                "plain": saved.get("plain") or "",
                "romaji": [(int(t), x) for t, x in saved["romaji"]]
                          if saved.get("romaji") else None,
                "title": saved.get("title"), "artist": saved.get("artist"),
                "album": saved.get("album"),
                "candidate_id": saved.get("candidate_id"),
                "is_romaji": bool(saved.get("is_romaji"))})

    def fetch_lyrics_async(self):
        if not self.current: return
        song = dict(self.current)
        saved = self.lyric_choices.get(song["path"])
        if saved:
            # Pilihan manual dipakai apa adanya, tidak dicari ulang otomatis.
            self.sig.lyrics_done.emit(self._lyrics_from_state(saved))
            return
        def work():
            data = core.fetch_lyrics(song["artist"], song["title"], song["duration"])
            self.sig.lyrics_done.emit(data)
        threading.Thread(target=work, daemon=True).start()

    def on_lyrics(self, data):
        self.lyrics = data
        self.translated_lines = None
        if hasattr(self, "lyric_list"): self.render_lyrics()
        self.fetch_translation_async()

    # ---- pilih lirik manual ----
    def choose_lyrics(self, song):
        if not song:
            self.set_status("Putar lagu dulu untuk memilih lirik."); return
        dlg = QDialog(self); dlg.setWindowTitle("Pilih Lirik"); dlg.resize(640, 520)
        lay = QVBoxLayout(dlg)
        lay.addWidget(QLabel(f"Untuk: {song['title']} — {song['artist'] or 'Artis tidak diketahui'}"))
        form = QHBoxLayout()
        artist_in = QLineEdit(song.get("artist") or ""); artist_in.setPlaceholderText("Artis")
        title_in = QLineEdit(song.get("title") or ""); title_in.setPlaceholderText("Judul")
        btn_search = QPushButton("Cari Kandidat")
        form.addWidget(artist_in, 1); form.addWidget(title_in, 1); form.addWidget(btn_search)
        lay.addLayout(form)
        status = QLabel("Mencari kandidat lirik di LRCLIB…")
        status.setStyleSheet("color:#b3b3b3;font-size:12px;"); lay.addWidget(status)
        lst = QListWidget(); lay.addWidget(lst, 1)
        hint = QLabel("Klik dua kali kandidat untuk langsung memakai. "
                      "Pilihan disimpan untuk lagu ini dan tidak ditimpa pencarian otomatis.")
        hint.setWordWrap(True); hint.setStyleSheet("color:#b3b3b3;font-size:12px;")
        lay.addWidget(hint)
        row = QHBoxLayout()
        btn_apply = QPushButton("Pakai yang Dipilih")
        btn_clear = QPushButton("Kembali ke Otomatis")
        btn_clear.setEnabled(song["path"] in self.lyric_choices)
        btn_close = QPushButton("Tutup")
        row.addWidget(btn_apply); row.addWidget(btn_clear); row.addStretch(1); row.addWidget(btn_close)
        lay.addLayout(row)
        self._lyric_dialog = {"dlg": dlg, "song": dict(song), "list": lst,
                              "status": status, "candidates": []}

        def search():
            status.setText("Mencari kandidat lirik di LRCLIB…"); lst.clear()
            artist, title = artist_in.text().strip(), title_in.text().strip()
            def work():
                cands = core.lyric_candidates(artist, title, song.get("duration") or 0)
                self.sig.lyrics_candidates_done.emit(
                    {"path": song["path"], "candidates": cands})
            threading.Thread(target=work, daemon=True).start()
        btn_search.clicked.connect(search)
        title_in.returnPressed.connect(search); artist_in.returnPressed.connect(search)

        def apply_item(item):
            if item is None: return
            cand = item.data(Qt.UserRole)
            data = core.lyrics_from_candidate(
                cand, self._lyric_dialog["candidates"] if self._lyric_dialog else [])
            self.lyric_choices[song["path"]] = self._lyrics_to_state(data)
            self.persist()
            if self.current and self.current["path"] == song["path"]:
                self.lyrics = data
                self.show_page("lyrics")  # segarkan halaman + label pilihan manual
            self.set_status(f"Lirik dipilih: {cand['title']} — {cand['artist']}"
                            + (" [ROMAJI]" if cand.get("is_romaji") else ""))
            dlg.accept()
        btn_apply.clicked.connect(lambda: apply_item(lst.currentItem()))
        lst.itemDoubleClicked.connect(apply_item)

        def clear_choice():
            self.lyric_choices.pop(song["path"], None); self.persist()
            if self.current and self.current["path"] == song["path"]:
                self.lyrics = None; self.fetch_lyrics_async()
                self.show_page("lyrics")
            self.set_status("Pilihan lirik manual dihapus, kembali otomatis.")
            dlg.accept()
        btn_clear.clicked.connect(clear_choice)
        btn_close.clicked.connect(dlg.reject)
        search()
        dlg.exec()
        self._lyric_dialog = None

    def on_lyric_candidates(self, payload):
        ctx = self._lyric_dialog
        if not ctx or payload.get("path") != ctx["song"]["path"]:
            return
        cands = payload.get("candidates") or []
        ctx["candidates"] = cands
        lst = ctx["list"]; lst.clear()
        for c in cands:
            label = "[ROMAJI] " if c.get("is_romaji") else ""
            kind = "Sinkron" if c.get("synced") else "Tidak sinkron"
            dur = core.fmt_ms(c["duration"] * 1000) if c.get("duration") else "-:--"
            item = QListWidgetItem(
                f"{label}{c['title']} — {c['artist']}  |  {c['album'] or '-'}  |  {dur}  |  {kind}")
            item.setData(Qt.UserRole, c); lst.addItem(item)
        ctx["status"].setText(
            f"{len(cands)} kandidat ditemukan." if cands else
            "Tidak ada kandidat. Coba ubah judul/artis lalu Cari Kandidat lagi.")
        if cands: lst.setCurrentRow(0)

    def _lyric_manual_scroll(self):
        self._lyric_autoscroll_pause_until = time.monotonic() + 6.0

    def eventFilter(self, obj, event):
        try:
            from PySide6.QtCore import QEvent
            if hasattr(self, "lyric_list") and obj is self.lyric_list.viewport() \
                    and event.type() == QEvent.Wheel:
                self._lyric_manual_scroll()
        except Exception:
            pass
        return super().eventFilter(obj, event)

    def set_lyric_mode(self, mode):
        self.lyric_mode = mode; self.persist(); self.render_lyrics()

    def seek_to_lyric(self, item):
        """Klik satu baris lirik (asli/romaji+terjemahan satu item):
        lagu langsung mutar dari timestamp baris itu."""
        t = item.data(Qt.UserRole) if item is not None else None
        if t is None:
            return
        t = int(t)
        # batalkan crossfade yang sedang jalan agar seek tidak ditimpa player2
        if getattr(self, "_fading", False):
            self._fading = False
            try:
                self._fade_timer.stop(); self.player2.stop()
                self.audio.setVolume(self.volume.value()/100.0 if hasattr(self, "volume") else 0.8)
            except Exception:
                pass
        self._lyric_autoscroll_pause_until = time.monotonic() + 3.0
        self.lyric_list.setCurrentItem(item)
        self.lyric_list.scrollToItem(item, QListWidget.PositionAtCenter)
        if self.player.isSeekable():
            self.player.setPosition(t)
        else:
            self._pending_lyric_seek = t
        if self.player.playbackState() != QMediaPlayer.PlayingState:
            self.player.play()
        # verifikasi seek benar-benar mendarat; ulangi sekali bila backend mengabaikannya
        QTimer.singleShot(700, lambda tt=t: self._verify_lyric_seek(tt))

    def _verify_lyric_seek(self, t):
        try:
            if abs(self.player.position() - t) > 2500 and self.player.isSeekable():
                self.player.setPosition(t)
                if self.player.playbackState() != QMediaPlayer.PlayingState:
                    self.player.play()
        except Exception:
            pass

    def render_lyrics(self):
        if not hasattr(self, "lyric_list"): return
        self.lyric_list.clear()
        if not self.lyrics or not self.lyrics.get("synced"):
            self.lyric_list.addItem("Lirik sinkron tidak ditemukan untuk lagu ini.")
            if self.lyrics and self.lyrics.get("plain"):
                plain = self.lyrics["plain"]
                if self.lyric_mode == "romaji" and core.is_japanese(plain):
                    plain = "\n".join(core.to_romaji(x) for x in plain.splitlines())
                for line in plain.splitlines():
                    it = QListWidgetItem(line); it.setTextAlignment(Qt.AlignCenter)
                    self.lyric_list.addItem(it)
            return
        lines = self.lyrics["synced"]
        if self.lyric_mode == "romaji" and self.lyrics.get("romaji"):
            lines = self.lyrics["romaji"]
        # spacer agar baris pertama/terakhir bisa ke tengah
        for _ in range(6):
            it = QListWidgetItem(""); it.setData(Qt.UserRole, None); self.lyric_list.addItem(it)
        for i, (t, text) in enumerate(lines):
            label = text or "♪"
            if self.lyric_translation != "off" and self.translated_lines \
                    and i < len(self.translated_lines):
                tr = self.translated_lines[i][1]
                if tr and tr != text:
                    label = f"{label}\n{tr}"
            it = QListWidgetItem(label); it.setData(Qt.UserRole, t)
            it.setTextAlignment(Qt.AlignCenter); self.lyric_list.addItem(it)
        for _ in range(6):
            it = QListWidgetItem(""); it.setData(Qt.UserRole, None); self.lyric_list.addItem(it)

    def highlight_lyric(self, pos):
        if not hasattr(self, "lyric_list") or not self.lyrics or not self.lyrics.get("synced"):
            return
        lines = self.lyrics["romaji"] if (self.lyric_mode == "romaji" and self.lyrics.get("romaji")) \
            else self.lyrics["synced"]
        idx = core.active_line(lines, pos)
        if idx < 0: return
        if time.monotonic() < getattr(self, "_lyric_autoscroll_pause_until", 0):
            return  # user sedang scroll/baru klik baris jauh: jangan tarik kembali
        row = idx + 6
        if self.lyric_list.currentRow() != row:
            self.lyric_list.setCurrentRow(row)
            self.lyric_list.scrollToItem(self.lyric_list.item(row), QListWidget.PositionAtCenter)

    # ---------------- equalizer (render ffmpeg) ----------------
    def _eq_cache_path(self, song):
        gains = ",".join(str(int(g)) for g in self.eq_gains)
        try: mtime = int(Path(song["path"]).stat().st_mtime)
        except Exception: mtime = 0
        h = hashlib.sha1(f"{song['path']}|{mtime}|{gains}".encode()).hexdigest()[:16]
        d = APP_DIR / "eq-cache"; d.mkdir(exist_ok=True)
        return d / f"{h}.mp3"

    def playback_source(self, song):
        """File hasil render EQ bila ada & EQ aktif, selain itu file asli."""
        if core.eq_ffmpeg_filter(self.eq_gains):
            cached = self._eq_cache_path(song)
            if cached.exists() and cached.stat().st_size > 0:
                return str(cached)
        return song["path"]

    def apply_eq(self, gains, preset="Flat"):
        self.eq_gains = [int(g) for g in gains]; self.eq_preset = preset
        self.persist()
        if not core.eq_ffmpeg_filter(self.eq_gains):
            self.set_status("Equalizer Flat: memutar file asli.")
            if self.current:
                pos = self.player.position()
                self.player.setSource(QUrl.fromLocalFile(self.current["path"]))
                self.player.setPosition(pos); self.player.play()
            return
        self.set_status("Equalizer diterapkan, merender lagu ini…")
        if self.current: self.maybe_render_eq(self.current, force=True)

    def maybe_render_eq(self, song, force=False):
        filt = core.eq_ffmpeg_filter(self.eq_gains)
        if not filt or not song: return
        out = self._eq_cache_path(song)
        if out.exists() and out.stat().st_size > 0 and not force:
            return
        if str(out) in self._eq_rendering: return
        self._eq_rendering.add(str(out))
        def work():
            try:
                ffdir = find_ffmpeg_dir()
                exe = str(Path(ffdir) / ("ffmpeg.exe" if sys.platform.startswith("win") else "ffmpeg")) \
                    if ffdir else shutil.which("ffmpeg")
                if not exe: raise RuntimeError("ffmpeg tidak ditemukan")
                tmp = str(out) + ".tmp.mp3"
                subprocess.run([exe, "-y", "-v", "error", "-i", song["path"],
                                "-af", filt, "-codec:a", "libmp3lame", "-q:a", "2", tmp],
                               check=True, timeout=300)
                os.replace(tmp, out)
                self.sig.eq_done.emit({"path": song["path"], "rendered": str(out)})
            except Exception as e:
                self.sig.status.emit(f"Render equalizer gagal: {e}")
            finally:
                self._eq_rendering.discard(str(out))
        threading.Thread(target=work, daemon=True).start()

    def on_eq_done(self, payload):
        if self.current and self.current["path"] == payload["path"] \
                and core.eq_ffmpeg_filter(self.eq_gains):
            pos = self.player.position()
            was_playing = self.player.playbackState() == QMediaPlayer.PlayingState
            self.player.setSource(QUrl.fromLocalFile(payload["rendered"]))
            self.player.setPosition(pos)
            if was_playing: self.player.play()
            self.set_status("Equalizer aktif untuk lagu ini.")

    # ---------------- crossfade ----------------
    def _next_index(self):
        if not self.queue or self.repeat == 2: return None
        if self.shuffle and len(self.queue) > 1:
            return random.randrange(len(self.queue))
        nxt = self.qindex + 1
        if nxt >= len(self.queue):
            return 0 if self.repeat == 1 else None
        return nxt

    def _maybe_crossfade(self, pos):
        if self._fading or not self.crossfade_sec or not self.current: return
        dur = self.player.duration()
        if dur <= 0 or pos < 0: return
        remain = dur - pos
        if remain > self.crossfade_sec * 1000 or remain <= 0: return
        nxt = self._next_index()
        if nxt is None or nxt == self.qindex: return
        song = self.queue[nxt]
        self._fading = True
        self._fade_next = nxt
        self._fade_total = max(1, remain)
        self._fade_started = time.monotonic()
        self._user_volume = self.volume.value() / 100.0
        self.player2.setSource(QUrl.fromLocalFile(self.playback_source(song)))
        self.audio2.setVolume(0); self.player2.play()
        self.maybe_render_eq(song)
        self._fade_timer.start()

    def _fade_tick(self):
        elapsed = (time.monotonic() - self._fade_started) * 1000
        progress = elapsed / self._fade_total
        old_v, new_v = core.fade_volumes(progress)
        self.audio.setVolume(self._user_volume * old_v)
        self.audio2.setVolume(self._user_volume * new_v)
        if progress >= 1.0:
            nxt = self._fade_next
            self._stop_fade(restore=False)
            self.audio.setVolume(self._user_volume)
            self.play_index(nxt)
            # Samakan posisi dengan yang sudah terdengar dari player2.
            self.player.setPosition(int(self._fade_total))

    def _stop_fade(self, restore=True):
        self._fade_timer.stop()
        if self._fading:
            self.player2.stop()
            if restore and hasattr(self, "volume"):
                self.audio.setVolume(self.volume.value() / 100.0)
        self._fading = False

    # ---------------- mini player melayang ----------------
    def show_mini_player(self):
        if self._mini is None:
            mini = QWidget(None, Qt.WindowStaysOnTopHint | Qt.Tool)
            mini.setWindowTitle("Pure Music Player — Mini")
            mini.resize(340, 92)
            lay = QHBoxLayout(mini); lay.setContentsMargins(10, 8, 10, 8)
            self.mini_cover = QLabel("♪"); self.mini_cover.setFixedSize(56, 56)
            self.mini_cover.setAlignment(Qt.AlignCenter)
            info = QVBoxLayout()
            self.mini_title = QLabel("Belum ada lagu"); self.mini_title.setWordWrap(True)
            self.mini_artist = QLabel("")
            info.addWidget(self.mini_title); info.addWidget(self.mini_artist)
            self.mini_prev = QPushButton(""); self.mini_play = QPushButton("")
            self.mini_next = QPushButton(""); self.mini_close = QPushButton("")
            for b in (self.mini_prev, self.mini_play, self.mini_next, self.mini_close):
                b.setFixedSize(36, 36)
            self.mini_prev.clicked.connect(lambda: self.step(-1))
            self.mini_next.clicked.connect(lambda: self.step(1))
            self.mini_play.clicked.connect(self.toggle_play)
            self.mini_close.clicked.connect(mini.hide)
            lay.addWidget(self.mini_cover); lay.addLayout(info, 1)
            lay.addWidget(self.mini_prev); lay.addWidget(self.mini_play)
            lay.addWidget(self.mini_next); lay.addWidget(self.mini_close)
            self._mini = mini
        self._sync_mini()
        self._mini.show(); self._mini.raise_(); self._mini.activateWindow()

    def _sync_mini(self):
        if not getattr(self, "_mini", None): return
        if self.current:
            self.mini_title.setText(self.current["title"])
            self.mini_artist.setText(self.current["artist"] or "")
            pm = pixmap_from_bytes(self.current.get("cover"), 56)
            if pm: self.mini_cover.setPixmap(pm); self.mini_cover.setText("")
            else:
                self.mini_cover.setPixmap(QPixmap())
                self.mini_cover.setText((self.current["title"][:1] or "♪").upper())
        self._refresh_icons()

    # ---------------- sinkron playlist Android-PC ----------------
    def export_backup(self):
        path, _ = QFileDialog.getSaveFileName(
            self, "Ekspor Playlist & Favorit", "pure-music-backup.json",
            "JSON (*.json)")
        if not path: return
        accent_int = 0xFF000000 | int(self.accent.lstrip("#"), 16)
        data = core.make_backup(
            self.favorites, self.playlists,
            {"dark": self.dark, "accent": accent_int, "shuffle": self.shuffle,
             "repeat": self.repeat, "crossfadeSec": self.crossfade_sec,
             "lyricRomaji": self.lyric_mode == "romaji"},
            version=12, exported_at=int(time.time() * 1000))
        try:
            Path(path).write_text(json.dumps(data, indent=2, ensure_ascii=False),
                                  encoding="utf-8")
            self.show_toast(f"Cadangan tersimpan: {len(self.favorites)} favorit, "
                            f"{len(self.playlists)} playlist\n{path}")
        except Exception as e:
            QMessageBox.warning(self, "Ekspor", f"Gagal: {e}")

    def import_backup(self):
        path, _ = QFileDialog.getOpenFileName(
            self, "Impor Playlist & Favorit", "", "JSON (*.json);;Semua file (*)")
        if not path: return
        try:
            data = json.loads(Path(path).read_text(encoding="utf-8"))
            parsed = core.parse_backup(data)
        except Exception as e:
            QMessageBox.warning(self, "Impor", f"Gagal: {e}"); return
        box = QMessageBox(self)
        box.setWindowTitle("Impor cadangan")
        box.setText("Gabung dengan yang ada, atau ganti semua playlist & favorit "
                    "dengan isi file?")
        b_merge = box.addButton("Gabung", QMessageBox.AcceptRole)
        b_replace = box.addButton("Ganti semua", QMessageBox.DestructiveRole)
        box.addButton("Batal", QMessageBox.RejectRole)
        box.exec()
        if box.clickedButton() not in (b_merge, b_replace): return
        replace = box.clickedButton() is b_replace
        self.favorites, self.playlists, stats = core.merge_backup(
            self.favorites, self.playlists, data, replace=replace)
        st = parsed.get("settings") or {}
        if "dark" in st: self.dark = bool(st["dark"])
        if isinstance(st.get("accent"), int):
            self.accent = f"#{st['accent'] & 0xFFFFFF:06x}"
        if "crossfadeSec" in st:
            self.crossfade_sec = int(st["crossfadeSec"] or 0)
        self.persist(); self.apply_theme()
        self.show_toast(f"Impor selesai: {stats['fav_added']} favorit baru, "
                        f"{stats['playlists']} playlist dari file")
        self.show_page(self.current_page)

    # ---------------- terjemahan lirik ----------------
    def set_lyric_translation(self, target):
        self.lyric_translation = target; self.persist()
        self.translated_lines = None
        self.render_lyrics()
        self.fetch_translation_async()

    def fetch_translation_async(self):
        if self.lyric_translation == "off" or not self.lyrics \
                or not self.lyrics.get("synced") or not self.current:
            return
        # Terjemahan selalu dari lirik asli; tampilan: atas Asli/Romaji
        # sesuai mode, bawahnya terjemahan pilihan user.
        lines = self.lyrics["synced"]
        target, path = self.lyric_translation, self.current["path"]
        cache = self.translation_cache
        def work():
            out, ok, total = core.translate_lines_with_status(lines, target, cache)
            self.sig.translation_done.emit(
                {"path": path, "target": target, "lines": out,
                 "ok": ok, "total": total})
        threading.Thread(target=work, daemon=True).start()

    def on_translation(self, payload):
        if not self.current or payload["path"] != self.current["path"]: return
        if payload["target"] != self.lyric_translation: return
        self.translated_lines = payload["lines"]
        self.persist()  # simpan cache terjemahan
        self.render_lyrics()
        ok, total = payload.get("ok", 0), payload.get("total", 0)
        if total and ok == 0:
            msg = ("Terjemahan lirik gagal: penyedia terjemahan tidak "
                   "merespons. Periksa koneksi internet, lalu pilih ulang "
                   "terjemahannya.")
            self.set_status(msg); self.show_toast(msg)
        elif total and ok < total:
            self.set_status(f"Terjemahan lirik: {ok} dari {total} baris "
                            "berhasil, sisanya tampil asli.")
        elif total:
            self.set_status(f"Terjemahan lirik aktif ({ok} baris).")


def main():
    if sys.platform.startswith("win"):
        try:
            import ctypes
            ctypes.windll.shell32.SetCurrentProcessExplicitAppUserModelID("PureMusic.Player")
        except Exception:
            pass
    app = QApplication(sys.argv)
    app.setApplicationName("Pure Music Player")
    _icon = app_icon()
    if not _icon.isNull(): app.setWindowIcon(_icon)
    win = MainWindow()
    if not _icon.isNull(): win.setWindowIcon(_icon)
    win.show()
    if sys.platform.startswith("win"):
        # Tombol media global via RegisterHotKey (VK_MEDIA_*). Judul lagu
        # tampil di taskbar/thumbnail lewat window title yang diperbarui
        # setiap lagu berganti. SMTC (panel media Windows) dicoba opsional
        # bila paket winsdk terpasang; tanpa itu media keys tetap jalan.
        try:
            import ctypes
            from PySide6.QtCore import QAbstractNativeEventFilter
            VK = {0xB3: win.toggle_play, 0xB0: lambda: win.step(1),
                  0xB1: lambda: win.step(-1), 0xB2: win.player.pause}
            hwnd = int(win.winId())
            for i, vk in enumerate(VK, start=1):
                ctypes.windll.user32.RegisterHotKey(hwnd, i, 0, vk)
            class _MediaKeys(QAbstractNativeEventFilter):
                def nativeEventFilter(self, event_type, message):
                    try:
                        msg = ctypes.cast(int(message), ctypes.POINTER(
                            ctypes.c_void_p * 4)).contents
                        if int(msg[1]) == 0x0312:  # WM_HOTKEY
                            fn = list(VK.values())[int(msg[2]) - 1]
                            fn(); return True, 0
                    except Exception:
                        pass
                    return False, 0
            win._media_keys = _MediaKeys()
            app.installNativeEventFilter(win._media_keys)
        except Exception:
            pass
        try:
            import winsdk  # noqa: F401  (opsional, untuk SMTC di masa depan)
            win.set_status("Kontrol media Windows aktif (media keys + winsdk).")
        except Exception:
            win.set_status("Kontrol media Windows aktif lewat tombol media keyboard.")
    sys.exit(app.exec())

if __name__ == "__main__":
    main()
