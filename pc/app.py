#!/usr/bin/env python3
"""Pure Music Player — versi PC (Windows/Linux/macOS), PySide6.
UI: sidebar kiri, browse kartu cover, player bar bawah (gaya aplikasi musik desktop).
Jalankan: python app.py   |   Build exe: lihat README.md / build_exe.bat
"""
import os, sys, json, random, shutil, threading
from pathlib import Path

from PySide6.QtCore import Qt, QUrl, QTimer, QSize, Signal, QObject
<<<<<<< HEAD
from PySide6.QtGui import QPixmap, QImage, QShortcut, QKeySequence, QAction, QDesktopServices, QIcon
=======
from PySide6.QtGui import QPixmap, QImage, QShortcut, QKeySequence, QAction
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
from PySide6.QtMultimedia import QMediaPlayer, QAudioOutput
from PySide6.QtWidgets import (QApplication, QMainWindow, QWidget, QVBoxLayout, QHBoxLayout,
    QListWidget, QListWidgetItem, QLabel, QPushButton, QLineEdit, QSlider, QStackedWidget,
    QScrollArea, QFrame, QMenu, QMessageBox, QFileDialog, QInputDialog, QComboBox,
<<<<<<< HEAD
    QDialog, QCheckBox, QGridLayout, QProgressBar, QSizePolicy)
=======
    QDialog, QCheckBox, QGridLayout)
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf

import core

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

def embed_metadata(path, cand):
    """Tanam metadata+cover ke MP3 (mutagen ID3)."""
    import urllib.request
    from mutagen.mp3 import MP3
    from mutagen.id3 import ID3, TIT2, TPE1, TALB, TDRC, TCON, TRCK, APIC
    audio = MP3(str(path))
    if audio.tags is None: audio.add_tags()
    tags = audio.tags
    tags.setall("TIT2", [TIT2(encoding=3, text=cand["title"])])
    tags.setall("TPE1", [TPE1(encoding=3, text=cand["artist"])])
    if cand.get("album"): tags.setall("TALB", [TALB(encoding=3, text=cand["album"])])
    if cand.get("year"): tags.setall("TDRC", [TDRC(encoding=3, text=str(cand["year"]))])
    if cand.get("genre"): tags.setall("TCON", [TCON(encoding=3, text=cand["genre"])])
    if cand.get("track"): tags.setall("TRCK", [TRCK(encoding=3, text=str(cand["track"]))])
    if cand.get("cover"):
        try:
            req = urllib.request.Request(cand["cover"], headers={"User-Agent": "PureMusicPlayer-PC/1.0"})
            data = urllib.request.urlopen(req, timeout=20).read()
            tags.setall("APIC", [APIC(encoding=3, mime="image/jpeg", type=3, desc="Cover", data=data)])
        except Exception: pass
    audio.save()

class Signals(QObject):
    search_done = Signal(list)
<<<<<<< HEAD
    download_done = Signal(object)     # {key, path, msg, ok}
    download_progress = Signal(object) # {key, title, percent, status, speed, eta}
    lyrics_done = Signal(object)
    lyrics_candidates_done = Signal(object)  # {path, candidates}
=======
    download_done = Signal(str, str)   # path, pesan
    lyrics_done = Signal(object)
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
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
<<<<<<< HEAD
        # Pilihan lirik manual per path lagu: tidak ditimpa pencarian otomatis.
        self.lyric_choices = self.state.get("lyric_choices", {})
        self._lyric_dialog = None
        self.download_dir = Path(self.state.get("download_dir") or DOWNLOAD_DIR)
        self.downloads = {}        # key -> {title,status,percent,path,error,cancel}
        self.current_page = "home"
        self._showing_page = False
        self._toast = None
=======
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        self.sleep_timer = QTimer(self); self.sleep_timer.setSingleShot(True)
        self.sleep_timer.timeout.connect(lambda: (self.player.pause(), self.set_status("Sleep timer: musik berhenti.")))
        self.sig = Signals()
        self.sig.search_done.connect(self.show_search_results)
        self.sig.download_done.connect(self.on_download_done)
<<<<<<< HEAD
        self.sig.download_progress.connect(self.on_download_progress)
        self.sig.lyrics_done.connect(self.on_lyrics)
        self.sig.lyrics_candidates_done.connect(self.on_lyric_candidates)
=======
        self.sig.lyrics_done.connect(self.on_lyrics)
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        self.sig.status.connect(self.set_status)

        self.player = QMediaPlayer(self)
        self.audio = QAudioOutput(self); self.audio.setVolume(0.8)
        self.player.setAudioOutput(self.audio)
        self.player.positionChanged.connect(self.on_position)
        self.player.durationChanged.connect(self.on_duration)
        self.player.mediaStatusChanged.connect(self.on_media_status)
        self.player.playbackStateChanged.connect(self.on_play_state)

        self.build_ui()
        self.apply_theme()
        self.scan_library()
        self.show_page("home")

    # ---------------- UI ----------------
    def build_ui(self):
        root = QWidget(); self.setCentralWidget(root)
        outer = QVBoxLayout(root); outer.setContentsMargins(0, 0, 0, 0); outer.setSpacing(0)
        body = QHBoxLayout(); body.setSpacing(0)

        # Sidebar
        side = QWidget(); side.setFixedWidth(230); side.setObjectName("sidebar")
        sl = QVBoxLayout(side); sl.setContentsMargins(16, 18, 16, 18)
        logo = QLabel("♪ Pure Music Player"); logo.setObjectName("logo"); sl.addWidget(logo)
        sl.addSpacing(14)
        self.nav = QListWidget(); self.nav.setObjectName("nav")
        self.nav_items = [("⌂  Home", "home"), ("⌕  Search", "search"), ("▦  Library", "library"),
                          ("☰  Playlists", "playlists"), ("♥  Favorites", "favorites"),
                          ("♪  Local Tracks", "local"), ("⬇  Downloads", "downloads"),
                          ("≡  Queue", "queue"), ("♫  Lyrics", "lyrics"), ("⚙  Settings", "settings")]
        for label, _ in self.nav_items: self.nav.addItem(label)
        self.nav.currentRowChanged.connect(lambda r: self.show_page(self.nav_items[r][1]) if r >= 0 else None)
        sl.addWidget(self.nav, 1)
        self.status_label = QLabel(""); self.status_label.setWordWrap(True)
        self.status_label.setStyleSheet("color:#b3b3b3;font-size:11px;")
        sl.addWidget(self.status_label)
        body.addWidget(side)

<<<<<<< HEAD
        # Area kanan: halaman bertumpuk. Ukuran vertikal diabaikan agar
        # konten halaman yang tinggi tidak mendorong player bar keluar layar.
        self.pages = QStackedWidget()
        self.pages.setSizePolicy(QSizePolicy.Expanding, QSizePolicy.Ignored)
        self.pages.setMinimumHeight(0)
=======
        # Area kanan: halaman bertumpuk
        self.pages = QStackedWidget()
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        self.page_widgets = {}
        for name in ("home", "search", "library", "playlists", "favorites", "local",
                     "downloads", "queue", "lyrics", "settings"):
            w = QWidget(); w.setLayout(QVBoxLayout()); w.layout().setContentsMargins(28, 22, 28, 22)
<<<<<<< HEAD
            w.setSizePolicy(QSizePolicy.Expanding, QSizePolicy.Ignored)
            w.setMinimumHeight(0)
            self.page_widgets[name] = w; self.pages.addWidget(w)
        body.addWidget(self.pages, 1)
        outer.addLayout(body, 1)
        self.player_bar = self.build_player_bar()
        outer.addWidget(self.player_bar, 0)  # selalu tampil di semua halaman
=======
            self.page_widgets[name] = w; self.pages.addWidget(w)
        body.addWidget(self.pages, 1)
        outer.addLayout(body, 1)
        outer.addWidget(self.build_player_bar())
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf

        # Shortcut keyboard: spasi play/pause, panah kiri/kanan prev/next (saat tidak mengetik)
        QShortcut(QKeySequence("Space"), self, activated=self.toggle_play)
        QShortcut(QKeySequence("Right"), self, activated=lambda: self.step(1))
        QShortcut(QKeySequence("Left"), self, activated=lambda: self.step(-1))

    def build_player_bar(self):
        bar = QWidget(); bar.setFixedHeight(92); bar.setObjectName("playerbar")
        lay = QHBoxLayout(bar); lay.setContentsMargins(16, 8, 16, 8)
        self.bar_cover = QLabel("♪"); self.bar_cover.setFixedSize(56, 56)
        self.bar_cover.setAlignment(Qt.AlignCenter)
        self.bar_cover.setStyleSheet(f"background:{self.accent};border-radius:6px;color:white;font-size:24px;")
        info = QVBoxLayout()
        self.bar_title = QLabel("Belum ada lagu"); self.bar_title.setStyleSheet("color:white;font-weight:bold;")
        self.bar_artist = QLabel(""); self.bar_artist.setStyleSheet("color:#b3b3b3;font-size:12px;")
        info.addWidget(self.bar_title); info.addWidget(self.bar_artist)
        self.btn_fav = QPushButton("♡"); self.btn_fav.setFixedSize(36, 36)
        self.btn_fav.clicked.connect(self.toggle_favorite_current)
        lay.addWidget(self.bar_cover); lay.addLayout(info); lay.addWidget(self.btn_fav)
        lay.addStretch(1)

        center = QVBoxLayout()
        controls = QHBoxLayout(); controls.setAlignment(Qt.AlignCenter)
        self.btn_shuffle = QPushButton("⇄"); self.btn_prev = QPushButton("⏮")
        self.btn_play = QPushButton("▶"); self.btn_next = QPushButton("⏭"); self.btn_repeat = QPushButton("↻")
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
        for t in (self.time_now, self.time_total): t.setStyleSheet("color:#b3b3b3;font-size:11px;")
        self.seek = QSlider(Qt.Horizontal); self.seek.setRange(0, 0)
        self.seek.sliderMoved.connect(lambda v: self.time_now.setText(core.fmt_ms(v)))
        self.seek.sliderReleased.connect(lambda: self.player.setPosition(self.seek.value()))
        seek_row.addWidget(self.time_now); seek_row.addWidget(self.seek, 1); seek_row.addWidget(self.time_total)
        center.addLayout(controls); center.addLayout(seek_row)
        lay.addLayout(center, 2)
        lay.addStretch(1)

        self.btn_lyrics = QPushButton("♫"); self.btn_lyrics.setFixedSize(36, 36); self.btn_lyrics.setObjectName("ctrl")
        self.btn_lyrics.clicked.connect(lambda: self.show_page("lyrics"))
        self.volume = QSlider(Qt.Horizontal); self.volume.setRange(0, 100); self.volume.setValue(80)
        self.volume.setFixedWidth(110)
        self.volume.valueChanged.connect(lambda v: self.audio.setVolume(v / 100.0))
        lay.addWidget(self.btn_lyrics); lay.addWidget(QLabel("🔊")); lay.addWidget(self.volume)
        return bar

    def apply_theme(self):
        bg = "#121212" if self.dark else "#ffffff"
        side = "#000000" if self.dark else "#f2f2f2"
        text = "white" if self.dark else "#111111"
        self.setStyleSheet(f"""
            QMainWindow, QWidget {{ background:{bg}; color:{text}; font-family:'Segoe UI',sans-serif; }}
            #sidebar {{ background:{side}; }}
            #logo {{ color:{text}; font-size:17px; font-weight:bold; }}
            #nav {{ background:transparent; border:none; font-size:14px; }}
            #nav::item {{ padding:9px 10px; border-radius:6px; color:#b3b3b3; }}
            #nav::item:selected {{ background:{self.accent}; color:white; font-weight:bold; }}
            #nav::item:hover {{ color:{text}; }}
            #playerbar {{ background:#181818; border-top:1px solid #282828; }}
            #ctrl {{ background:transparent; border:none; color:#b3b3b3; font-size:17px; }}
            #ctrl:hover {{ color:white; }}
            #playbtn {{ background:white; color:black; border:none; border-radius:24px; font-size:19px; }}
            QPushButton {{ background:#282828; color:white; border:none; border-radius:18px; padding:8px 16px; }}
            QPushButton:hover {{ background:#3a3a3a; }}
            QLineEdit {{ background:#242424; color:white; border:1px solid #3a3a3a; border-radius:20px; padding:10px 16px; font-size:14px; }}
            QListWidget {{ background:transparent; border:none; font-size:14px; }}
            QListWidget::item {{ padding:8px 10px; border-radius:6px; }}
            QListWidget::item:selected {{ background:#2a2a2a; color:{self.accent}; }}
            QListWidget::item:hover {{ background:#1f1f1f; }}
            QSlider::groove:horizontal {{ height:4px; background:#4d4d4d; border-radius:2px; }}
            QSlider::sub-page:horizontal {{ background:{self.accent}; border-radius:2px; }}
            QSlider::handle:horizontal {{ width:12px; height:12px; margin:-4px 0; background:white; border-radius:6px; }}
            QScrollArea {{ border:none; background:transparent; }}
            QComboBox {{ background:#282828; color:white; border-radius:8px; padding:6px 10px; }}
        """)

    def set_status(self, msg): self.status_label.setText(msg)

<<<<<<< HEAD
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

=======
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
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
            s = QLabel(sub); s.setStyleSheet("color:#b3b3b3;"); lay.addWidget(s)
        lay.addSpacing(10)

<<<<<<< HEAD
    def song_list_widget(self, songs, show_path=False):
=======
    def song_list_widget(self, songs):
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        lst = QListWidget()
        for s in songs:
            fav = "♥ " if s["path"] in self.favorites else ""
            dur = core.fmt_ms(s["duration"] * 1000) if s.get("duration") else ""
<<<<<<< HEAD
            text = f"{fav}{s['title']}   —   {s['artist'] or 'Tidak diketahui'}    {dur}"
            if show_path: text += f"\n📁 {s['path']}"
            item = QListWidgetItem(text)
            item.setToolTip(s["path"])
=======
            item = QListWidgetItem(f"{fav}{s['title']}   —   {s['artist'] or 'Tidak diketahui'}    {dur}")
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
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
<<<<<<< HEAD
        if self._showing_page: return
        self._showing_page = True
        try:
            self.current_page = name
            for i, (_, key) in enumerate(self.nav_items):
                if key == name:
                    self.nav.blockSignals(True); self.nav.setCurrentRow(i)
                    self.nav.blockSignals(False)
            self.pages.setCurrentWidget(self.page_widgets[name])
            getattr(self, "page_" + name)()
            self.player_bar.show()  # jaga-jaga: bar tidak pernah disembunyikan
        finally:
            self._showing_page = False

    def page_home(self):
        outer = self.clear_page("home")
        scroll = QScrollArea(); scroll.setWidgetResizable(True)
        scroll.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        inner = QWidget(); lay = QVBoxLayout(inner)
        scroll.setWidget(inner); outer.addWidget(scroll, 1)
=======
        for i, (_, key) in enumerate(self.nav_items):
            if key == name: self.nav.setCurrentRow(i)
        self.pages.setCurrentWidget(self.page_widgets[name])
        getattr(self, "page_" + name)()

    def page_home(self):
        lay = self.clear_page("home")
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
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
<<<<<<< HEAD
        hint = QLabel(f"Klik dua kali hasil untuk download ke {self.download_dir}. "
                      "Progress-nya terlihat di halaman Downloads.")
=======
        hint = QLabel("Klik dua kali hasil untuk download. Hasil download masuk ke Downloads & Library.")
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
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
<<<<<<< HEAD
        self.heading(lay, "Downloads", f"Folder tujuan: {self.download_dir}")
        row = QHBoxLayout()
        b_open = QPushButton("📂 Buka Folder Download"); b_open.clicked.connect(self.open_download_folder)
        b_change = QPushButton("Ganti Folder…"); b_change.clicked.connect(self.change_download_folder)
        row.addWidget(b_open); row.addWidget(b_change); row.addStretch(1); lay.addLayout(row)
        active = [d for d in self.downloads.values() if d["status"] in ("menunggu", "mengunduh", "memproses")]
        if active:
            lay.addWidget(QLabel("Sedang diunduh:"))
            for d in active:
                r = QHBoxLayout()
                label = QLabel(f"⬇ {d['title']} — {d['status']} {d['percent']}%"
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
            if d.get("path"): txt += f"\n📁 {d['path']}"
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
=======
        self.heading(lay, "Downloads", str(DOWNLOAD_DIR))
        songs = [s for s in self.songs if str(DOWNLOAD_DIR) in s["path"]]
        if not songs: lay.addWidget(QLabel("Belum ada hasil download. Cari lagu di Search."))
        lay.addWidget(self.song_list_widget(songs), 1)
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf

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
        play = QPushButton("▶ Putar Semua")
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
            mark = "▶ " if i == self.qindex else "   "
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
<<<<<<< HEAD
        row.addWidget(self.btn_lyric_asli); row.addWidget(self.btn_lyric_romaji)
        self.btn_choose_lyrics = QPushButton("Lirik salah? Pilih lirik")
        self.btn_choose_lyrics.setEnabled(self.current is not None)
        self.btn_choose_lyrics.clicked.connect(
            lambda: self.choose_lyrics(self.current) if self.current
            else self.set_status("Putar lagu dulu untuk memilih lirik."))
        row.addWidget(self.btn_choose_lyrics); row.addStretch(1)
        lay.addLayout(row)
        if self.current and self.current["path"] in self.lyric_choices:
            ch = self.lyric_choices[self.current["path"]]
            info = QLabel(f"Lirik pilihan manual: {ch.get('title') or ''} — "
                           f"{ch.get('artist') or ''}"
                           + ("  [ROMAJI]" if ch.get("is_romaji") else ""))
            info.setStyleSheet("color:#b3b3b3;font-size:12px;"); lay.addWidget(info)
=======
        row.addWidget(self.btn_lyric_asli); row.addWidget(self.btn_lyric_romaji); row.addStretch(1)
        lay.addLayout(row)
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        self.lyric_list = QListWidget()
        self.lyric_list.setStyleSheet("QListWidget{font-size:19px;} QListWidget::item{padding:10px;color:#8a8a8a;}"
                                      f"QListWidget::item:selected{{color:white;font-weight:bold;background:transparent;}}")
        self.lyric_list.itemClicked.connect(
            lambda it: self.player.setPosition(it.data(Qt.UserRole)) if it.data(Qt.UserRole) is not None else None)
        lay.addWidget(self.lyric_list, 1)
        self.render_lyrics()

    def page_settings(self):
        lay = self.clear_page("settings")
        self.heading(lay, "Settings")
        def row(label, widget):
            r = QHBoxLayout(); r.addWidget(QLabel(label)); r.addStretch(1); r.addWidget(widget); lay.addLayout(r)
        accent = QComboBox(); accent.addItems(list(ACCENTS.keys()))
        accent.setCurrentText(next((k for k, v in ACCENTS.items() if v == self.accent), "Hijau"))
        accent.currentTextChanged.connect(lambda k: (setattr(self, "accent", ACCENTS[k]),
                                                     self.apply_theme(), self.persist()))
        row("Warna aksen", accent)
        dark = QCheckBox("Tema gelap"); dark.setChecked(self.dark)
        dark.toggled.connect(lambda v: (setattr(self, "dark", v), self.apply_theme(), self.persist()))
        row("Tampilan", dark)
        quality = QComboBox(); quality.addItems(["Hemat (±96 kbps)", "Standar (±192 kbps)", "Tertinggi"])
        quality.setCurrentText(self.state.get("quality", "Tertinggi"))
        quality.currentTextChanged.connect(lambda v: (self.state.update(quality=v), self.persist()))
        row("Kualitas download", quality)
        sleep = QComboBox(); sleep.addItems(["Mati", "15 menit", "30 menit", "60 menit"])
        sleep.currentTextChanged.connect(self.set_sleep)
        row("Sleep timer", sleep)
        folder_btn = QPushButton("Tambah Folder Musik"); folder_btn.clicked.connect(self.add_folder)
        row("Folder library", folder_btn)
<<<<<<< HEAD
        dl_label = QLabel(str(self.download_dir)); dl_label.setWordWrap(True)
        dl_label.setStyleSheet("color:#b3b3b3;font-size:12px;")
        row("Folder download", dl_label)
        dl_row = QHBoxLayout()
        b_open = QPushButton("📂 Buka Folder Download"); b_open.clicked.connect(self.open_download_folder)
        b_change = QPushButton("Ganti Folder Download…"); b_change.clicked.connect(self.change_download_folder)
        dl_row.addWidget(b_open); dl_row.addWidget(b_change); dl_row.addStretch(1)
        lay.addLayout(dl_row)
=======
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        meta_btn = QPushButton("Lengkapi Metadata Lagu Ini"); meta_btn.clicked.connect(
            lambda: self.choose_metadata(self.current) if self.current else self.set_status("Putar lagu dulu."))
        row("Metadata & cover", meta_btn)
        lay.addWidget(QLabel("Equalizer: belum tersedia di versi PC (QMediaPlayer tidak menyediakan EQ). "
                             "Gunakan equalizer sistem Windows bila perlu."))
        lay.addStretch(1)

    # ---------------- library ----------------
    def scan_library(self):
        found = {}
<<<<<<< HEAD
        for folder in self.folders + [str(self.download_dir)]:
=======
        for folder in self.folders + [str(DOWNLOAD_DIR)]:
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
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
<<<<<<< HEAD
                          lyric_mode=self.lyric_mode,
                          lyric_choices=self.lyric_choices,
                          download_dir=str(self.download_dir))
=======
                          lyric_mode=self.lyric_mode)
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        save_state(self.state)

    # ---------------- pemutaran ----------------
    def play_from(self, songs, index):
        if not songs: return
        self.queue = list(songs); self.play_index(index)

    def play_index(self, index):
        if not (0 <= index < len(self.queue)): return
        self.qindex = index; self.current = self.queue[index]
        self.player.setSource(QUrl.fromLocalFile(self.current["path"]))
        self.player.play()
        self.bar_title.setText(self.current["title"])
        self.bar_artist.setText(self.current["artist"] or "Artis tidak diketahui")
        pm = pixmap_from_bytes(self.current.get("cover"), 56)
        if pm: self.bar_cover.setPixmap(pm); self.bar_cover.setText("")
        else:
            self.bar_cover.setPixmap(QPixmap()); self.bar_cover.setText((self.current["title"][:1] or "♪").upper())
        self.btn_fav.setText("♥" if self.current["path"] in self.favorites else "♡")
        self.setWindowTitle(f"{self.current['title']} — Pure Music Player")
        self.lyrics = None; self.fetch_lyrics_async()

    def toggle_play(self):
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
        self.btn_shuffle.setStyleSheet(f"color:{self.accent};" if self.shuffle else "")
        self.set_status("Shuffle " + ("nyala." if self.shuffle else "mati."))

    def cycle_repeat(self):
        self.repeat = (self.repeat + 1) % 3
        self.btn_repeat.setText(["↻", "↻", "↻¹"][self.repeat])
        self.btn_repeat.setStyleSheet(f"color:{self.accent};" if self.repeat else "")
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

    def on_duration(self, dur):
        self.seek.setRange(0, dur); self.time_total.setText(core.fmt_ms(dur))

    def on_play_state(self, state):
        self.btn_play.setText("⏸" if state == QMediaPlayer.PlayingState else "▶")

    def on_media_status(self, status):
        if status == QMediaPlayer.EndOfMedia:
            if self.repeat == 2: self.play_index(self.qindex)
            else: self.step(1)

    def toggle_favorite_current(self):
        if self.current: self.toggle_favorite(self.current)

    def toggle_favorite(self, song):
        p = song["path"]
        self.favorites.discard(p) if p in self.favorites else self.favorites.add(p)
        self.persist()
        if self.current and self.current["path"] == p:
            self.btn_fav.setText("♥" if p in self.favorites else "♡")

    def new_playlist(self):
        name, ok = QInputDialog.getText(self, "Playlist Baru", "Nama playlist:")
        if ok and name.strip():
            self.playlists.setdefault(name.strip(), []); self.persist(); self.show_page("playlists")

    def song_menu(self, song, pos):
        menu = QMenu(self)
        menu.addAction("▶ Putar", lambda: self.play_from(self.songs, self.songs.index(song))
                       if song in self.songs else self.play_from([song], 0))
        menu.addAction("Putar Berikutnya", lambda: self.queue.insert(self.qindex + 1, song))
        menu.addAction("Tambah ke Antrian", lambda: self.queue.append(song))
        menu.addAction("♥ Favorit" if song["path"] not in self.favorites else "Hapus dari Favorit",
                       lambda: self.toggle_favorite(song))
        sub = menu.addMenu("Tambah ke Playlist")
        for name in self.playlists:
            sub.addAction(name, lambda n=name: self.add_to_playlist(n, song))
        sub.addAction("+ Playlist Baru…", lambda: self.new_playlist_with(song))
<<<<<<< HEAD
        menu.addAction("Pilih Lirik…", lambda: self.choose_lyrics(song))
=======
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        menu.addAction("Pilih Metadata…", lambda: self.choose_metadata(song))
        menu.addAction("Lengkapi Metadata Otomatis", lambda: self.auto_metadata(song))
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
                opts = {"quiet": True, "no_warnings": True, "extract_flat": True, "skip_download": True}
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

<<<<<<< HEAD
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
        self.set_status(f"⬇ Mengunduh {d['title']}… {d['percent']}%"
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
                    item.setText(f"⬇ {d['percent']}%  {base}")
                elif d["status"] == "selesai":
                    item.setText(f"✅ Terdownload  {base}")
                elif d["status"] in ("gagal", "dibatalkan"):
                    item.setText(f"❌ {d['status']}  {base}")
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
        self.set_status(f"⬇ Mengunduh {result['title']}… 0% → {dest}")
        self.show_toast(f"⬇ Mengunduh {result['title']}\nke {dest}\n"
                        "Progress di halaman Downloads.")
        self._mark_search_item(self.downloads[key])
=======
    def download(self, result):
        DOWNLOAD_DIR.mkdir(parents=True, exist_ok=True)
        quality = self.state.get("quality", "Tertinggi")
        abr = {"Hemat (±96 kbps)": "96", "Standar (±192 kbps)": "192"}.get(quality, "0")
        self.set_status(f"Mengunduh {result['title']}…")
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        def work():
            try:
                import yt_dlp
                opts = {"format": "bestaudio/best", "quiet": True, "no_warnings": True,
<<<<<<< HEAD
                        "outtmpl": str(dest / "%(title)s.%(ext)s"),
                        "progress_hooks": [self._progress_hook(key, result["title"])],
=======
                        "outtmpl": str(DOWNLOAD_DIR / "%(title)s.%(ext)s"),
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
                        "postprocessors": [{"key": "FFmpegExtractAudio", "preferredcodec": "mp3",
                                            "preferredquality": abr},
                                           {"key": "FFmpegMetadata"}, {"key": "EmbedThumbnail"}],
                        "writethumbnail": True}
                ffmpeg_dir = find_ffmpeg_dir()
                if ffmpeg_dir:
                    opts["ffmpeg_location"] = ffmpeg_dir
                with yt_dlp.YoutubeDL(opts) as ydl:
                    info = ydl.extract_info(result["url"], download=True)
                    path = Path(ydl.prepare_filename(info)).with_suffix(".mp3")
<<<<<<< HEAD
                if self.downloads.get(key, {}).get("cancel"):
                    raise Exception("Dibatalkan pengguna")
=======
                # metadata resmi iTunes/Deezer menimpa thumbnail YouTube bila ketemu
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
                try:
                    artist, title = core.split_artist_title(result["title"])
                    cands = core.metadata_candidates(artist or result["uploader"], title,
                                                     result.get("duration") or 0)
                    if cands and path.exists(): embed_metadata(path, cands[0])
                except Exception: pass
<<<<<<< HEAD
                self.sig.download_done.emit({"key": key, "path": str(path), "ok": True,
                    "msg": f"✅ Selesai download: {path.name}\n📁 {path}"})
            except Exception as e:
                cancelled = "Dibatalkan pengguna" in str(e)
                hint = "" if cancelled or find_ffmpeg_dir() else \
                    " ffmpeg tidak ditemukan: jalankan fetch_ffmpeg.py (atau build_exe.bat) dulu."
                self.sig.download_done.emit({"key": key, "path": "", "ok": False,
                    "cancelled": cancelled,
                    "msg": (f"Download dibatalkan: {result['title']}" if cancelled
                            else f"❌ Download gagal: {result['title']} — {e}.{hint}")})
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
=======
                self.sig.download_done.emit(str(path), f"Selesai: {path.name}")
            except Exception as e:
                hint = "" if find_ffmpeg_dir() else \
                    " ffmpeg tidak ditemukan: jalankan fetch_ffmpeg.py (atau build_exe.bat) dulu."
                self.sig.download_done.emit("", f"Download gagal: {e}.{hint}")
        threading.Thread(target=work, daemon=True).start()

    def on_download_done(self, path, msg):
        self.set_status(msg); self.scan_library()
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf

    # ---------------- metadata manual ----------------
    def auto_metadata(self, song):
        self.set_status("Mencari metadata…")
        def work():
            cands = core.metadata_candidates(song["artist"], song["title"], song["duration"])
            if cands:
                try:
                    embed_metadata(song["path"], cands[0])
                    self.sig.status.emit(f"Metadata dilengkapi: {cands[0]['title']} — {cands[0]['artist']}")
                except Exception as e: self.sig.status.emit(f"Gagal menanam metadata: {e}")
            else: self.sig.status.emit("Metadata tidak ditemukan.")
<<<<<<< HEAD
            self.sig.status.emit(self.status_label.text())
=======
            self.sig.download_done.emit("", self.status_label.text())
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        threading.Thread(target=work, daemon=True).start()

    def choose_metadata(self, song):
        if not song: return
        self.set_status("Mencari kandidat metadata…")
        def work():
            cands = core.metadata_candidates(song["artist"], song["title"], song["duration"])
            self.sig.status.emit(f"{len(cands)} kandidat metadata.")
            QTimer.singleShot(0, lambda: self.metadata_dialog(song, cands))
        threading.Thread(target=work, daemon=True).start()

    def metadata_dialog(self, song, cands):
        dlg = QDialog(self); dlg.setWindowTitle("Pilih Metadata"); dlg.resize(560, 460)
        lay = QVBoxLayout(dlg)
        lay.addWidget(QLabel(f"Untuk: {song['title']} — {song['artist']}"))
        lst = QListWidget()
        for c in cands:
            item = QListWidgetItem(f"{c['title']} — {c['artist']}  |  {c['album']} ({c['year']})  "
                                   f"{core.fmt_ms(c['duration']*1000)}  [{c['source']}]")
            item.setData(Qt.UserRole, c); lst.addItem(item)
        lay.addWidget(lst)
        btn = QPushButton("Pakai yang Dipilih")
        def apply():
            item = lst.currentItem()
            if not item: return
            try:
                embed_metadata(song["path"], item.data(Qt.UserRole))
<<<<<<< HEAD
                self.lyric_choices.pop(song["path"], None); self.persist()
=======
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
                self.set_status("Metadata diterapkan. Lirik dicari ulang.")
                self.scan_library()
                if self.current and self.current["path"] == song["path"]:
                    self.current = read_tags(song["path"]); self.fetch_lyrics_async()
            except Exception as e:
                QMessageBox.warning(self, "Metadata", f"Gagal: {e}")
            dlg.accept()
        btn.clicked.connect(apply); lay.addWidget(btn)
        dlg.exec()

    # ---------------- lirik ----------------
<<<<<<< HEAD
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
        return {"synced": [(int(t), x) for t, x in saved.get("synced") or []],
                "plain": saved.get("plain") or "",
                "romaji": [(int(t), x) for t, x in saved["romaji"]]
                          if saved.get("romaji") else None,
                "title": saved.get("title"), "artist": saved.get("artist"),
                "album": saved.get("album"),
                "candidate_id": saved.get("candidate_id"),
                "is_romaji": bool(saved.get("is_romaji"))}

    def fetch_lyrics_async(self):
        if not self.current: return
        song = dict(self.current)
        saved = self.lyric_choices.get(song["path"])
        if saved:
            # Pilihan manual dipakai apa adanya, tidak dicari ulang otomatis.
            self.sig.lyrics_done.emit(self._lyrics_from_state(saved))
            return
=======
    def fetch_lyrics_async(self):
        if not self.current: return
        song = dict(self.current)
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
        def work():
            data = core.fetch_lyrics(song["artist"], song["title"], song["duration"])
            self.sig.lyrics_done.emit(data)
        threading.Thread(target=work, daemon=True).start()

    def on_lyrics(self, data):
        self.lyrics = data
        if hasattr(self, "lyric_list"): self.render_lyrics()

<<<<<<< HEAD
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

=======
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
    def set_lyric_mode(self, mode):
        self.lyric_mode = mode; self.persist(); self.render_lyrics()

    def render_lyrics(self):
        if not hasattr(self, "lyric_list"): return
        self.lyric_list.clear()
        if not self.lyrics or not self.lyrics.get("synced"):
            self.lyric_list.addItem("Lirik sinkron tidak ditemukan untuk lagu ini.")
            if self.lyrics and self.lyrics.get("plain"):
<<<<<<< HEAD
                plain = self.lyrics["plain"]
                if self.lyric_mode == "romaji" and core.is_japanese(plain):
                    plain = "\n".join(core.to_romaji(x) for x in plain.splitlines())
                for line in plain.splitlines():
                    it = QListWidgetItem(line); it.setTextAlignment(Qt.AlignCenter)
                    self.lyric_list.addItem(it)
=======
                for line in self.lyrics["plain"].splitlines():
                    self.lyric_list.addItem(line)
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
            return
        lines = self.lyrics["synced"]
        if self.lyric_mode == "romaji" and self.lyrics.get("romaji"):
            lines = self.lyrics["romaji"]
        # spacer agar baris pertama/terakhir bisa ke tengah
        for _ in range(6):
            it = QListWidgetItem(""); it.setData(Qt.UserRole, None); self.lyric_list.addItem(it)
        for t, text in lines:
            it = QListWidgetItem(text or "♪"); it.setData(Qt.UserRole, t)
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
        row = idx + 6
        if self.lyric_list.currentRow() != row:
            self.lyric_list.setCurrentRow(row)
            self.lyric_list.scrollToItem(self.lyric_list.item(row), QListWidget.PositionAtCenter)

def main():
    app = QApplication(sys.argv)
<<<<<<< HEAD
    _icon = os.path.join(os.path.dirname(os.path.abspath(__file__)), "icon.ico")
    if not os.path.exists(_icon):
        _icon = os.path.join(getattr(sys, "_MEIPASS", ""), "icon.ico")
    if os.path.exists(_icon):
        app.setWindowIcon(QIcon(_icon))
    if sys.platform.startswith("win"):
        try:
            import ctypes
            ctypes.windll.shell32.SetCurrentProcessExplicitAppUserModelID("PureMusic.Player")
        except Exception:
            pass
=======
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
    app.setApplicationName("Pure Music Player")
    win = MainWindow(); win.show()
    sys.exit(app.exec())

if __name__ == "__main__":
    main()
