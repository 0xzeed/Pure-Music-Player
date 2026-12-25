package com.puremusic.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Normalisasi volume antar-lagu berbasis RMS sederhana.
 *
 * Cara kerja: lagu dianalisis sekali (lihat {@link #analyze}), gain linear
 * hasilnya disimpan di cache, lalu pemanggil menerapkannya lewat
 * MediaPlayer.setVolume(gain, gain) setiap lagu itu diputar.
 *
 * KETERBATASAN PENTING (jujur): MediaPlayer.setVolume maksimum 1.0, jadi
 * modul ini hanya bisa MENURUNKAN lagu yang terlalu keras ke arah target.
 * Lagu yang pelan TIDAK bisa di-boost di atas 1.0 lewat setVolume, sehingga
 * gain untuk lagu pelan mentok di 1.0 (tidak berubah). Hasil akhirnya:
 * lagu keras jadi lebih pelan mendekati target, lagu pelan tetap pelan.
 * Boost sungguhan butuh LoudnessEnhancer/AudioEffect atau pemutaran PCM
 * sendiri (AudioTrack), yang sengaja tidak dilakukan di sini.
 *
 * Ini RMS sederhana dari sampel segmen, bukan LUFS/ReplayGain: tidak ada
 * pembobotan frekuensi (K-weighting) dan tidak ada analisis puncak/true-peak.
 * Cukup untuk meratakan volume kasar antar-lagu, bukan standar broadcast.
 */
public final class Loudness {

    private static final String TAG = "Loudness";

    /** Nama SharedPreferences cache; key = Song.uri, value = gain linear float. */
    private static final String PREFS = "loudness";

    /** Target RMS dalam dBFS. Lagu di atas ini diturunkan, di bawah ini mentok gain 1. */
    private static final double TARGET_RMS_DBFS = -14.0;

    /** Batas koreksi gain dalam dB sebelum dikonversi ke linear. */
    private static final double MIN_GAIN_DB = -12.0;
    private static final double MAX_GAIN_DB = 6.0;

    /** Titik sampel sebagai fraksi durasi, dan panjang tiap segmen (mikrodetik). */
    private static final double[] SEGMENT_FRACTIONS = {0.10, 0.35, 0.60, 0.85};
    private static final long SEGMENT_LENGTH_US = 4_000_000L; // ±4 detik per segmen

    /** Di bawah durasi ini cukup satu segmen dari awal (maks 16 detik). */
    private static final long SHORT_TRACK_US = 20_000_000L;
    private static final long SHORT_SEGMENT_US = 16_000_000L;

    /** Batas keras total sampel yang dihitung (semua channel), agar lagu
     *  sample-rate tinggi / durasi panjang tidak di-decode berlebihan.
     *  4 segmen x 4 dtk x 48 kHz x 2 channel ≈ 1,54 juta sampel. */
    private static final long MAX_SAMPLES = 2_000_000L;

    /** Batas waktu analisis; lewat dari ini pakai sampel yang sudah terkumpul
     *  (kalau cukup) supaya analyze() tidak menggantung selamanya. */
    private static final long TIMEOUT_NS = 45_000_000_000L; // 45 detik

    /** Toleransi buffer hasil seek yang mendarat sedikit sebelum titik sampel. */
    private static final long SEEK_TOLERANCE_US = 2_000_000L;

    /** Serialisasi analisis: satu codec dalam satu waktu, hemat sumber daya
     *  dan menghindari dua thread menganalisis lagu yang sama bersamaan. */
    private static final Object LOCK = new Object();

    private Loudness() {
    }

    /**
     * Ambil gain linear (0..1) dari cache untuk lagu ini.
     * Return -1 bila belum pernah dianalisis (atau nilai cache tidak valid).
     * Aman dipanggil dari thread mana pun, termasuk UI thread (hanya baca prefs).
     */
    public static float cachedGain(Context ctx, Song s) {
        if (ctx == null || s == null || s.uri == null || s.uri.isEmpty()) return -1f;
        try {
            SharedPreferences prefs =
                    ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (!prefs.contains(s.uri)) return -1f;
            float gain = prefs.getFloat(s.uri, -1f);
            // Validasi: gain hasil analisis selalu dalam (0, 1].
            if (Float.isNaN(gain) || Float.isInfinite(gain) || gain <= 0f || gain > 1f) return -1f;
            return gain;
        } catch (Exception e) {
            // Mis. ClassCastException bila isi prefs rusak/bertipe lain.
            Log.w(TAG, "cachedGain gagal: " + e);
            return -1f;
        }
    }

    /**
     * Analisis loudness lagu dan simpan gain-nya ke cache.
     *
     * BLOCKING: decode audio sungguhan, jadi WAJIB dipanggil dari background
     * thread, jangan dari UI thread. Bila lagu sudah ada di cache, langsung
     * return nilai cache tanpa decode ulang.
     *
     * Efisiensi: tidak men-decode seluruh lagu. Untuk lagu > 20 detik diambil
     * 4 segmen ±4 detik pada posisi 10%/35%/60%/85% durasi lewat
     * extractor.seekTo, jadi lagu 10 menit pun hanya di-decode ±16 detik.
     *
     * Return gain linear (0..1), atau -1 bila gagal (file rusak, tidak ada
     * track audio, codec tidak tersedia, sampel terlalu sedikit, dsb).
     * Kegagalan tidak ditulis ke cache, jadi boleh dicoba lagi nanti.
     */
    public static float analyze(Context ctx, Song s) {
        if (ctx == null || s == null || s.uri == null || s.uri.isEmpty()) return -1f;
        synchronized (LOCK) {
            float cached = cachedGain(ctx, s);
            if (cached > 0f) return cached;
            return analyzeLocked(ctx.getApplicationContext(), s);
        }
    }

    /** Penampung jumlah kuadrat sampel ternormalisasi + jumlah sampel. */
    private static final class Accumulator {
        double sumSquares;
        long count;
    }

    private static float analyzeLocked(Context ctx, Song s) {
        MediaExtractor extractor = null;
        MediaCodec codec = null;
        boolean codecStarted = false;
        try {
            extractor = new MediaExtractor();
            if (s.uri.contains("://")) {
                // content:// (MediaStore) atau file://
                extractor.setDataSource(ctx, Uri.parse(s.uri), null);
            } else {
                // Path file biasa, mis. /storage/emulated/0/Music/lagu.mp3
                extractor.setDataSource(s.uri);
            }

            // Cari track audio pertama.
            int trackIndex = -1;
            MediaFormat format = null;
            String mime = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) {
                    trackIndex = i;
                    format = f;
                    mime = m;
                    break;
                }
            }
            if (trackIndex < 0 || format == null) {
                Log.w(TAG, "Tidak ada track audio: " + s.uri);
                return -1f;
            }
            extractor.selectTrack(trackIndex);

            // Durasi: utamakan metadata container, fallback Song.duration (ms).
            long durationUs = 0L;
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                durationUs = format.getLong(MediaFormat.KEY_DURATION);
            }
            if (durationUs <= 0L && s.duration > 0L) {
                durationUs = s.duration * 1000L;
            }

            // Info format awal; nanti diperbarui dari output format codec
            // (channel/sample-rate/encoding final ada di sana).
            int channels = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                    ? Math.max(1, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) : 2;
            int sampleRate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                    ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            int pcmEncoding = pcmEncodingOf(format);

            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(format, null, null, 0);
            codec.start();
            codecStarted = true;

            // Rencana segmen: [titik mulai us, titik akhir us] per segmen.
            long[][] segments;
            if (durationUs > SHORT_TRACK_US) {
                segments = new long[SEGMENT_FRACTIONS.length][2];
                for (int i = 0; i < SEGMENT_FRACTIONS.length; i++) {
                    long start = (long) (durationUs * SEGMENT_FRACTIONS[i]);
                    // Jangan sampai segmen terakhir melewati akhir lagu.
                    start = Math.min(start, durationUs - SEGMENT_LENGTH_US);
                    start = Math.max(0L, start);
                    segments[i][0] = start;
                    segments[i][1] = start + SEGMENT_LENGTH_US;
                }
            } else {
                // Lagu pendek atau durasi tidak diketahui: satu segmen dari
                // awal, maks 16 detik. (Kalau durasi sebenarnya panjang tapi
                // metadata kosong, sampel hanya dari awal lagu — keterbatasan
                // yang diterima; intro sangat pelan bisa menggeser hasil.)
                long length = durationUs > 0L
                        ? Math.min(durationUs, SHORT_SEGMENT_US) : SHORT_SEGMENT_US;
                segments = new long[][]{{0L, length}};
            }

            Accumulator acc = new Accumulator();
            long deadlineNs = System.nanoTime() + TIMEOUT_NS;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

            for (long[] segment : segments) {
                if (acc.count >= MAX_SAMPLES) break;
                if (System.nanoTime() > deadlineNs) break;
                long startUs = segment[0];
                long endUs = segment[1];

                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                codec.flush(); // buang sisa data segmen sebelumnya

                boolean inputDone = false;
                boolean outputDone = false;
                int idleRounds = 0;

                while (!outputDone) {
                    if (System.nanoTime() > deadlineNs) break;

                    // --- Suplai input terkompresi ke codec ---
                    if (!inputDone) {
                        int inIndex = codec.dequeueInputBuffer(10_000);
                        if (inIndex >= 0) {
                            ByteBuffer in = codec.getInputBuffer(inIndex);
                            long sampleTimeUs = extractor.getSampleTime();
                            if (in == null || sampleTimeUs < 0L || sampleTimeUs > endUs) {
                                // EOF atau sudah melewati akhir segmen: tutup
                                // aliran segmen ini dengan penanda EOS.
                                codec.queueInputBuffer(inIndex, 0, 0, endUs,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                in.clear();
                                int size = extractor.readSampleData(in, 0);
                                if (size < 0) {
                                    codec.queueInputBuffer(inIndex, 0, 0, endUs,
                                            MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                    inputDone = true;
                                } else {
                                    codec.queueInputBuffer(inIndex, 0, size, sampleTimeUs, 0);
                                    extractor.advance();
                                }
                            }
                        }
                    }

                    // --- Ambil output PCM hasil decode ---
                    int outIndex = codec.dequeueOutputBuffer(info, 10_000);
                    if (outIndex >= 0) {
                        idleRounds = 0;
                        boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                        boolean codecConfig =
                                (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                        // Hanya hitung buffer di dalam jendela segmen
                        // (dengan toleransi untuk hasil seek yang mendarat
                        // sedikit lebih awal dari titik sampel).
                        if (!codecConfig && info.size > 0
                                && info.presentationTimeUs >= startUs - SEEK_TOLERANCE_US
                                && info.presentationTimeUs <= endUs) {
                            ByteBuffer out = codec.getOutputBuffer(outIndex);
                            if (out != null) {
                                accumulate(out, info, pcmEncoding, acc);
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false);
                        if (eos || info.presentationTimeUs > endUs) outputDone = true;
                    } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        // Format final dari decoder: perbarui channel count,
                        // sample rate, dan encoding PCM yang sebenarnya.
                        MediaFormat outFormat = codec.getOutputFormat();
                        if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = Math.max(1,
                                    outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                        }
                        if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        }
                        pcmEncoding = pcmEncodingOf(outFormat);
                    } else {
                        // INFO_OUTPUT_BUFFERS_CHANGED (usang) atau timeout:
                        // bila terlalu lama tidak ada kemajuan, tinggalkan
                        // segmen ini daripada menggantung.
                        if (++idleRounds > 500) break;
                    }
                }
            }

            // Syarat minimum: ±0,5 detik audio terhitung. Kurang dari itu
            // hasilnya tidak bisa dipercaya (decode gagal di tengah, dsb).
            long minSamples = Math.max(1L, (long) sampleRate * channels / 2L);
            if (acc.count < minSamples) {
                Log.w(TAG, "Sampel terlalu sedikit (" + acc.count + ") untuk " + s.uri);
                return -1f;
            }

            double meanSquare = acc.sumSquares / acc.count;
            double gainDb;
            if (meanSquare <= 0.0) {
                // Semua sampel hening: tidak ada yang perlu diturunkan.
                gainDb = MAX_GAIN_DB;
            } else {
                double rmsDbfs = 10.0 * Math.log10(meanSquare); // = 20*log10(RMS)
                gainDb = clamp(TARGET_RMS_DBFS - rmsDbfs, MIN_GAIN_DB, MAX_GAIN_DB);
            }
            // Konversi ke linear, dibatasi 1.0 karena setVolume tidak bisa
            // di atas 1: koreksi positif (lagu pelan) efektif jadi gain 1.
            double linear = Math.min(1.0, Math.pow(10.0, gainDb / 20.0));
            float gain = (float) linear;
            if (gain <= 0f || Float.isNaN(gain)) return -1f;

            // Simpan ke cache. Key = uri persis: file yang diganti isinya
            // tapi uri-nya sama akan memakai gain lama, dan lagu sama dengan
            // uri berbeda akan dianalisis ulang. Itu keterbatasan cache ini.
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putFloat(s.uri, gain).apply();
            return gain;
        } catch (Exception e) {
            Log.w(TAG, "Analisis loudness gagal untuk " + s.uri + ": " + e);
            return -1f;
        } finally {
            if (codec != null) {
                if (codecStarted) {
                    try {
                        codec.stop();
                    } catch (Exception ignored) {
                        // Codec mungkin sudah dalam keadaan error; lanjut release.
                    }
                }
                try {
                    codec.release();
                } catch (Exception ignored) {
                }
            }
            if (extractor != null) {
                try {
                    extractor.release();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** Encoding PCM dari format; default 16-bit (output standar decoder audio). */
    private static int pcmEncodingOf(MediaFormat format) {
        if (Build.VERSION.SDK_INT >= 24 && format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            return format.getInteger(MediaFormat.KEY_PCM_ENCODING);
        }
        return AudioFormat.ENCODING_PCM_16BIT;
    }

    /**
     * Jumlahkan kuadrat sampel PCM ternormalisasi (-1..1) dari satu buffer
     * output ke akumulator. Semua channel dihitung apa adanya (RMS gabungan
     * antar-channel). Mendukung PCM float 32-bit dan PCM 16-bit; encoding
     * lain diperlakukan sebagai 16-bit karena itulah output standar decoder
     * bila float tidak diminta.
     */
    private static void accumulate(ByteBuffer out, MediaCodec.BufferInfo info,
                                   int pcmEncoding, Accumulator acc) {
        out.clear(); // reset position/limit preset codec sebelum diatur sendiri
        out.position(info.offset);
        out.limit(info.offset + info.size);
        out.order(ByteOrder.LITTLE_ENDIAN); // PCM MediaCodec = little-endian
        if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
            while (out.remaining() >= 4 && acc.count < MAX_SAMPLES) {
                double v = out.getFloat();
                if (Double.isNaN(v) || Double.isInfinite(v)) v = 0.0;
                v = clamp(v, -2.0, 2.0); // jaga-jaga nilai float menyimpang
                acc.sumSquares += v * v;
                acc.count++;
            }
        } else {
            while (out.remaining() >= 2 && acc.count < MAX_SAMPLES) {
                double v = out.getShort() / 32768.0;
                acc.sumSquares += v * v;
                acc.count++;
            }
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
