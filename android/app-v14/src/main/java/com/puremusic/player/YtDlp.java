package com.puremusic.player;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.*;
import kotlin.Unit;
import org.json.*;
import java.io.*;
import java.util.*;

/** yt-dlp ASLI di dalam APK (library youtubedl-android: Python + yt-dlp zipapp + ffmpeg). */
public class YtDlp {
    private static boolean ready=false;
    public interface Progress{void on(float percent,long etaSec,String line);}

    public static synchronized void init(Context ctx) throws Exception {
        if(ready)return;
        YoutubeDL.getInstance().init(ctx.getApplicationContext());
        FFmpeg.getInstance().init(ctx.getApplicationContext());
        ready=true;
    }
    public static String version(Context ctx){
        try{return YoutubeDL.getInstance().version(ctx.getApplicationContext());}
        catch(Exception e){return "?";}
    }
    public static String update(Context ctx) throws Exception {
        init(ctx);
        YoutubeDL.UpdateStatus s=YoutubeDL.getInstance().updateYoutubeDL(
            ctx.getApplicationContext(), YoutubeDL.UpdateChannel.STABLE.INSTANCE);
        return String.valueOf(s);
    }
    /** Search memakai yt-dlp: ytsearch10:<query> --flat-playlist --dump-single-json */
    public static List<Online.Result> search(Context ctx,String query) throws Exception {
        init(ctx);
        YoutubeDLRequest req=new YoutubeDLRequest("ytsearch10:"+query);
        req.addOption("--flat-playlist");
        req.addOption("--dump-single-json");
        req.addOption("--no-warnings");
        req.addOption("--retries","10");
        req.addOption("--extractor-retries","5");
        YoutubeDLResponse resp=YoutubeDL.getInstance().execute(req,"search");
        String out=resp.getOut();
        int start=out.indexOf('{');
        if(start<0)throw new Exception("yt-dlp tidak mengembalikan hasil. "+tail(resp.getErr()));
        JSONObject root=new JSONObject(out.substring(start));
        JSONArray entries=root.optJSONArray("entries");
        List<Online.Result> list=new ArrayList<>();
        if(entries!=null)for(int i=0;i<entries.length();i++){
            JSONObject e=entries.optJSONObject(i);if(e==null)continue;
            Online.Result r=new Online.Result();
            r.videoId=e.optString("id","");
            if(r.videoId.isEmpty())continue;
            r.title=e.optString("title","(tanpa judul)");
            r.artist=e.optString("uploader",e.optString("channel",""));
            int dur=e.optInt("duration",0);
            r.duration=dur>0?(dur/60)+":"+String.format(Locale.US,"%02d",dur%60):"";
            JSONArray th=e.optJSONArray("thumbnails");
            r.thumb=(th!=null&&th.length()>0)?th.optJSONObject(th.length()-1).optString("url","")
                    :"https://i.ytimg.com/vi/"+r.videoId+"/hqdefault.jpg";
            list.add(r);
        }
        return list;
    }
    static final String UA="Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
        +"(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    // Urutan percobaan anti-403 (teruji CLI 2026-12-15):
    // 1) client default yt-dlp + QuickJS terbundel (library otomatis --js-runtimes quickjs)
    //    -> format audio asli (mis. 251) berhasil diunduh.
    // 2) setelah update yt-dlp: mweb,web -> format 18 berhasil diunduh.
    // 3) android_vr,ios,web_safari,web -> cadangan terakhir (di CLI format 18-nya 403,
    //    tapi di jaringan/IP HP bisa berbeda).
    static final String[] CLIENT_ATTEMPTS={null,"mweb,web","android_vr,ios,web_safari,web"};

    static boolean is403(Exception e){
        String m=String.valueOf(e.getMessage());
        return m.contains("403")||m.toLowerCase(Locale.US).contains("forbidden");
    }
    static void status(Progress progress,String msg){
        if(progress!=null)progress.on(0,0,"STATUS:"+msg);
    }
    /** Download MP3 memakai yt-dlp -x --audio-format mp3, lalu salin ke Music/PureMusicPlayer.
        Bila kena HTTP 403: otomatis update yt-dlp lalu coba lagi dengan player_client lain.
        quality: 0 hemat (±96 kbps), 1 standar (±192 kbps), 2 tertinggi. */
    public static Uri downloadMp3(Context ctx,Online.Result r,int quality,
            Progress progress) throws Exception {
        init(ctx);
        File dir=new File(ctx.getCacheDir(),"ytdlp-download");
        if(!dir.exists())dir.mkdirs();
        String safe=r.title.replaceAll("[\\\\/:*?\"<>|]","_");
        if(safe.length()>80)safe=safe.substring(0,80);
        Exception last=null;
        for(int attempt=0;attempt<CLIENT_ATTEMPTS.length;attempt++){
            File[] old=dir.listFiles();if(old!=null)for(File f:old)f.delete();
            try{
                if(attempt==1){
                    status(progress,"HTTP 403 — memperbarui yt-dlp dulu…");
                    try{update(ctx);}catch(Exception ignored){}
                    status(progress,"Mencoba lagi dengan player client lain (mweb)…");
                }else if(attempt==2){
                    status(progress,"Masih gagal — mencoba player client android_vr/ios…");
                }
                YoutubeDLRequest req=new YoutubeDLRequest("https://www.youtube.com/watch?v="+r.videoId);
                // kualitas pilihan user di Pengaturan; format dibatasi
                // bitrate-nya dan MP3 hasil konversi dibatasi juga
                if(quality==0){req.addOption("-f","ba[abr<=96]/ba/b");}
                else if(quality==1){req.addOption("-f","ba[abr<=192]/ba/b");}
                else req.addOption("-f","ba/b");
                if(CLIENT_ATTEMPTS[attempt]!=null)
                    req.addOption("--extractor-args","youtube:player_client="+CLIENT_ATTEMPTS[attempt]);
                req.addOption("-x");
                req.addOption("--audio-format","mp3");
                req.addOption("--audio-quality",
                    quality==0?"96K":quality==1?"192K":"0");
                // dasar metadata dari YouTube; ditimpa data iTunes/Deezer di bawah bila ketemu
                req.addOption("--embed-thumbnail");
                req.addOption("--embed-metadata");
                req.addOption("--no-playlist");
                req.addOption("--no-warnings");
                req.addOption("--newline");
                req.addOption("--retries","10");
                req.addOption("--fragment-retries","10");
                req.addOption("--extractor-retries","5");
                req.addOption("--concurrent-fragments","4");
                req.addOption("--user-agent",UA);
                req.addOption("-o",new File(dir,safe+".%(ext)s").getAbsolutePath());
                YoutubeDL.getInstance().execute(req,"download-"+r.videoId,(percent,eta,line)->{
                    if(progress!=null)progress.on(percent,eta,line);
                    return Unit.INSTANCE;
                });
                File mp3=null;
                File[] files=dir.listFiles();
                if(files!=null)for(File f:files)
                    if(f.getName().toLowerCase(Locale.US).endsWith(".mp3")
                       &&(mp3==null||f.lastModified()>mp3.lastModified()))mp3=f;
                if(mp3==null)throw new Exception("yt-dlp selesai tapi file MP3 tidak ditemukan di "+dir);
                // Metadata + cover otomatis: iTunes -> Deezer -> thumbnail YouTube.
                // Ditanam ke file sementara & divalidasi sebelum masuk MediaStore;
                // bila gagal, MP3 hasil yt-dlp (sudah ada embed thumbnail) tetap dipakai.
                Metadata.Info inf=null;
                try{
                    status(progress,"Mencari metadata & cover (iTunes/Deezer)…");
                    long durMs=0;
                    try{android.media.MediaMetadataRetriever mmr=
                            new android.media.MediaMetadataRetriever();
                        mmr.setDataSource(mp3.getAbsolutePath());
                        String d=mmr.extractMetadata(
                            android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
                        if(d!=null)durMs=Long.parseLong(d);mmr.release();
                    }catch(Exception ignored){}
                    inf=Metadata.search(r.title,r.artist,durMs,r.thumb);
                    if(inf!=null){
                        File tagged=new File(dir,"tagged.mp3");
                        Metadata.writeTagged(mp3,tagged,inf);
                        if(Metadata.validate(tagged,inf)){mp3.delete();mp3=tagged;}
                        else{tagged.delete();inf=null;}
                    }
                }catch(Exception ignored){inf=null;}
                ContentValues cv=new ContentValues();
                cv.put(MediaStore.Audio.Media.DISPLAY_NAME,safe+".mp3");
                cv.put(MediaStore.Audio.Media.MIME_TYPE,"audio/mpeg");
                cv.put(MediaStore.Audio.Media.TITLE,
                    inf!=null&&!inf.title.isEmpty()?inf.title:safe);
                cv.put(MediaStore.Audio.Media.ARTIST,
                    inf!=null&&!inf.artist.isEmpty()?inf.artist:r.artist);
                if(inf!=null&&!inf.album.isEmpty())
                    cv.put(MediaStore.Audio.Media.ALBUM,inf.album);
                if(inf!=null&&!inf.year.isEmpty())try{cv.put(
                    MediaStore.Audio.Media.YEAR,Integer.parseInt(inf.year));
                    }catch(Exception ignored){}
                if(inf!=null&&inf.track>0)cv.put(MediaStore.Audio.Media.TRACK,inf.track);
                if(Build.VERSION.SDK_INT>=29)cv.put(MediaStore.Audio.Media.RELATIVE_PATH,"Music/PureMusicPlayer");
                Uri uri=ctx.getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,cv);
                if(uri==null)throw new IOException("Tidak bisa membuat file di MediaStore");
                try(InputStream in=new FileInputStream(mp3);
                    OutputStream out=ctx.getContentResolver().openOutputStream(uri)){
                    byte[] buf=new byte[16384];int n;while((n=in.read(buf))>0)out.write(buf,0,n);
                }
                mp3.delete();
                return uri;
            }catch(Exception e){
                last=e;
                if(!is403(e)&&attempt==0&&String.valueOf(e.getMessage()).contains("format"))
                    continue; // format tidak tersedia: coba client lain juga
                if(!is403(e))break;
            }
        }
        throw new Exception(String.valueOf(last==null?"Download gagal":last.getMessage())
            +"\n\nSudah dicoba update yt-dlp otomatis + player client alternatif. "
            +"Bila tetap HTTP 403, coba lagi nanti / ganti jaringan, atau update yt-dlp "
            +"manual di Pengaturan > Update yt-dlp.");
    }
    static String tail(String s){
        if(s==null)return "";
        return s.length()>400?s.substring(s.length()-400):s;
    }
}
