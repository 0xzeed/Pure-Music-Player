"""Logika murni Pure Music Player PC (tanpa GUI) — bisa diuji terpisah."""
import re, json, urllib.request, urllib.parse

# ---------- judul ----------
JUNK = re.compile(r"[\(\[][^\)\]]*(official|video|audio|lyric|hd|4k|mv|visualizer|remaster)[^\)\]]*[\)\]]", re.I)
def clean_title(t):
    t = re.sub(r"\.(mp3|m4a|flac|ogg|wav)$", "", t or "", flags=re.I)
    t = JUNK.sub("", t)
    t = re.sub(r"^\s*\d{1,2}[\.\-\)]\s*", "", t)
    t = t.replace("- Topic", "").strip(" -|")
    return re.sub(r"\s+", " ", t).strip()

def split_artist_title(t):
    t = clean_title(t)
    for sep in (" - ", " – ", " — ", " | "):
        if sep in t:
            a, b = t.split(sep, 1)
            return a.strip(), b.strip()
    return "", t

# ---------- lirik sinkron ----------
def parse_lrc(text):
    out = []
    for line in (text or "").splitlines():
        times = re.findall(r"\[(\d+):(\d+(?:\.\d+)?)\]", line)
        if not times: continue
        lyric = re.sub(r"\[[^\]]*\]", "", line).strip()
        for m, s in times:
            out.append((int(m) * 60000 + int(float(s) * 1000), lyric))
    return sorted(out)

def active_line(lines, pos_ms):
    idx = -1
    for i, (t, _) in enumerate(lines):
        if t <= pos_ms: idx = i
        else: break
    return idx

# ---------- romaji ----------
KANA = {}
_rows = [("あいうえお","a i u e o"),("かきくけこ","ka ki ku ke ko"),("さしすせそこ","sa shi su se so"),
("たちつてと","ta chi tsu te to"),("なにぬねの","na ni nu ne no"),("はひふへほ","ha hi fu he ho"),
("まみむめも","ma mi mu me mo"),("やゆよ","ya yu yo"),("らりるれろ","ra ri ru re ro"),
("わをん","wa wo n"),("がぎぐげご","ga gi gu ge go"),("ざじずぜぞ","za ji zu ze zo"),
("だぢづでど","da ji zu de do"),("ばびぶべぼ","ba bi bu be bo"),("ぱぴぷぺぽ","pa pi pu pe po")]
for kana, roma in _rows:
    for k, r in zip(kana, roma.split()): KANA[k] = r
for k, r in zip("ぁぃぅぇぉゃゅょ", "a i u e o ya yu yo".split()): KANA[k] = r
COMBO = {"きゃ":"kya","きゅ":"kyu","きょ":"kyo","しゃ":"sha","しゅ":"shu","しょ":"sho","ちゃ":"cha","ちゅ":"chu","ちょ":"cho",
"にゃ":"nya","にゅ":"nyu","にょ":"nyo","ひゃ":"hya","ひゅ":"hyu","ひょ":"hyo","みゃ":"mya","みゅ":"myu","みょ":"myo",
"りゃ":"rya","りゅ":"ryu","りょ":"ryo","ぎゃ":"gya","ぎゅ":"gyu","ぎょ":"gyo","じゃ":"ja","じゅ":"ju","じょ":"jo",
"ぢゃ":"ja","ぢゅ":"ju","ぢょ":"jo","びゃ":"bya","びゅ":"byu","びょ":"byo","ぴゃ":"pya","ぴゅ":"pyu","ぴょ":"pyo",
"ふぁ":"fa","ふぃ":"fi","ふぇ":"fe","ふぉ":"fo","てぃ":"ti","でぃ":"di","とぅ":"tu","どぅ":"du","うぃ":"wi","うぇ":"we","うぉ":"wo"}
KANJI = {"明日":"ashita","今日":"kyou","昨日":"kinou","世界":"sekai","未来":"mirai","過去":"kako","言葉":"kotoba",
"気持ち":"kimochi","大丈夫":"daijoubu","思い出":"omoide","二人":"futari","夜空":"yozora","一緒":"issho","終わり":"owari",
"夜":"yoru","空":"sora","心":"kokoro","愛":"ai","夢":"yume","君":"kimi","私":"watashi","僕":"boku","涙":"namida",
"光":"hikari","歌":"uta","声":"koe","手":"te","目":"me","日":"hi","月":"tsuki","星":"hoshi","花":"hana","雨":"ame",
"風":"kaze","海":"umi","時":"toki","今":"ima","道":"michi","人":"hito","君":"kimi","恋":"koi","朝":"asa","夕":"yuu",
"春":"haru","夏":"natsu","秋":"aki","冬":"fuyu","雪":"yuki","雲":"kumo","太陽":"taiyou","地球":"chikyuu","永遠":"eien",
"約束":"yakusoku","笑顔":"egao","希望":"kibou","自由":"jiyuu","真実":"shinjitsu","運命":"unmei","奇跡":"kiseki",
"広がる":"hirogaru","溶けて":"tokete","聞こえる":"kikoeru","歩いて":"aruite","続く":"tsuzuku","沈む":"shizumu","溢れて":"afurete"}
PARTICLES = {"は":"wa","が":"ga","を":"wo","に":"ni","の":"no","へ":"he","と":"to","も":"mo","で":"de","か":"ka","ね":"ne","よ":"yo"}

def _kata_to_hira(s):
    return "".join(chr(ord(c) - 0x60) if "ァ" <= c <= "ヶ" else c for c in s)

def to_romaji(text):
    s = _kata_to_hira(text or "")
    out, i, total_kanji, done_kanji = [], 0, 0, 0
    keys = sorted(KANJI, key=len, reverse=True)
    while i < len(s):
        matched = False
        for k in keys:
            if s.startswith(k, i):
                out.append(" " + KANJI[k] + " "); i += len(k); matched = True
                total_kanji += sum(1 for c in k if "\u4e00" <= c <= "\u9fff")
                done_kanji += sum(1 for c in k if "\u4e00" <= c <= "\u9fff")
                break
        if matched: continue
        c = s[i]
        if "\u4e00" <= c <= "\u9fff":
            total_kanji += 1; out.append(c); i += 1; continue
        two = s[i:i+2]
        if two in COMBO:
            out.append(COMBO[two]); i += 2; continue
        if c == "っ" and i + 1 < len(s):
            nxt = COMBO.get(s[i+1:i+3]) or KANA.get(s[i+1], "")
            if nxt: out.append(nxt[0])
            i += 1; continue
        if c == "ー":
            if out and out[-1] and out[-1][-1] in "aiueo": out.append(out[-1][-1])
            i += 1; continue
        if c in PARTICLES and (i == 0 or s[i-1] not in KANA):
            out.append(" " + PARTICLES[c] + " "); i += 1; continue
        out.append(KANA.get(c, c)); i += 1
    r = re.sub(r"\s+", " ", "".join(out)).strip()
    return r[:1].upper() + r[1:] if r else r

def is_japanese(text):
    return bool(re.search(r"[\u3040-\u30ff\u4e00-\u9fff]", text or ""))

# ---------- HTTP JSON ----------
def http_json(url, timeout=15):
    req = urllib.request.Request(url, headers={"User-Agent": "PureMusicPlayer-PC/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return json.loads(r.read().decode("utf-8", "replace"))

def fetch_lyrics(artist, title, duration_s=0):
    """LRCLIB: kembalikan dict {synced:[(ms,teks)], plain, romaji_synced} atau None."""
    q = urllib.parse.urlencode({"track_name": title, "artist_name": artist})
    try: results = http_json("https://lrclib.net/api/search?" + q)
    except Exception:
        try: results = http_json("https://lrclib.net/api/search?" + urllib.parse.urlencode({"q": f"{artist} {title}"}))
        except Exception: return None
    if not results: return None
    def score(r):
        s = 0
        if r.get("syncedLyrics"): s += 5
        if duration_s and r.get("duration"): s -= abs(r["duration"] - duration_s) / 10.0
        if artist and artist.lower() in (r.get("artistName") or "").lower(): s += 3
        return s
    results.sort(key=score, reverse=True)
    best = results[0]
    synced = parse_lrc(best.get("syncedLyrics") or "")
    romaji = None
    if synced and is_japanese(" ".join(t for _, t in synced[:5])):
        for r in results:
            txt = r.get("syncedLyrics") or ""
            if txt and not is_japanese(txt) and re.search(r"\b(no|ni|wa|ga|wo|kimi|yoru|sora)\b", txt.lower()):
                romaji = parse_lrc(txt); break
        if not romaji:
            romaji = [(t, to_romaji(x)) for t, x in synced]
    return {"synced": synced, "plain": best.get("plainLyrics") or "", "romaji": romaji,
            "title": best.get("trackName"), "artist": best.get("artistName")}

def metadata_candidates(artist, title, duration_s=0):
    """Kandidat iTunes + Deezer, terurut skor."""
    cands = []
    term = urllib.parse.quote(f"{artist} {title}".strip())
    try:
        for r in http_json(f"https://itunes.apple.com/search?term={term}&media=music&limit=10").get("results", []):
            cands.append({"title": r.get("trackName",""), "artist": r.get("artistName",""),
                "album": r.get("collectionName",""), "year": (r.get("releaseDate") or "")[:4],
                "genre": r.get("primaryGenreName",""), "track": r.get("trackNumber"),
                "duration": (r.get("trackTimeMillis") or 0)//1000,
                "cover": (r.get("artworkUrl100") or "").replace("100x100", "600x600"), "source": "iTunes"})
    except Exception: pass
    try:
        for r in http_json(f"https://api.deezer.com/search?q={term}&limit=10").get("data", []):
            cands.append({"title": r.get("title",""), "artist": (r.get("artist") or {}).get("name",""),
                "album": (r.get("album") or {}).get("title",""), "year": "", "genre": "", "track": None,
                "duration": r.get("duration") or 0,
                "cover": (r.get("album") or {}).get("cover_xl") or (r.get("album") or {}).get("cover_big",""),
                "source": "Deezer"})
    except Exception: pass
    def score(c):
        s = 0
        if artist and artist.lower() in c["artist"].lower(): s += 4
        if title and title.lower() in c["title"].lower(): s += 4
        if duration_s and c["duration"]: s -= abs(c["duration"] - duration_s) / 8.0
        return s
    cands.sort(key=score, reverse=True)
    seen, out = set(), []
    for c in cands:
        k = (c["title"].lower(), c["artist"].lower(), c["album"].lower())
        if k not in seen: seen.add(k); out.append(c)
    return out

def fmt_ms(ms):
    s = max(0, int(ms // 1000)); return f"{s//60}:{s%60:02d}"
