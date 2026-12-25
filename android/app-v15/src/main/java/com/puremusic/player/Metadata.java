package com.puremusic.player;
import android.content.*;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;

/**
 * Metadata + cover otomatis TANPA API Spotify:
 *  1) iTunes Search API (tanpa key, cover 600x600) — utama
 *  2) Deezer API (tanpa key, cover_xl 1000x1000) — fallback
 *  3) Thumbnail YouTube (di-crop persegi) — fallback terakhir saat download
 *
 * Hasil pencarian DINILAI (artis + judul + durasi), bukan ambil hasil pertama:
 * uji 2026-12-18 "Neck Deep December" di iTunes hasil teratasnya versi cover
 * artis lain, sedangkan Deezer tepat. Kandidat di bawah ambang ditolak agar
 * tidak menanam metadata lagu yang salah.
 *
 * Penanaman: tag ID3v2.3 ditulis ke FILE SEMENTARA, divalidasi
 * (MediaMetadataRetriever harus bisa membaca judul + cover), baru mengganti
 * file asli. Bila gagal di tengah, file asli utuh.
 */
public class Metadata {
    public static class Info {
        public String title="", artist="", album="", year="", genre="", source="";
        public int track=0, trackTotal=0;
        public double score=0; public String coverUrl="";
        public String thumbUrl=""; public long durationMs=0;
        public byte[] coverJpeg=null; // persegi, maks 600x600
        public boolean hasCover(){return coverJpeg!=null&&coverJpeg.length>0;}
    }
    public static class Result {
        public boolean ok=false, notFound=false, needPermission=false;
        public String message=""; public Info info=null;
    }

    // ---------- Pencarian ----------
    /** Cari metadata terbaik. thumbUrl boleh null (untuk lagu lama). */
    public static Info search(String rawTitle,String rawArtist,long durationMs,String thumbUrl){
        String[] ca=Lyrics.cleanTitleArtist(rawTitle,rawArtist);
        String title=ca[0], artist=ca[1];
        if(title.isEmpty())title=rawTitle==null?"":rawTitle;
        Info best=null; double bestScore=0;
        try{ Info i=searchItunes(title,artist,durationMs);
            if(i!=null){best=i;bestScore=i.score;}
        }catch(Exception ignored){}
        if(best==null||bestScore<7.0){
            try{ Info d=searchDeezer(title,artist,durationMs);
                if(d!=null&&(best==null||d.score>bestScore)){best=d;bestScore=d.score;}
            }catch(Exception ignored){}
        }
        // penjaga: bila artis diketahui, kandidat artis lain ditolak
        // (mis. versi akustik/cover judul sama) walau skor totalnya lolos
        if(best!=null&&!artist.trim().isEmpty()
            &&tokenScore(artist,best.artist)<1.2)best=null;
        if(best!=null&&bestScore>=4.5){
            // unduh cover; bila cover gagal, metadata teks tetap dipakai
            if(best.coverUrl!=null&&!best.coverUrl.isEmpty())
                best.coverJpeg=fetchSquareJpeg(best.coverUrl);
            if(!best.hasCover()&&thumbUrl!=null&&!thumbUrl.isEmpty())
                best.coverJpeg=fetchSquareJpeg(thumbUrl);
            return best;
        }
        // Tidak ketemu yang meyakinkan: minimal cover dari thumbnail YouTube
        if(thumbUrl!=null&&!thumbUrl.isEmpty()){
            byte[] cov=fetchSquareJpeg(thumbUrl);
            if(cov!=null){
                Info i=new Info();
                i.title=title;i.artist=artist;i.coverJpeg=cov;i.source="thumbnail YouTube";
                return i;
            }
        }
        return null;
    }

    static Info searchItunes(String title,String artist,long durationMs) throws Exception {
        Info best=null;
        for(Info inf:searchItunesList(title,artist,durationMs))
            if(best==null||inf.score>best.score)best=inf;
        return best;
    }
    static List<Info> searchItunesList(String title,String artist,long durationMs) throws Exception {
        String term=(artist+" "+title).trim();
        String url="https://itunes.apple.com/search?term="+Net.enc(term)
            +"&entity=song&limit=25";
        JSONObject root=new JSONObject(Net.get(url));
        JSONArray arr=root.optJSONArray("results");
        List<Info> out=new ArrayList<>();
        if(arr==null)return out;
        for(int i=0;i<arr.length();i++){
            JSONObject o=arr.optJSONObject(i);if(o==null)continue;
            Info inf=new Info();
            inf.title=o.optString("trackName","");
            inf.artist=o.optString("artistName","");
            inf.album=o.optString("collectionName","");
            inf.genre=o.optString("primaryGenreName","");
            String rel=o.optString("releaseDate","");
            inf.year=rel.length()>=4?rel.substring(0,4):"";
            inf.track=o.optInt("trackNumber",0);
            inf.trackTotal=o.optInt("trackCount",0);
            String art=o.optString("artworkUrl100","");
            inf.thumbUrl=art;
            inf.coverUrl=art.replace("100x100bb","600x600bb");
            inf.source="iTunes";
            inf.durationMs=o.optLong("trackTimeMillis",0);
            inf.score=score(title,artist,durationMs,inf.title,inf.artist,inf.durationMs);
            out.add(inf);
        }
        return out;
    }

    static Info searchDeezer(String title,String artist,long durationMs) throws Exception {
        String q=(artist+" "+title).trim();
        String url="https://api.deezer.com/search?q="+Net.enc(q)+"&limit=10";
        JSONObject root=new JSONObject(Net.get(url));
        JSONArray arr=root.optJSONArray("data");
        if(arr==null)return null;
        Info best=null; long bestTrackId=0,bestAlbumId=0;
        for(int i=0;i<arr.length();i++){
            JSONObject o=arr.optJSONObject(i);if(o==null)continue;
            Info inf=new Info();
            inf.title=o.optString("title","");
            JSONObject a=o.optJSONObject("artist");
            inf.artist=a==null?"":a.optString("name","");
            JSONObject al=o.optJSONObject("album");
            inf.album=al==null?"":al.optString("title","");
            inf.coverUrl=al==null?"":al.optString("cover_xl",al.optString("cover_big",""));
            inf.source="Deezer";
            inf.score=score(title,artist,durationMs,inf.title,inf.artist,
                o.optLong("duration",0)*1000);
            if(best==null||inf.score>best.score){
                best=inf;bestTrackId=o.optLong("id",0);
                bestAlbumId=al==null?0:al.optLong("id",0);
            }
        }
        if(best!=null&&best.score>=4.5){
            // lengkapi tahun/nomor trek/genre dari endpoint track & album
            try{
                JSONObject t=new JSONObject(Net.get("https://api.deezer.com/track/"+bestTrackId));
                best.track=t.optInt("track_position",0);
                String rel=t.optString("release_date","");
                if(rel.length()>=4)best.year=rel.substring(0,4);
            }catch(Exception ignored){}
            try{
                JSONObject al=new JSONObject(Net.get("https://api.deezer.com/album/"+bestAlbumId));
                best.trackTotal=al.optInt("nb_tracks",0);
                if(best.year.isEmpty()){
                    String rel=al.optString("release_date","");
                    if(rel.length()>=4)best.year=rel.substring(0,4);
                }
                JSONObject g=al.optJSONObject("genres");
                JSONArray gd=g==null?null:g.optJSONArray("data");
                if(gd!=null&&gd.length()>0)
                    best.genre=gd.optJSONObject(0).optString("name","");
            }catch(Exception ignored){}
        }
        return best;
    }


    /** Kandidat metadata untuk dipilih manual (v13): iTunes + Deezer,
        dinilai & diurutkan, deduplikasi judul|artis|album. Cover besar
        belum diunduh (coverUrl/thumbUrl saja) agar daftar cepat tampil. */
    public static List<Info> candidates(String rawTitle,String rawArtist,long durationMs){
        String[] ca=Lyrics.cleanTitleArtist(rawTitle,rawArtist);
        String title=ca[0].isEmpty()?(rawTitle==null?"":rawTitle):ca[0], artist=ca[1];
        // pencarian manual: judul/artis yang diketik user dipakai apa adanya
        if(rawArtist!=null&&!rawArtist.trim().isEmpty()
            &&!rawArtist.equalsIgnoreCase("<unknown>"))artist=rawArtist.trim();
        if(rawTitle!=null&&!rawTitle.trim().isEmpty())title=rawTitle.trim();
        List<Info> all=new ArrayList<>();
        try{all.addAll(searchItunesList(title,artist,durationMs));}catch(Exception ignored){}
        try{
            String q=(artist+" "+title).trim();
            JSONObject root=new JSONObject(Net.get(
                "https://api.deezer.com/search?q="+Net.enc(q)+"&limit=25"));
            JSONArray arr=root.optJSONArray("data");
            if(arr!=null)for(int i=0;i<arr.length();i++){
                JSONObject o=arr.optJSONObject(i);if(o==null)continue;
                Info inf=new Info();
                inf.title=o.optString("title","");
                JSONObject a=o.optJSONObject("artist");
                inf.artist=a==null?"":a.optString("name","");
                JSONObject al=o.optJSONObject("album");
                inf.album=al==null?"":al.optString("title","");
                inf.thumbUrl=al==null?"":al.optString("cover_medium",al.optString("cover",""));
                inf.coverUrl=al==null?"":al.optString("cover_xl",al.optString("cover_big",""));
                inf.source="Deezer";
                inf.durationMs=o.optLong("duration",0)*1000;
                inf.score=score(title,artist,durationMs,inf.title,inf.artist,inf.durationMs);
                all.add(inf);
            }
        }catch(Exception ignored){}
        Collections.sort(all,(x,y)->Double.compare(y.score,x.score));
        List<Info> out=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(Info inf:all){
            String k=norm(inf.title)+"|"+norm(inf.artist)+"|"+norm(inf.album);
            if(seen.add(k))out.add(inf);
            if(out.size()>=20)break;
        }
        return out;
    }
    /** Lengkapi tahun/trek/genre kandidat Deezer terpilih (best-effort). */
    public static void enrich(Info inf){
        if(inf==null||!"Deezer".equals(inf.source)||!inf.year.isEmpty())return;
        try{
            String q=(inf.artist+" "+inf.title).trim();
            JSONObject root=new JSONObject(Net.get(
                "https://api.deezer.com/search?q="+Net.enc(q)+"&limit=5"));
            JSONArray arr=root.optJSONArray("data");
            if(arr==null)return;
            for(int i=0;i<arr.length();i++){
                JSONObject o=arr.optJSONObject(i);if(o==null)continue;
                JSONObject al=o.optJSONObject("album");
                if(al==null||!norm(al.optString("title","")).equals(norm(inf.album)))continue;
                JSONObject t=new JSONObject(Net.get("https://api.deezer.com/track/"+o.optLong("id",0)));
                inf.track=t.optInt("track_position",0);
                String rel=t.optString("release_date","");
                if(rel.length()>=4)inf.year=rel.substring(0,4);
                JSONObject alb=new JSONObject(Net.get("https://api.deezer.com/album/"+al.optLong("id",0)));
                inf.trackTotal=alb.optInt("nb_tracks",0);
                JSONObject g=alb.optJSONObject("genres");
                JSONArray gd=g==null?null:g.optJSONArray("data");
                if(gd!=null&&gd.length()>0)inf.genre=gd.optJSONObject(0).optString("name","");
                break;
            }
        }catch(Exception ignored){}
    }

    // ---------- Penilaian kecocokan ----------
    static String norm(String s){
        if(s==null)return "";
        s=Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}","");
        s=s.toLowerCase(Locale.US);
        s=s.replaceAll("\\(feat\\.?[^)]*\\)","").replaceAll("\\(ft\\.?[^)]*\\)","");
        s=s.replaceAll("[^a-z0-9 ]"," ");
        return s.replaceAll("\\s+"," ").trim();
    }
    static double tokenScore(String want,String got){
        String w=norm(want),g=norm(got);
        if(w.isEmpty()||g.isEmpty())return 0;
        if(w.equals(g))return 3.0;
        if(g.startsWith(w+" ")||w.startsWith(g+" "))return 2.4;
        Set<String> wt=new HashSet<>(Arrays.asList(w.split(" ")));
        Set<String> gt=new HashSet<>(Arrays.asList(g.split(" ")));
        int hit=0;for(String t:wt)if(gt.contains(t))hit++;
        return 3.0*hit/Math.max(wt.size(),gt.size());
    }
    static final String[] BAD={"cover","live","remix","acoustic","karaoke","instrumental",
        "tribute","sped up","slowed","nightcore","8d","reverb","demo"};
    static double score(String wantTitle,String wantArtist,long wantDurMs,
                        String gotTitle,String gotArtist,long gotDurMs){
        double s=tokenScore(wantTitle,gotTitle)*1.6;      // judul maks 4.8
        if(!wantArtist.trim().isEmpty())s+=tokenScore(wantArtist,gotArtist)*1.4; // artis maks 4.2
        else s+=1.5; // artis tidak diketahui: netral
        if(wantDurMs>0&&gotDurMs>0){
            double diffSec=Math.abs(wantDurMs-gotDurMs)/1000.0;
            if(diffSec<=3)s+=2.0;else if(diffSec<=8)s+=1.2;
            else if(diffSec<=15)s+=0.4;else if(diffSec>40)s-=2.5;else s-=1.0;
        }
        String gw=norm(wantTitle),gg=norm(gotTitle);
        for(String b:BAD)if(gg.contains(b)&&!gw.contains(b))s-=2.0;
        return s;
    }

    // ---------- Cover ----------
    static byte[] fetchSquareJpeg(String url){
        try{
            HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
            c.setConnectTimeout(15000);c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent","PureMusicPlayer/9 (Android)");
            InputStream in=c.getInputStream();
            ByteArrayOutputStream b=new ByteArrayOutputStream();
            byte[] buf=new byte[16384];int n;
            while((n=in.read(buf))>0){b.write(buf,0,n);if(b.size()>8*1024*1024)return null;}
            in.close();
            Bitmap bm=BitmapFactory.decodeByteArray(b.toByteArray(),0,b.size());
            if(bm==null)return null;
            int side=Math.min(bm.getWidth(),bm.getHeight());
            int x=(bm.getWidth()-side)/2,y=(bm.getHeight()-side)/2;
            Bitmap sq=Bitmap.createBitmap(bm,x,y,side,side);
            if(side>600)sq=Bitmap.createScaledBitmap(sq,600,600,true);
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            sq.compress(Bitmap.CompressFormat.JPEG,90,out);
            return out.toByteArray();
        }catch(Exception e){return null;}
    }

    // ---------- Penanaman ID3v2.3 ----------
    /** Tulis salinan bertag dari src ke dst (dst = file sementara). Audio tidak diubah. */
    public static void writeTagged(File src,File dst,Info inf) throws Exception {
        byte[] tag=buildTag(inf);
        try(InputStream in=new BufferedInputStream(new FileInputStream(src));
            OutputStream out=new BufferedOutputStream(new FileOutputStream(dst))){
            out.write(tag);
            skipExistingTag(in,src.length());
            byte[] buf=new byte[65536];int n;
            // salin audio; buang ID3v1 (128 byte "TAG" di akhir) bila ada
            ByteArrayOutputStream tail=new ByteArrayOutputStream();
            while((n=in.read(buf))>0){
                tail.write(buf,0,n);
                if(tail.size()>1024*1024){
                    byte[] t=tail.toByteArray();
                    out.write(t,0,t.length-512);
                    tail.reset();tail.write(t,t.length-512,512);
                }
            }
            byte[] t=tail.toByteArray();
            int keep=t.length;
            if(keep>=128&&t[keep-128]=='T'&&t[keep-127]=='A'&&t[keep-126]=='G')keep-=128;
            out.write(t,0,keep);
        }
    }
    static void skipExistingTag(InputStream in,long fileLen) throws Exception {
        in.mark(16);
        byte[] h=new byte[10];int got=0;
        while(got<10){int n=in.read(h,got,10-got);if(n<0)break;got+=n;}
        if(got==10&&h[0]=='I'&&h[1]=='D'&&h[2]=='3'){
            int size=((h[6]&0x7F)<<21)|((h[7]&0x7F)<<14)|((h[8]&0x7F)<<7)|(h[9]&0x7F);
            long skip=size+(((h[5]&0x10)!=0)?10:0); // footer v2.4
            long skipped=0;
            while(skipped<skip){long s=in.skip(skip-skipped);if(s<=0){
                if(in.read()<0)break;skipped++;}else skipped+=s;}
        }else in.reset();
    }
    static byte[] buildTag(Info inf) throws Exception {
        ByteArrayOutputStream frames=new ByteArrayOutputStream();
        textFrame(frames,"TIT2",inf.title);
        textFrame(frames,"TPE1",inf.artist);
        textFrame(frames,"TPE2",inf.artist);
        textFrame(frames,"TALB",inf.album);
        textFrame(frames,"TYER",inf.year);
        textFrame(frames,"TCON",inf.genre);
        if(inf.track>0)textFrame(frames,"TRCK",
            inf.trackTotal>0?inf.track+"/"+inf.trackTotal:String.valueOf(inf.track));
        if(inf.hasCover()){
            ByteArrayOutputStream apic=new ByteArrayOutputStream();
            apic.write(3); // UTF-8
            apic.write("image/jpeg".getBytes(StandardCharsets.US_ASCII));apic.write(0);
            apic.write(3); // cover depan
            apic.write(0); // deskripsi kosong
            apic.write(inf.coverJpeg);
            frame(frames,"APIC",apic.toByteArray());
        }
        byte[] body=frames.toByteArray();
        ByteArrayOutputStream tag=new ByteArrayOutputStream();
        tag.write(new byte[]{'I','D','3',3,0,0});
        int s=body.length;
        tag.write(new byte[]{(byte)((s>>21)&0x7F),(byte)((s>>14)&0x7F),
            (byte)((s>>7)&0x7F),(byte)(s&0x7F)});
        tag.write(body);
        return tag.toByteArray();
    }
    static void textFrame(ByteArrayOutputStream out,String id,String value) throws Exception {
        if(value==null||value.trim().isEmpty())return;
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        b.write(3); // UTF-8 (umum dibaca Android/MediaStore)
        b.write(value.trim().getBytes(StandardCharsets.UTF_8));
        frame(out,id,b.toByteArray());
    }
    static void frame(ByteArrayOutputStream out,String id,byte[] body) throws Exception {
        out.write(id.getBytes(StandardCharsets.US_ASCII));
        int s=body.length;
        out.write(new byte[]{(byte)(s>>24),(byte)(s>>16),(byte)(s>>8),(byte)s});
        out.write(new byte[]{0,0});
        out.write(body);
    }
    /** Validasi file bertag: harus terbaca retriever + cover ada bila ditanam. */
    static boolean validate(File f,Info inf){
        try{
            if(f.length()<1024)return false;
            MediaMetadataRetriever mmr=new MediaMetadataRetriever();
            mmr.setDataSource(f.getAbsolutePath());
            String t=mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            byte[] art=mmr.getEmbeddedPicture();
            mmr.release();
            if(inf.title!=null&&!inf.title.isEmpty()&&(t==null||t.isEmpty()))return false;
            if(inf.hasCover()&&(art==null||art.length==0))return false;
            return true;
        }catch(Exception e){return false;}
    }

    // ---------- Terapkan ke lagu di MediaStore ----------
    /**
     * Lengkapi metadata satu lagu. File asli hanya diganti setelah salinan
     * bertag lolos validasi. Lagu bukan milik aplikasi (Android 10+) bisa
     * butuh izin tulis user -> Result.needPermission=true.
     */
    public static Result applyToSong(Context ctx,Song song){
        Info inf=search(song.title,song.artist,song.duration,null);
        if(inf==null){Result r=new Result();r.notFound=true;
            r.message="Metadata tidak ditemukan untuk \""+song.title+"\"";return r;}
        return applyInfoToSong(ctx,song,inf);
    }
    /** Terapkan metadata pilihan user (kandidat/thumbnail/hapus).
        inf kosong (semua field kosong, tanpa cover) = hapus metadata/cover. */
    public static Result applyInfoToSong(Context ctx,Song song,Info inf){
        Result r=new Result();r.info=inf;
        try{
            enrich(inf);
            if(!inf.hasCover()&&inf.coverUrl!=null&&!inf.coverUrl.isEmpty())
                inf.coverJpeg=fetchSquareJpeg(inf.coverUrl);
            File dir=new File(ctx.getCacheDir(),"metadata");
            if(!dir.exists())dir.mkdirs();
            File orig=new File(dir,"orig.mp3"),tagged=new File(dir,"tagged.mp3");
            Uri uri=Uri.parse(song.uri);
            try(InputStream in=ctx.getContentResolver().openInputStream(uri);
                OutputStream out=new FileOutputStream(orig)){
                if(in==null)throw new IOException("File tidak bisa dibaca");
                byte[] buf=new byte[65536];int n;
                while((n=in.read(buf))>0)out.write(buf,0,n);
            }
            writeTagged(orig,tagged,inf);
            if(!validate(tagged,inf))throw new IOException("Hasil tag tidak valid, file asli tidak diubah");
            try(OutputStream out=ctx.getContentResolver().openOutputStream(uri,"wt");
                InputStream in=new FileInputStream(tagged)){
                if(out==null)throw new IOException("File tidak bisa ditulis");
                byte[] buf=new byte[65536];int n;
                while((n=in.read(buf))>0)out.write(buf,0,n);
            }
            updateMediaStore(ctx,uri,inf);
            orig.delete();tagged.delete();
            r.ok=true;
            boolean cleared=inf.title.isEmpty()&&inf.artist.isEmpty()&&!inf.hasCover();
            r.message=cleared?"Metadata & cover dihapus"
                :"Metadata diterapkan dari "+inf.source+": "+inf.artist+" \u2014 "+inf.title
                +(inf.album.isEmpty()?"":" ("+inf.album+")");
            return r;
        }catch(SecurityException e){
            r.needPermission=true;
            r.message="Perlu izin menulis file ini (bukan file unduhan aplikasi)";
            return r;
        }catch(Exception e){
            r.message="Gagal menerapkan metadata: "+e.getMessage();
            return r;
        }
    }
    /** Segarkan baris MediaStore agar daftar/Now Playing/notifikasi langsung berubah. */
    public static void updateMediaStore(Context ctx,Uri uri,Info inf){
        try{
            ContentValues cv=new ContentValues();
            cv.put(MediaStore.Audio.Media.TITLE,inf.title);
            cv.put(MediaStore.Audio.Media.ARTIST,inf.artist);
            cv.put(MediaStore.Audio.Media.ALBUM,inf.album);
            if(!inf.year.isEmpty())try{cv.put(MediaStore.Audio.Media.YEAR,
                Integer.parseInt(inf.year));}catch(Exception ignored){}
            if(inf.track>0)cv.put(MediaStore.Audio.Media.TRACK,inf.track);
            if(cv.size()>0)ctx.getContentResolver().update(uri,cv,null,null);
        }catch(Exception ignored){}
        // minta MediaScanner membaca ulang file (cover album ikut segar)
        try{
            if(Build.VERSION.SDK_INT>=29){
                // path relatif tidak selalu diketahui; update di atas + embedded
                // picture membuat coverBitmap() membaca APIC langsung.
            }
        }catch(Exception ignored){}
    }
    /** Lagu dianggap belum lengkap bila album kosong/unknown atau belum ada cover. */
    public static boolean needsMetadata(Context ctx,Song s){
        String alb=s.album==null?"":s.album.trim();
        boolean albumEmpty=alb.isEmpty()||alb.equalsIgnoreCase("<unknown>")
            ||alb.equalsIgnoreCase("unknown")||alb.equalsIgnoreCase("Music");
        if(albumEmpty)return true;
        try{
            MediaMetadataRetriever mmr=new MediaMetadataRetriever();
            mmr.setDataSource(ctx,Uri.parse(s.uri));
            byte[] art=mmr.getEmbeddedPicture();mmr.release();
            return art==null||art.length==0;
        }catch(Exception e){return false;}
    }
}
