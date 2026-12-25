package com.puremusic.player;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Cache lirik offline: satu file JSON per lagu di
 * filesDir/lyrics-cache/, supaya lirik yang pernah diambil dari
 * jaringan tetap bisa ditampilkan tanpa koneksi.
 *
 * Nama file adalah hash SHA-256 (hex) dari kunci
 * "judul|artis|durasi" dengan judul/artis di-trim dan di-lowercase,
 * dan durasi dibulatkan ke kelipatan 5 detik terdekat (dalam detik).
 * Pembulatan durasi membuat perbedaan kecil antar sumber metadata
 * (mis. 213,4 dtk vs 214,1 dtk) tetap mengenai cache yang sama.
 *
 * Isi file JSON:
 *   {
 *     "original": [[waktuMs, "teks"], ...],
 *     "romaji":   [[waktuMs, "teks"], ...] atau null,
 *     "japanese": true/false,
 *     "romajiFromLrclib": true/false,
 *     "savedAt": epochMillis
 *   }
 *
 * Semua metode menelan exception: cache yang hilang/rusak tidak
 * pernah boleh mengganggu pemutaran, cukup dianggap tidak ada.
 */
public class LyricsCache {

    private static final String DIR_NAME = "lyrics-cache";
    private static final String EXT = ".json";

    /** Folder cache, dibuat bila belum ada; null bila gagal. */
    private static File dir(Context ctx) {
        try {
            if (ctx == null) return null;
            File d = new File(ctx.getFilesDir(), DIR_NAME);
            if (!d.exists()) d.mkdirs();
            return d.isDirectory() ? d : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Normalisasi satu bagian kunci: null -> "", trim, lowercase. */
    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    /** Durasi dibulatkan ke kelipatan 5 detik terdekat (dalam detik). */
    private static long roundedDurationSec(long durationMs) {
        if (durationMs <= 0) return 0;
        return Math.round(durationMs / 5000.0) * 5L;
    }

    /** File cache untuk lagu ini; null bila hash gagal dihitung. */
    private static File fileFor(Context ctx, String title, String artist, long durationMs) {
        try {
            File d = dir(ctx);
            if (d == null) return null;
            String key = norm(title) + "|" + norm(artist) + "|" + roundedDurationSec(durationMs);
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) hex.append(String.format(Locale.ROOT, "%02x", b));
            return new File(d, hex.toString() + EXT);
        } catch (Exception e) {
            return null;
        }
    }

    /** List baris -> JSONArray [[waktu, teks], ...]; null tetap null. */
    private static JSONArray linesToJson(List<Lyrics.Line> lines) throws Exception {
        if (lines == null) return null;
        JSONArray arr = new JSONArray();
        for (Lyrics.Line line : lines) {
            if (line == null) continue;
            JSONArray pair = new JSONArray();
            pair.put(line.time);
            pair.put(line.text == null ? "" : line.text);
            arr.put(pair);
        }
        return arr;
    }

    /**
     * JSONArray [[waktu, teks], ...] -> list baris.
     * Mengembalikan null bila nilai JSON-nya null/tidak ada, supaya
     * romaji yang memang tidak ada tetap null (bukan list kosong).
     * Entri yang rusak dilewati; struktur yang sama sekali salah
     * melempar exception agar pemanggil menganggap cache rusak.
     */
    private static List<Lyrics.Line> linesFromJson(JSONObject root, String name) throws Exception {
        if (root.isNull(name)) return null;
        JSONArray arr = root.getJSONArray(name);
        List<Lyrics.Line> lines = new ArrayList<>(arr.length());
        for (int i = 0; i < arr.length(); i++) {
            JSONArray pair = arr.optJSONArray(i);
            if (pair == null || pair.length() < 2) continue;
            lines.add(new Lyrics.Line(pair.optLong(0, -1), pair.optString(1, "")));
        }
        return lines;
    }

    /**
     * Ambil lirik dari cache. Mengembalikan null bila belum pernah
     * disimpan, file hilang, atau isinya rusak/kosong.
     */
    public static synchronized Lyrics.Bundle load(Context ctx, String title, String artist, long durationMs) {
        try {
            File f = fileFor(ctx, title, artist, durationMs);
            if (f == null || !f.isFile() || f.length() == 0) return null;

            byte[] data = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) {
                int off = 0;
                while (off < data.length) {
                    int n = in.read(data, off, data.length - off);
                    if (n < 0) break;
                    off += n;
                }
                if (off == 0) return null;
            }

            JSONObject root = new JSONObject(new String(data, StandardCharsets.UTF_8));
            Lyrics.Bundle b = new Lyrics.Bundle();
            b.original = linesFromJson(root, "original");
            if (b.original == null || b.original.isEmpty()) return null;
            b.romaji = linesFromJson(root, "romaji");
            b.japanese = root.optBoolean("japanese", false);
            b.romajiFromLrclib = root.optBoolean("romajiFromLrclib", false);
            b.manualChoice = root.optBoolean("manualChoice", false);
            b.romajiPercent = root.optInt("romajiPercent", -1);
            // v14: cache lama romajinya hanya konversi kana (kanji asli);
            // konversi ulang lokal dengan kamus kanji tanpa jaringan
            if (b.japanese && !b.romajiFromLrclib && root.optInt("version", 1) < 2) {
                b.romaji = Lyrics.toRomajiLines(b.original);
                b.romajiPercent = Lyrics.kanjiCoverage(b.original);
            }
            return Lyrics.sanitize(b); // v15: romaji Inggris lama dibersihkan
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Simpan lirik ke cache secara atomik: tulis ke file sementara
     * di folder yang sama, lalu rename menimpa file tujuan, supaya
     * file cache tidak pernah terlihat setengah tertulis bila aplikasi
     * mati di tengah penulisan. Bundle null/kosong tidak disimpan.
     */
    public static synchronized void save(Context ctx, String title, String artist, long durationMs, Lyrics.Bundle b) {
        File tmp = null;
        try {
            if (b == null || b.original == null || b.original.isEmpty()) return;
            File f = fileFor(ctx, title, artist, durationMs);
            if (f == null) return;

            JSONObject root = new JSONObject();
            root.put("original", linesToJson(b.original));
            JSONArray romaji = linesToJson(b.romaji);
            root.put("romaji", romaji == null ? JSONObject.NULL : romaji);
            root.put("japanese", b.japanese);
            root.put("romajiFromLrclib", b.romajiFromLrclib);
            root.put("manualChoice", b.manualChoice);
            root.put("romajiPercent", b.romajiPercent);
            root.put("version", 2);
            root.put("savedAt", System.currentTimeMillis());

            tmp = new File(f.getParentFile(), f.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(root.toString().getBytes(StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
            }
            if (!tmp.renameTo(f)) {
                // Sebagian filesystem menolak rename menimpa file lama.
                if (f.exists()) f.delete();
                if (!tmp.renameTo(f)) tmp.delete();
            }
        } catch (Exception e) {
            try {
                if (tmp != null && tmp.exists()) tmp.delete();
            } catch (Exception ignored) {
            }
        }
    }

    /** Buang cache satu lagu (metadata berubah / lirik lama salah). */
    public static synchronized void delete(Context ctx, String title, String artist, long durationMs) {
        try {
            File f = fileFor(ctx, title, artist, durationMs);
            if (f != null && f.exists()) f.delete();
        } catch (Exception ignored) {
        }
    }

    /** Jumlah lagu yang liriknya tersimpan di cache. */
    public static synchronized int count(Context ctx) {
        try {
            File d = dir(ctx);
            if (d == null) return 0;
            File[] files = d.listFiles((dir, name) -> name.endsWith(EXT));
            return files == null ? 0 : files.length;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Hapus seluruh isi cache lirik. */
    public static synchronized void clear(Context ctx) {
        try {
            File d = dir(ctx);
            if (d == null) return;
            File[] files = d.listFiles();
            if (files == null) return;
            for (File f : files) {
                try {
                    if (f.isFile()) f.delete();
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** Terjemahan cache per gaya ("id-santai"/"id"/"en") di file yang sama. */
    public static synchronized java.util.List<String> loadTranslation(Context ctx,String title,String artist,long durationMs,String style){
        try{File f=fileFor(ctx,title,artist,durationMs);if(f==null||!f.isFile())return null;
            JSONObject root=new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8));
            JSONObject tr=root.optJSONObject("translations");if(tr==null)return null;
            JSONArray a=tr.optJSONArray(style);if(a==null)return null;
            java.util.List<String> out=new java.util.ArrayList<>();
            for(int i=0;i<a.length();i++)out.add(a.optString(i,""));
            return out;
        }catch(Exception e){return null;}
    }
    public static synchronized void saveTranslation(Context ctx,String title,String artist,long durationMs,String style,java.util.List<String> lines){
        try{File f=fileFor(ctx,title,artist,durationMs);if(f==null||!f.isFile())return;
            JSONObject root=new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8));
            JSONObject tr=root.optJSONObject("translations");if(tr==null)tr=new JSONObject();
            JSONArray a=new JSONArray();for(String x:lines)a.put(x==null?"":x);
            tr.put(style,a);root.put("translations",tr);
            File tmp=new File(f.getParentFile(),f.getName()+".tmp");
            try(FileOutputStream out=new FileOutputStream(tmp)){out.write(root.toString().getBytes(StandardCharsets.UTF_8));}
            if(!tmp.renameTo(f)){f.delete();tmp.renameTo(f);}
        }catch(Exception ignored){}
    }
}
