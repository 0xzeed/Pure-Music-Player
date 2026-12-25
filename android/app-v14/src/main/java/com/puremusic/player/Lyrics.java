package com.puremusic.player;
import org.json.*;
import java.util.*;
import java.util.regex.*;
public class Lyrics {
    public static class Line{public long time;public String text;Line(long t,String x){time=t;text=x;}}

    /** Bersihkan judul file/metadata kotor hasil download untuk pencarian LRCLIB.
        "01. Dewa 19 - Kangen (Official Music Video) [HD].mp3" -> artist "Dewa 19", title "Kangen" */
    public static String[] cleanTitleArtist(String title,String artist){
        String t=title==null?"":title;
        String a=artist==null?"":artist.trim();
        t=t.replaceAll("(?i)\\.(mp3|m4a|webm|opus|ogg|wav|flac)$","");
        t=t.replace('_',' ');
        t=t.replaceAll("(?i)\\((?:official[^)]*|lyrics?[^)]*|audio[^)]*|video[^)]*|mv|hd|4k|remaster[^)]*|visualizer[^)]*|explicit[^)]*|clean[^)]*|feat\\.?[^)]*|ft\\.?[^)]*|prod\\.?[^)]*)\\)","");
        t=t.replaceAll("(?i)\\[(?:official[^\\]]*|lyrics?[^\\]]*|audio[^\\]]*|video[^\\]]*|mv|hd|4k|remaster[^\\]]*|visualizer[^\\]]*|explicit[^\\]]*|clean[^\\]]*)\\]","");
        t=t.replaceAll("(?i)\\b(official (music )?video|official audio|official lyric video|lyric video|official visualizer|audio only|full album)\\b","");
        t=t.replaceAll("(?i)\\s*\\|.*$","");
        t=t.replaceAll("^\\s*\\d{1,3}\\s*[-.)]\\s*","");
        t=t.replaceAll("\\s+"," ").trim();
        t=t.replaceAll("[\\s\\-–—]+$","").trim();
        if(a.equalsIgnoreCase("<unknown>")||a.equalsIgnoreCase("unknown")||a.equalsIgnoreCase("unknown artist"))a="";
        a=a.replaceAll("(?i)\\s*-\\s*topic$","").trim();
        // "Artis - Judul" di judul dan artis kosong -> pisah
        if(a.isEmpty()){
            String[] parts=t.split("\\s+[-–—]\\s+",2);
            if(parts.length==2&&!parts[0].trim().isEmpty()&&!parts[1].trim().isEmpty()){
                a=parts[0].trim();t=parts[1].trim();
            }
        }else if(t.toLowerCase(Locale.US).startsWith(a.toLowerCase(Locale.US))){
            t=t.substring(a.length()).replaceAll("^[\\s\\-–—:]+","").trim();
        }
        return new String[]{t,a};
    }


    /** Hasil lirik: versi asli + versi romaji (bila lagu Jepang). */
    public static class Bundle{
        public List<Line> original, romaji;
        public boolean japanese, romajiFromLrclib;
        /** % kanji terkonversi romaji lokal; 100 bila romaji LRCLIB, -1 tak diketahui. */
        public int romajiPercent=-1;
        /** Pilihan manual user: jangan ditimpa hasil pencarian otomatis. */
        public boolean manualChoice;
    }
    /** Satu kandidat lirik LRCLIB untuk dipilih manual (v13). */
    public static class Candidate{
        public long id, durationSec;
        public String trackName="",artistName="",albumName="";
        public String syncedLyrics, plainLyrics;
        public boolean instrumental;
        public boolean hasSynced(){return syncedLyrics!=null&&syncedLyrics.length()>10;}
        /** Kandidat ini versi romaji (Latin, tanpa kana/kanji, skor romaji cukup). */
        public boolean isRomaji(){
            String t=hasSynced()?syncedLyrics:plainLyrics;
            return t!=null&&!hasKana(t)&&!hasKanji(t)&&romajiScore(t)>=6;
        }
    }
    /** Daftar kandidat LRCLIB, diurutkan: sinkron dulu, durasi terdekat. */
    public static List<Candidate> searchCandidates(String title,String artist,long durationMs){
        String[] ca=cleanTitleArtist(title,artist);
        String clean=ca[0],art=ca[1];
        if(artist!=null&&!artist.trim().isEmpty()
            &&!artist.equalsIgnoreCase("<unknown>"))art=artist.trim();
        if(title!=null&&!title.trim().isEmpty())clean=title.trim();
        List<String> urls=new ArrayList<>();
        if(!art.isEmpty())
            urls.add("https://lrclib.net/api/search?track_name="+Net.enc(clean)+"&artist_name="+Net.enc(art));
        urls.add("https://lrclib.net/api/search?q="+Net.enc((art+" "+clean).trim()));
        if(!art.isEmpty())urls.add("https://lrclib.net/api/search?track_name="+Net.enc(clean));
        // v14: cari varian romaji lebih agresif agar kandidat romaji ikut tampil
        urls.add("https://lrclib.net/api/search?q="+Net.enc((art+" "+clean+" romaji").trim()));
        urls.add("https://lrclib.net/api/search?q="+Net.enc(clean+" romaji"));
        String cleanRom=kanaToRomaji(clean);
        if(!cleanRom.equalsIgnoreCase(clean))
            urls.add("https://lrclib.net/api/search?q="+Net.enc((art+" "+cleanRom).trim()));
        List<Candidate> out=new ArrayList<>();Set<Long> seen=new HashSet<>();
        for(String q:urls){
            JSONArray arr;
            try{arr=new JSONArray(Net.get(q));}catch(Exception e){continue;}
            for(int i=0;i<arr.length();i++){
                JSONObject o=arr.optJSONObject(i);if(o==null)continue;
                long id=o.optLong("id",0);
                if(id!=0&&!seen.add(id))continue;
                Candidate c=new Candidate();c.id=id;
                c.trackName=o.optString("trackName","");
                c.artistName=o.optString("artistName","");
                c.albumName=o.optString("albumName","");
                c.durationSec=o.optLong("duration",0);
                c.instrumental=o.optBoolean("instrumental",false);
                c.syncedLyrics=o.isNull("syncedLyrics")?null:o.optString("syncedLyrics",null);
                c.plainLyrics=o.isNull("plainLyrics")?null:o.optString("plainLyrics",null);
                if(c.hasSynced()||(c.plainLyrics!=null&&c.plainLyrics.length()>10))
                    out.add(c);
            }
            if(out.size()>=40)break;
        }
        Collections.sort(out,(a,b)->{
            if(a.hasSynced()!=b.hasSynced())return a.hasSynced()?-1:1;
            long da=durationMs>0?Math.abs(a.durationSec*1000-durationMs):0;
            long db=durationMs>0?Math.abs(b.durationSec*1000-durationMs):0;
            return Long.compare(da,db);});
        return out.size()>30?new ArrayList<>(out.subList(0,30)):out;
    }
    /** Bundle dari kandidat pilihan user; romaji dicari dari kandidat lain
        bila lagu Jepang, selain itu konversi kana. */
    public static Bundle bundleFromCandidate(Candidate c,List<Candidate> all){
        Bundle b=new Bundle();b.manualChoice=true;
        if(c.hasSynced())b.original=parse(c.syncedLyrics);
        else{
            b.original=new ArrayList<>();
            for(String x:(c.plainLyrics==null?"":c.plainLyrics).split("\n"))
                b.original.add(new Line(-1,x));
        }
        String probe=c.hasSynced()?c.syncedLyrics:(c.plainLyrics==null?"":c.plainLyrics);
        b.japanese=hasKana(probe);
        // user memilih kandidat romaji langsung: pakai sebagai romaji,
        // asli dicari dari kandidat Jepang lain bila ada
        if(!b.japanese&&c.isRomaji()){
            b.japanese=true;b.romajiFromLrclib=true;b.romajiPercent=100;
            b.romaji=b.original;
            if(all!=null)for(Candidate o:all){
                if(o!=c&&o.hasSynced()&&hasKana(o.syncedLyrics)
                    &&Math.abs(o.durationSec-c.durationSec)<=15){
                    b.original=parse(o.syncedLyrics);break;}
            }
            return b;
        }
        if(b.japanese){
            String bestRom=null;long bestDiff=Long.MAX_VALUE;
            if(all!=null)for(Candidate o:all){
                if(o==c||!o.hasSynced())continue;
                if(hasKana(o.syncedLyrics)||hasKanji(o.syncedLyrics))continue;
                if(romajiScore(o.syncedLyrics)<6)continue;
                long diff=Math.abs(o.durationSec-c.durationSec);
                if(diff<=15&&diff<bestDiff){bestDiff=diff;bestRom=o.syncedLyrics;}
            }
            if(bestRom!=null){b.romaji=parse(bestRom);b.romajiFromLrclib=true;b.romajiPercent=100;}
            else{b.romaji=toRomajiLines(b.original);b.romajiPercent=kanjiCoverage(b.original);}
        }
        return b;
    }
    static boolean hasKana(String t){
        if(t==null)return false;
        for(int i=0;i<t.length();i++){char c=t.charAt(i);
            if((c>=0x3040&&c<=0x30FF)||(c>=0x31F0&&c<=0x31FF))return true;}
        return false;
    }
    static boolean hasKanji(String t){
        if(t==null)return false;
        for(int i=0;i<t.length();i++){char c=t.charAt(i);
            if(c>=0x4E00&&c<=0x9FFF)return true;}
        return false;
    }
    /** Skor "ini romaji Jepang, bukan terjemahan Inggris": kata partikel &
        kata Jepang umum yang ditulis Latin. */
    static int romajiScore(String t){
        String[] words=t.toLowerCase(Locale.US).replaceAll("[^a-z ]"," ").split("\\s+");
        java.util.Set<String> jp=new java.util.HashSet<>(Arrays.asList(
            "wa","wo","ni","no","ga","de","mo","ka","yo","ne","kara","made","kimi","boku",
            "watashi","ai","yoru","sora","hoshi","yume","kokoro","sekai","hito","toki",
            "ima","mou","mata","zutto","kitto","itsumo","sayonara","arigatou","dakara",
            "soshite","demo","nani","dare","koto","mono","suki","hitori","futari"));
        java.util.Set<String> en=new java.util.HashSet<>(Arrays.asList(
            "the","and","you","your","my","me","i","love","night","heart","world","with","for"));
        int score=0;
        for(String w:words){if(jp.contains(w))score+=2;if(en.contains(w))score-=3;}
        return score;
    }
    /** Ambil lirik asli + romaji sekaligus.
        1) Bila LRCLIB punya varian romaji (Latin, tanpa kana/kanji, skor
           romaji tinggi) dengan durasi cocok, pakai itu.
        2) Bila hanya lirik Jepang asli, konversi kana->romaji Hepburn
           per baris (kanji dibiarkan apa adanya), timing tetap sama. */
    public static Bundle fetchBundle(String title,String artist,long durationMs) throws Exception {
        String[] ca=cleanTitleArtist(title,artist);
        String clean=ca[0],art=ca[1];
        List<String> urls=new ArrayList<>();
        if(!art.isEmpty())
            urls.add("https://lrclib.net/api/search?track_name="+Net.enc(clean)+"&artist_name="+Net.enc(art));
        urls.add("https://lrclib.net/api/search?q="+Net.enc((art+" "+clean).trim()));
        if(!art.isEmpty())urls.add("https://lrclib.net/api/search?track_name="+Net.enc(clean));
        // kandidat: [syncedLyrics, durasiDetik]
        List<String[]> cand=new ArrayList<>(); java.util.Set<String> seen=new java.util.HashSet<>();
        String plain=null,plainJp=null;
        for(String q:urls){
            JSONArray arr;
            try{arr=new JSONArray(Net.get(q));}catch(Exception e){continue;}
            for(int i=0;i<arr.length();i++){
                JSONObject o=arr.getJSONObject(i);
                if(!o.isNull("syncedLyrics")&&o.getString("syncedLyrics").length()>10){
                    String sy=o.getString("syncedLyrics");
                    if(seen.add(sy))cand.add(new String[]{sy,String.valueOf(o.optLong("duration",0))});
                }
                if(!o.isNull("plainLyrics")){
                    String pl=o.getString("plainLyrics");
                    if(plain==null)plain=pl;
                    if(plainJp==null&&hasKana(pl))plainJp=pl;
                }
            }
            if(!cand.isEmpty()&&q.equals(urls.get(0))){
                // hasil pencarian persis biasanya cukup; tetap lanjut 1 query
                // lagi untuk peluang varian romaji, kecuali sudah ada romaji
                boolean anyRomaji=false;
                for(String[] c:cand)if(!hasKana(c[0])&&!hasKanji(c[0]))anyRomaji=true;
                if(anyRomaji)break;
            }
        }
        // v14: bila lagu Jepang tapi belum ada varian romaji, cari lebih
        // agresif dengan query "romaji" dan judul hasil konversi kana/kanji
        boolean jpCand=false,romCand=false;
        for(String[] c:cand){if(hasKana(c[0]))jpCand=true;
            if(!hasKana(c[0])&&!hasKanji(c[0])&&romajiScore(c[0])>=6)romCand=true;}
        if(jpCand&&!romCand){
            List<String> extra=new ArrayList<>();
            extra.add("https://lrclib.net/api/search?q="+Net.enc((art+" "+clean+" romaji").trim()));
            extra.add("https://lrclib.net/api/search?q="+Net.enc(clean+" romaji"));
            String cleanRom=kanaToRomaji(clean);
            if(!cleanRom.equalsIgnoreCase(clean))
                extra.add("https://lrclib.net/api/search?q="+Net.enc((art+" "+cleanRom).trim()));
            if(!art.isEmpty())
                extra.add("https://lrclib.net/api/search?track_name="+Net.enc(clean+" (Romaji)")+"&artist_name="+Net.enc(art));
            for(String q:extra){
                JSONArray arr;
                try{arr=new JSONArray(Net.get(q));}catch(Exception e){continue;}
                for(int i=0;i<arr.length();i++){
                    JSONObject o=arr.optJSONObject(i);if(o==null)continue;
                    if(!o.isNull("syncedLyrics")&&o.optString("syncedLyrics","").length()>10){
                        String sy=o.optString("syncedLyrics","");
                        if(seen.add(sy))cand.add(new String[]{sy,String.valueOf(o.optLong("duration",0))});
                    }
                }
            }
        }
        Bundle b=new Bundle();
        if(cand.isEmpty()){
            String use=plainJp!=null?plainJp:plain;
            if(use==null)return null;
            List<Line> l=new ArrayList<>();
            for(String x:use.split("\n"))l.add(new Line(-1,x));
            b.original=l;b.japanese=hasKana(use);
            if(b.japanese){b.romaji=toRomajiLines(l);b.romajiPercent=kanjiCoverage(l);}
            return b;
        }
        for(String[] c:cand)if(hasKana(c[0]))b.japanese=true;
        // asli: kandidat Jepang (bila lagu Jepang) durasi terdekat
        String bestOrig=null;long bestDiff=Long.MAX_VALUE;
        for(String[] c:cand){
            if(b.japanese&&!hasKana(c[0]))continue;
            long diff=durationMs>0?Math.abs(Long.parseLong(c[1])*1000-durationMs):0;
            if(diff<bestDiff){bestDiff=diff;bestOrig=c[0];}
        }
        if(bestOrig==null)bestOrig=cand.get(0)[0];
        b.original=parse(bestOrig);
        if(b.japanese){
            // romaji dari LRCLIB: Latin tanpa kana/kanji, skor romaji cukup,
            // durasi terdekat; ambang skor menolak terjemahan Inggris
            String bestRom=null;long bestRomDiff=Long.MAX_VALUE;
            for(String[] c:cand){
                if(hasKana(c[0])||hasKanji(c[0]))continue;
                if(romajiScore(c[0])<6)continue;
                long diff=durationMs>0?Math.abs(Long.parseLong(c[1])*1000-durationMs):0;
                if(durationMs>0&&diff>15000)continue;
                if(diff<bestRomDiff){bestRomDiff=diff;bestRom=c[0];}
            }
            if(bestRom!=null){b.romaji=parse(bestRom);b.romajiFromLrclib=true;b.romajiPercent=100;}
            else{b.romaji=toRomajiLines(b.original);b.romajiPercent=kanjiCoverage(b.original);}
        }
        return b;
    }
    public static List<Line> toRomajiLines(List<Line> in){
        List<Line> out=new ArrayList<>();
        for(Line l:in)out.add(new Line(l.time,kanaToRomaji(l.text)));
        return out;
    }

    // ---------- Kamus bacaan kanji (v14) ----------
    // Kata majemuk umum lagu + bacaan kanji tunggal paling umum.
    // Dicocokkan terpanjang dulu sebelum kana, jadi 明日=ashita menang
    // atas 明+日. Bacaan dipilih yang paling umum di lirik lagu;
    // kanji langka di luar kamus tetap tampil asli.
    static final java.util.Map<String,String> KANJI=new java.util.HashMap<>();
    static int KANJI_MAX=1;
    static{
        String d=
        // kata majemuk / frasa umum
        "明日=ashita|今日=kyou|昨日=kinou|今夜=konya|毎日=mainichi|毎晩=maiban|"
        +"世界=sekai|未来=mirai|過去=kako|現在=genzai|永遠=ei'en|運命=unmei|奇跡=kiseki|"
        +"言葉=kotoba|気持ち=kimochi|心臓=shinzou|笑顔=egao|涙腺=ruisen|"
        +"大丈夫=daijoubu|本当=hontou|本当に=hontou ni|絶対=zettei|一緒=issho|一緒に=issho ni|"
        +"一人=hitori|二人=futari|一人で=hitori de|誰か=dareka|何か=nanika|"
        +"何も=nanimo|誰も=daremo|何故=naze|何で=nande|何時=itsu|"
        +"大好き=daisuki|大嫌い=daikirai|好き=suki|嫌い=kirai|"
        +"大切=taisetsu|大事=daiji|特別=tokubetsu|普通=futsuu|"
        +"自分=jibun|自分で=jibun de|全部=zenbu|全部で=zenbu de|"
        +"最後=saigo|最初=saisho|初めて=hajimete|始まり=hajimari|終わり=owari|"
        +"約束=yakusoku|秘密=himitsu|嘘=uso|本音=honne|"
        +"音楽=ongaku|歌声=utagoe|歌詞=kashi|旋律=senritsu|"
        +"写真=shashin|記憶=kioku|思い出=omoide|忘れ物=wasuremono|"
        +"季節=kisetsu|春風=harukaze|夏空=natsuzora|秋風=akikaze|冬空=fuyuzora|"
        +"朝日=asahi|夕日=yuuhi|夕焼け=yuuyake|朝焼け=asayake|夜空=yozora|星空=hoshizora|"
        +"青空=aozora|曇り空=kumorizora|雨上がり=ameagari|雨音=amaoto|"
        +"流れ星=nagareboshi|満月=mangetsu|月明かり=tsukiakari|"
        +"故郷=furusato|帰り道=kaerimichi|帰り=kaeri|行き先=ikisaki|"
        +"教室=kyoushitsu|学校=gakkou|先生=sensei|友達=tomodachi|仲間=nakama|"
        +"家族=kazoku|子供=kodomo|大人=otona|少年=shounen|少女=shoujo|"
        +"彼女=kanojo|彼氏=kareshi|恋人=koibito|恋愛=ren'ai|片思い=kataomoi|"
        +"初恋=hatsukoi|失恋=shitsuren|告白=kokuhaku|別れ=wakare|出会い=deai|再会=saikai|"
        +"手を繋いで=te wo tsunaide|手を繋ぐ=te wo tsunagu|"
        +"抱きしめて=dakishimete|抱きしめる=dakishimeru|"
        +"見つけて=mitsukete|見つける=mitsukeru|探して=sagashite|探す=sagasu|"
        +"歩いて=aruite|歩く=aruku|走って=hashitte|走る=hashiru|"
        +"飛んで=tonde|飛ぶ=tobu|泳いで=oyoide|泳ぐ=oyogu|"
        +"笑って=waratte|笑う=warau|泣いて=naite|泣く=naku|"
        +"叫んで=sakende|叫ぶ=sakebu|歌って=utatte|歌う=utau|"
        +"踊って=odotte|踊る=odoru|眠って=nemutte|眠る=nemuru|"
        +"起きて=okite|起きる=okiru|寝て=nete|寝る=neru|"
        +"会いたい=aitai|会って=atte|会う=au|会えない=aenai|"
        +"言えない=ienai|言って=itte|言う=iu|聞いて=kiite|聞く=kiku|"
        +"見て=mite|見る=miru|見えない=mienai|見たい=mitai|"
        +"知って=shitte|知る=shiru|知らない=shiranai|"
        +"思って=omotte|思う=omou|思い=omoi|想い=omoi|願って=negatte|願い=negai|"
        +"祈って=inotte|祈り=inori|信じて=shinjite|信じる=shinjiru|"
        +"忘れて=wasurete|忘れる=wasureru|忘れない=wasurenai|"
        +"覚えて=oboete|覚える=oboeru|思い出して=omoidashite|"
        +"帰って=kaette|帰る=kaeru|帰りたい=kaeritai|"
        +"行って=itte|行く=iku|来て=ki te|来る=kuru|"
        +"離れて=hanarete|離れる=hanareru|離れない=hanarenai|"
        +"近く=chikaku|近くで=chikaku de|遠く=tooku|遠くで=tooku de|"
        +"側に=soba ni|側で=soba de|隣に=tonari ni|隣で=tonari de|"
        +"向こう=mukou|向こう側=mukou gawa|彼方=kanata|"
        +"始めて=hajimete|始める=hajimeru|始まる=hajimaru|終わって=owatte|終わる=owaru|"
        +"続いて=tsuzuite|続く=tsuzuku|止まって=tomatte|止まる=tomaru|"
        +"消えて=kiete|消える=kieru|消えない=kienai|"
        +"光って=hikatte|光る=hikaru|輝いて=kagayaite|輝く=kagayaku|"
        +"揺れて=yurete|揺れる=yureru|震えて=furuete|震える=fureru|"
        +"溶けて=tokete|溶ける=tokeru|沈んで=shizunde|沈む=shizumu|"
        +"広がって=hirogatte|広がる=hirogaru|広がり=hirogari|"
        +"溢れて=afurete|溢れる=afureru|流れて=nagarete|流れる=nagareru|"
        +"降って=futte|降る=furu|吹いて= fuite|吹く=fuku|"
        +"咲いて=saite|咲く=saku|散って=chitte|散る=chiru|"
        +"生まれて=umarete|生まれる=umareru|生きて=ikite|生きる=ikiru|"
        +"死んで=shinde|死ぬ=shinu|殺して=koroshite|"
        +"守って=mamotte|守る=mamoru|助けて=tasukete|助ける=tasukeru|"
        +"届いて=todote|届く=todoku|届かない=todokanai|"
        +"伝えて=tsutaete|伝える=tsutaeru|伝わる=tsutawaru|"
        +"響いて=hibiite|響く=hibiku|鳴って= natte|鳴る=naru|"
        +"開いて=hiraite|開く=hiraku|閉じて=tojite|閉じる=tojiru|"
        +"強く=tsuyoku|強さ=tsuyosa|弱く=yowaku|弱さ=yowasa|"
        +"優しく=yasashiku|優しさ=yasashisa|"
        +"寂しく=sabishiku|寂しさ=sabishisa|悲しく=kanashiku|悲しみ=kanashimi|"
        +"嬉しく=ureshiku|嬉しい=ureshii|楽しく=tanoshiku|楽しい=tanoshii|"
        +"苦しく=kurushiku|苦しい=kurushii|痛く=itaku|痛み=itami|痛い=itai|"
        +"眩しく=mabushiku|眩しい=mabushii|"
        +"暖かく=atatakaku|暖かい=atatakai|温かく=atatakaku|温かい=atatakai|"
        +"冷たく=tsumetaku|冷たい=tsumetai|寒く=samuku|寒い=samui|暑く=atsuku|暑い=atsui|"
        +"近くに=chikaku ni|遠くに=tooku ni|"
        +"真っ直ぐ=massugu|真っ白=masshiro|真っ赤=makka|真っ暗=makkura|"
        +"何度も=nando mo|何度=nando|一度=ichido|一度だけ=ichido dake|"
        +"少し=sukoshi|少しだけ=sukoshi dake|沢山=takusan|"
        +"全て=subete|全てを=subete wo|誰より=dare yori|何より=nani yori|"
        +"どこか=dokoka|どこにも=doko ni mo|どこへ=doko e|"
        +"いつか=itsuka|いつまでも=itsu made mo|いつでも=itsu demo|"
        +"今でも=ima demo|今も=ima mo|今すぐ=ima sugu|今だけ=ima dake|"
        +"もう一度=mou ichido|もう少し=mou sukoshi|"
        +"ありがとう=arigatou|有難う=arigatou|"
        +"ごめんね=gomen ne|御免=gomen|"
        +"おはよう=ohayou|おやすみ=oyasumi|"
        +"頑張って=ganbatte|頑張る=ganbaru|"
        +"夢中=muchuu|夢の中=yume no naka|夢で=yume de|夢を=yume wo|"
        +"心の中=kokoro no naka|心から=kokoro kara|心に=kokoro ni|心を=kokoro wo|"
        +"空に=sora ni|空を=sora wo|空が=sora ga|海に=umi ni|海を=umi wo|"
        +"夜に=yoru ni|夜を=yoru wo|夜が=yoru ga|朝に=asa ni|"
        +"君に=kimi ni|君を=kimi wo|君が=kimi ga|君と=kimi to|君の=kimi no|"
        +"僕に=boku ni|僕を=boku wo|僕が=boku ga|僕の=boku no|"
        +"私に=watashi ni|私を=watashi wo|私が=watashi ga|私の=watashi no|"
        +"あなたに=anata ni|あなたを=anata wo|あなたが=anata ga|"
        // kanji tunggal paling umum
        +"夜=yoru|空=sora|心=kokoro|愛=ai|夢=yume|君=kimi|私=watashi|僕=boku|"
        +"涙=namida|光=hikari|歌=uta|声=koe|手=te|目=me|日=hi|月=tsuki|星=hoshi|"
        +"花=hana|雨=ame|風=kaze|海=umi|時=toki|今=ima|朝=asa|昼=hiru|夕=yuu|"
        +"春=haru|夏=natsu|秋=aki|冬=fuyu|雪=yuki|雲=kumo|虹=niji|"
        +"山=yama|川=kawa|森=mori|林=hayashi|島=shima|空=sora|"
        +"街=machi|町=machi|村=mura|道=michi|橋=hashi|駅=eki|店=mise|家=ie|部屋=heya|"
        +"人=hito|男=otoko|女=onna|子=ko|父=chichi|母=haha|兄=ani|姉=ane|弟=otouto|妹=imouto|"
        +"顔=kao|髪=kami|口=kuchi|耳=mimi|鼻=hana|指=yubi|足=ashi|肩=kata|胸=mune|背=se|"
        +"血=chi|汗=ase|息=iki|命=inochi|魂=tamashii|"
        +"力=chikara|勇気=yuuki|希望=kibou|絶望=zetsubou|"
        +"嘘=uso|真実=shinjitsu|秘密=himitsu|約束=yakusoku|"
        +"恋=koi|愛=ai|情=jou|想=omoi|念=nen|"
        +"色=iro|赤=aka|青=ao|白=shiro|黒=kuro|緑=midori|黄=ki|金=kin|銀=gin|"
        +"音=oto|声=koe|歌=uta|詩=uta|言葉=kotoba|文字=moji|"
        +"本=hon|手紙=tegami|鍵=kagi|扉=tobira|窓=mado|壁=kabe|"
        +"火=hi|炎=honoo|水=mizu|氷=koori|波=nami|泡=awa|"
        +"影=kage|闇=yami|光=hikari|輝=kagayaki|"
        +"翼=tsubasa|羽=hane|鳥=tori|猫=neko|犬=inu|魚=sakana|蝶=chou|"
        +"桜=sakura|薔薇=bara|向日葵=himawari|"
        +"時=toki|間=aida|年=toshi|月=tsuki|週=shuu|分=fun|秒=byou|"
        +"前=mae|後=ato|上=ue|下=shita|中=naka|外=soto|内=uchi|"
        +"右=migi|左=hidari|東=higashi|西=nishi|南=minami|北=kita|"
        +"大=oo|小=chii|高=taka|低=hiku|長=naga|短=mijika|"
        +"新=atara|古=furu|若=waka|老=oi|"
        +"強=tsuyo|弱=yowa|優=yasashi|厳=kibi|"
        +"美=utsuku|醜=miniku|綺麗=kirei|"
        +"早=haya|遅=oso|速=haya|"
        +"近=chika|遠=too|深=fuka|浅=asa|"
        +"明=aka|暗=kura|"
        +"熱=atsu|冷=tsume|寒=samu|暖=atata|温=atata|"
        +"甘=ama|辛=kara|苦=niga|酸=su|塩=shio|"
        +"重=omo|軽=karu|"
        +"多=oo|少=sukuna|"
        +"全=zen|半=han|"
        +"真=shin|偽=nise|"
        +"生=sei|死=shi|"
        +"始=haji|終=owa|"
        +"行=iku|来=kuru|帰=kaeru|"
        +"見=miru|聞=kiku|言=iu|話=hanashi|"
        +"知=shiru|思=omou|考=kangae|"
        +"忘=wasureru|覚=oboeru|"
        +"笑=warau|泣=naku|怒=okoru|喜=yorokobu|悲=kanashii|"
        +"歩=aruku|走=hashiru|飛=tobu|泳=oyogu|踊=odoru|"
        +"眠=nemuru|起=okiru|寝=neru|"
        +"会=au|別=wakare|"
        +"守=mamoru|助=tasukeru|"
        +"届=todoku|伝=tsutaeru|"
        +"開=hiraku|閉=tojiru|"
        +"消=kieru|現=arawareru|"
        +"輝=kagayaku|"
        +"揺=yureru|震=fureru|"
        +"溶=tokeru|沈=shizumu|浮=ukabu|"
        +"流=nagareru|溢=afureru|"
        +"降=furu|吹=fuku|咲=saku|散=chiru|"
        +"育=sodatsu|"
        +"殺=korosu|傷=kizu|"
        +"抱=daku|触=fureru|"
        +"探=sagasu|見つ=mitsu|"
        +"選=erabu|決=kimeru|"
        +"願=negau|祈=inoru|信=shinjiru|"
        +"疑=utagau|迷=mayou|悩=nayamu|"
        +"苦=kurushii|痛=itai|寂=sabishii|"
        +"嬉=ureshii|楽=tanoshii|"
        +"愛=ai|恋=koi|好=suki|嫌=kirai|"
        +"大切=taisetsu|大事=daiji|"
        +"今日=kyou|明日=ashita|昨日=kinou|"
        +"何=nani|誰=dare|彼=kare|彼女=kanojo|"
        +"自分=jibun|全部=zenbu|全て=subete|"
        +"最後=saigo|最初=saisho|"
        +"一緒=issho|一人=hitori|二人=futari|"
        +"本当=hontou|絶対=zettei|大丈夫=daijoubu|"
        +"世界=sekai|未来=mirai|過去=kako|永遠=ei'en|運命=unmei|奇跡=kiseki|"
        +"季節=kisetsu|故郷=furusato|教室=kyoushitsu|学校=gakkou|"
        +"友達=tomodachi|家族=kazoku|子供=kodomo|大人=otona|"
        +"写真=shashin|記憶=kioku|思い出=omoide|音楽=ongaku|"
        +"気持ち=kimochi|笑顔=egao|歌声=utagoe|"
        +"飲みたい=nomitai|飲んで=nonde|飲む=nomu|飲み=nomi|食べたい=tabetai|食べて=tabete|食べる=taberu|食べ=tabe|"
        +"聞こえる=kikoeru|聞こえて=kikoete|聞こえ=kikoe|見える=mieru|見えて=miete|見え=mie|"
        +"止まらない=tomaranai|止ま=toma|止め=tome|"
        +"愛してる=aishiteru|愛して=aishite|愛し=aishi|愛する=aisuru|"
        +"花びら=hanabira|できない=dekinai|できる=dekiru|でき=deki|"
        +"想う=omou|想って=omotte|"
        +"始まって=hajimatte|始ま=hajima|終わらない=owaranai|"
        +"帰れない=kaerenai|行けない=ikenai|"
        +"会いたくて=aitakute|泣きたくて=nakitakute|"
        +"側=soba|隣=tonari|何もかも=nanimo kamo|羽根=hane";
        for(String e:d.split("\\|")){
            int eq=e.indexOf('=');
            if(eq>0){String k=e.substring(0,eq);
                KANJI.put(k,e.substring(eq+1).trim());
                if(k.length()>KANJI_MAX)KANJI_MAX=k.length();}
        }
    }
    /** Cocokkan kamus kanji terpanjang di posisi i; null bila tidak ada. */
    static String[] matchKanji(String s,int i){
        int max=Math.min(KANJI_MAX,s.length()-i);
        for(int len=max;len>=1;len--){
            String k=s.substring(i,i+len);
            String v=KANJI.get(k);
            if(v!=null)return new String[]{k,v};
        }
        return null;
    }
    /** Persen karakter kanji yang terkonversi kamus (0-100). */
    public static int kanjiCoverage(List<Line> lines){
        if(lines==null)return -1;
        long total=0,hit=0;
        for(Line l:lines){
            String t=l.text==null?"":l.text;
            int i=0;
            while(i<t.length()){
                char c=t.charAt(i);
                if(c>=0x4E00&&c<=0x9FFF){
                    String[] m=matchKanji(t,i);
                    if(m!=null){
                        int kc=0;
                        for(int j=0;j<m[0].length();j++){
                            char cc=m[0].charAt(j);
                            if(cc>=0x4E00&&cc<=0x9FFF)kc++;}
                        total+=kc;hit+=kc;i+=m[0].length();continue;
                    }
                    total++;i++;
                }else i++;
            }
        }
        if(total==0)return 100;
        return (int)Math.round(100.0*hit/total);
    }

    // ---------- Kana -> Romaji (Hepburn) ----------
    static final java.util.Map<String,String> KANA=new java.util.HashMap<>();
    static{
        String[][] pairs={
            {"きゃ","kya"},{"きゅ","kyu"},{"きょ","kyo"},{"しゃ","sha"},{"しゅ","shu"},{"しょ","sho"},
            {"ちゃ","cha"},{"ちゅ","chu"},{"ちょ","cho"},{"にゃ","nya"},{"にゅ","nyu"},{"にょ","nyo"},
            {"ひゃ","hya"},{"ひゅ","hyu"},{"ひょ","hyo"},{"みゃ","mya"},{"みゅ","myu"},{"みょ","myo"},
            {"りゃ","rya"},{"りゅ","ryu"},{"りょ","ryo"},{"ぎゃ","gya"},{"ぎゅ","gyu"},{"ぎょ","gyo"},
            {"じゃ","ja"},{"じゅ","ju"},{"じょ","jo"},{"ぢゃ","ja"},{"ぢゅ","ju"},{"ぢょ","jo"},
            {"びゃ","bya"},{"びゅ","byu"},{"びょ","byo"},{"ぴゃ","pya"},{"ぴゅ","pyu"},{"ぴょ","pyo"},
            {"ふぁ","fa"},{"ふぃ","fi"},{"ふぇ","fe"},{"ふぉ","fo"},{"うぃ","wi"},{"うぇ","we"},
            {"てぃ","ti"},{"でぃ","di"},{"とぅ","tu"},{"どぅ","du"},{"しぇ","she"},{"ちぇ","che"},
            {"じぇ","je"},{"つぁ","tsa"},{"つぃ","tsi"},{"つぇ","tse"},{"つぉ","tso"},
            {"ゔぁ","va"},{"ゔぃ","vi"},{"ゔ","vu"},{"ゔぇ","ve"},{"ゔぉ","vo"},
            {"あ","a"},{"い","i"},{"う","u"},{"え","e"},{"お","o"},
            {"か","ka"},{"き","ki"},{"く","ku"},{"け","ke"},{"こ","ko"},
            {"さ","sa"},{"し","shi"},{"す","su"},{"せ","se"},{"そ","so"},
            {"た","ta"},{"ち","chi"},{"つ","tsu"},{"て","te"},{"と","to"},
            {"な","na"},{"に","ni"},{"ぬ","nu"},{"ね","ne"},{"の","no"},
            {"は","ha"},{"ひ","hi"},{"ふ","fu"},{"へ","he"},{"ほ","ho"},
            {"ま","ma"},{"み","mi"},{"む","mu"},{"め","me"},{"も","mo"},
            {"や","ya"},{"ゆ","yu"},{"よ","yo"},
            {"ら","ra"},{"り","ri"},{"る","ru"},{"れ","re"},{"ろ","ro"},
            {"わ","wa"},{"ゐ","wi"},{"ゑ","we"},{"を","wo"},
            {"が","ga"},{"ぎ","gi"},{"ぐ","gu"},{"げ","ge"},{"ご","go"},
            {"ざ","za"},{"じ","ji"},{"ず","zu"},{"ぜ","ze"},{"ぞ","zo"},
            {"だ","da"},{"ぢ","ji"},{"づ","zu"},{"で","de"},{"ど","do"},
            {"ば","ba"},{"び","bi"},{"ぶ","bu"},{"べ","be"},{"ぼ","bo"},
            {"ぱ","pa"},{"ぴ","pi"},{"ぷ","pu"},{"ぺ","pe"},{"ぽ","po"},
            {"ぁ","a"},{"ぃ","i"},{"ぅ","u"},{"ぇ","e"},{"ぉ","o"},
            {"ゃ","ya"},{"ゅ","yu"},{"ょ","yo"},{"ゎ","wa"}};
        for(String[] pr:pairs)KANA.put(pr[0],pr[1]);
    }
    /** Konversi kana (hiragana/katakana) ke romaji Hepburn.
        Kanji dan teks Latin dibiarkan apa adanya. っ menggandakan
        konsonan berikutnya, ー memanjangkan vokal, ん jadi n (n' sebelum
        vokal/y). Spasi disisipkan di batas kanji-romaji agar terbaca. */
    public static String kanaToRomaji(String text){
        if(text==null||text.isEmpty())return text==null?"":text;
        // katakana -> hiragana (ー tetap)
        StringBuilder norm=new StringBuilder();
        for(int i=0;i<text.length();i++){char c=text.charAt(i);
            if(c>=0x30A1&&c<=0x30F6)c=(char)(c-0x60);
            norm.append(c);}
        String s=norm.toString();
        StringBuilder out=new StringBuilder();
        int i=0;
        while(i<s.length()){
            char c=s.charAt(i);
            if(c=='っ'){
                // gandakan konsonan kana berikutnya
                String next=peekKana(s,i+1);
                if(next!=null&&next.length()>0){
                    char f=next.charAt(0);
                    if(next.startsWith("ch"))out.append('t');
                    else if("bcdfghjklmnpqrstvwz".indexOf(f)>=0)out.append(f);
                }
                i++;continue;
            }
            if(c=='ー'){
                // panjangkan vokal terakhir
                for(int j=out.length()-1;j>=0;j--){
                    char v=out.charAt(j);
                    if("aiueo".indexOf(v)>=0){out.append(v);break;}
                    if(v==' ')break;
                }
                i++;continue;
            }
            if(c=='ん'){
                String next=peekKana(s,i+1);
                out.append('n');
                if(next!=null&&next.length()>0&&"aiueoy".indexOf(next.charAt(0))>=0)out.append('\'');
                i++;continue;
            }

            // kamus kanji terpanjang dulu (termasuk okurigana di entri)
            String[] km=matchKanji(s,i);
            if(km!=null){
                if(out.length()>0&&out.charAt(out.length()-1)!=' ')out.append(' ');
                out.append(km[1]);
                i+=km[0].length();
                // spasi sesudah kata kanji bila berikutnya kana/kanji
                if(i<s.length()){
                    char nx=s.charAt(i);
                    if((nx>=0x3040&&nx<=0x30FF)||(nx>=0x4E00&&nx<=0x9FFF))out.append(' ');
                }
                continue;
            }
            String[][] common={{"ように","you ni"},{"だけど","dakedo"},{"だけ","dake"},
                {"だった","datta"},{"ください","kudasai"},{"ありがとう","arigatou"},
                {"ございます","gozaimasu"},{"ずっと","zutto"},{"いつも","itsumo"},
                {"きっと","kitto"},{"もっと","motto"},{"ちょっと","chotto"},
                {"さよなら","sayonara"},{"けれど","keredo"},{"けど","kedo"},
                {"ので","node"},{"のに","noni"},{"から","kara"},{"まで","made"},
                {"して","shite"},{"いる","iru"},{"いたい","itai"}};
            boolean matched=false;
            for(String[] w:common){
                if(s.startsWith(w[0],i)){
                    if(out.length()>0&&out.charAt(out.length()-1)!=' ')out.append(' ');
                    out.append(w[1]).append(' ');i+=w[0].length();matched=true;break;}
            }
            if(matched)continue;
            String two=i+1<s.length()?KANA.get(s.substring(i,i+2)):null;
            if(two!=null){appendRomaji(out,two);i+=2;continue;}
            String one=KANA.get(String.valueOf(c));
            if(one!=null){
                boolean particle="はがにへをも".indexOf(c)>=0;
                char prevOrig=i>0?text.charAt(i-1):0;
                char nextOrig=i+1<s.length()?s.charAt(i+1):0;
                boolean prevKanjiKata=(prevOrig>=0x4E00&&prevOrig<=0x9FFF)
                    ||(prevOrig>=0x30A0&&prevOrig<=0x30FF);
                // partikel sesudah kanji/katakana hanya bila kata berikutnya
                // mulai (kanji/tanda baca/akhir) -- bukan okurigana (広がる)
                boolean boundary=nextOrig==0||(nextOrig>=0x4E00&&nextOrig<=0x9FFF)
                    ||"、。！？」』 ".indexOf(nextOrig)>=0;
                boolean spaceAround=(particle&&prevKanjiKata&&boundary)
                    ||(c=='を'&&out.length()>0);
                if(spaceAround&&out.length()>0&&out.charAt(out.length()-1)!=' ')out.append(' ');
                appendRomaji(out,one);
                if(spaceAround&&nextOrig!=0)out.append(' ');
                i++;continue;}
            // kanji / Latin / tanda baca: apa adanya
            if(c>=0x4E00&&c<=0x9FFF&&out.length()>0){
                char last=out.charAt(out.length()-1);
                if(last>='a'&&last<='z')out.append(' ');
            }
            out.append(c);i++;
        }
        String r=out.toString().replaceAll(" +"," ").trim();
        // kapitalkan huruf Latin pertama
        for(int j=0;j<r.length();j++){
            char c=r.charAt(j);
            if(c>='a'&&c<='z')return r.substring(0,j)+Character.toUpperCase(c)+r.substring(j+1);
            if(c>=0x4E00&&c<=0x9FFF)break;
        }
        return r;
    }
    static void appendRomaji(StringBuilder out,String romaji){
        if(out.length()>0){
            char last=out.charAt(out.length()-1);
            if(last>=0x4E00&&last<=0x9FFF)out.append(' ');
        }
        out.append(romaji);
    }
    static String peekKana(String s,int i){
        if(i>=s.length())return null;
        if(i+1<s.length()){String t=KANA.get(s.substring(i,i+2));if(t!=null)return t;}
        return KANA.get(String.valueOf(s.charAt(i)));
    }

    public static List<Line> fetch(String title,String artist) throws Exception {
        return fetch(title,artist,0);
    }
    public static List<Line> fetch(String title,String artist,long durationMs) throws Exception {
        String[] ca=cleanTitleArtist(title,artist);
        String clean=ca[0],art=ca[1];
        List<String> urls=new ArrayList<>();
        if(!art.isEmpty())
            urls.add("https://lrclib.net/api/search?track_name="+Net.enc(clean)+"&artist_name="+Net.enc(art));
        urls.add("https://lrclib.net/api/search?q="+Net.enc((art+" "+clean).trim()));
        if(!art.isEmpty())urls.add("https://lrclib.net/api/search?track_name="+Net.enc(clean));
        String plain=null;
        for(String q:urls){
            JSONArray arr;
            try{arr=new JSONArray(Net.get(q));}catch(Exception e){continue;}
            String bestSynced=null;long bestDiff=Long.MAX_VALUE;
            for(int i=0;i<arr.length();i++){
                JSONObject o=arr.getJSONObject(i);
                if(!o.isNull("syncedLyrics")&&o.getString("syncedLyrics").length()>10){
                    long diff=durationMs>0?Math.abs(o.optLong("duration",0)*1000-durationMs):i;
                    if(diff<bestDiff){bestDiff=diff;bestSynced=o.getString("syncedLyrics");}
                }
                if(plain==null&&!o.isNull("plainLyrics"))plain=o.getString("plainLyrics");
            }
            if(bestSynced!=null)return parse(bestSynced);
        }
        if(plain!=null){List<Line> l=new ArrayList<>();for(String s:plain.split("\n"))l.add(new Line(-1,s));return l;}
        return null;
    }
    public static List<Line> parse(String lrc){
        List<Line> out=new ArrayList<>();
        Pattern p=Pattern.compile("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\](.*)");
        for(String s:lrc.split("\n")){
            Matcher m=p.matcher(s.trim());
            if(m.matches()){
                long t=(long)(Integer.parseInt(m.group(1))*60000+Double.parseDouble(m.group(2))*1000);
                out.add(new Line(t,m.group(3).trim()));
            }
        }
        Collections.sort(out,(a,b)->Long.compare(a.time,b.time));
        return out;
    }
    /** Indeks baris aktif pada posisi ms (binary search), -1 bila belum mulai. */
    public static int activeIndex(List<Line> lines,long posMs){
        int lo=0,hi=lines.size()-1,idx=-1;
        while(lo<=hi){int mid=(lo+hi)/2;
            if(lines.get(mid).time>=0&&lines.get(mid).time<=posMs){idx=mid;lo=mid+1;}
            else hi=mid-1;}
        return idx;
    }
}
