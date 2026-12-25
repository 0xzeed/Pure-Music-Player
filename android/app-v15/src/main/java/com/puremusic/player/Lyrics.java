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
            return t!=null&&looksRomaji(t);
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
                if(!looksRomaji(o.syncedLyrics))continue;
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
    /** Ketat (v15, sama PC): partikel Jepang dominan, kata Inggris umum
        hampir tidak ada. Kandidat terjemahan Inggris ditolak mutlak. */
    public static boolean looksRomaji(String t){
        if(t==null||hasKana(t)||hasKanji(t))return false;
        String[] words=t.toLowerCase(Locale.US).replaceAll("[^a-z' ]"," ").split("\\s+");
        java.util.Set<String> part=new java.util.HashSet<>(Arrays.asList(
            "wa","wo","ni","no","ga","de","mo","ka","yo","ne","kara","made","he","to"));
        java.util.Set<String> jp=new java.util.HashSet<>(Arrays.asList(
            "kimi","boku","watashi","ai","yoru","sora","hoshi","yume","kokoro","sekai","hito",
            "toki","ima","mou","mata","zutto","kitto","itsumo","sayonara","arigatou","dakara",
            "soshite","demo","nani","dare","koto","mono","suki","hitori","futari","kono","sono",
            "ano","koko","soko","doko","naze","dou","sou","hai","ie","uta","koe","namida","hikari"));
        java.util.Set<String> en=new java.util.HashSet<>(Arrays.asList(
            "the","and","you","your","yours","i'm","i","me","my","we","our","he","she","they",
            "it","its","this","that","with","without","for","from","just","when","until","will",
            "would","can","could","don't","can't","won't","is","are","was","were","be","been",
            "have","has","had","not","but","if","so","all","one","love","night","heart","world"));
        int n=0,particles=0,j=0,e=0;
        for(String w:words){if(w.isEmpty())continue;n++;
            if(part.contains(w)){particles++;j++;}
            else if(jp.contains(w))j++;
            if(en.contains(w))e++;}
        if(n<8)return false;
        if(e>=4&&e>=j*0.5)return false;
        if(e>=4&&(double)e/n>=0.08)return false;
        return particles>=4&&j>=8&&(double)j/n>=0.12;
    }
    /** Cache lama yang romajinya ternyata Inggris diganti konversi lokal. */
    public static Bundle sanitize(Bundle b){
        if(b==null||b.original==null||!b.japanese)return b;
        StringBuilder sb=new StringBuilder();
        if(b.romaji!=null)for(Line l:b.romaji)sb.append(l.text).append(' ');
        if(b.romaji==null||b.romaji.isEmpty()||!looksRomaji(sb.toString())){
            // romaji lokal hasil konversi memang lolos looksRomaji umumnya;
            // bila baris sedikit, tetap pakai lokal agar tidak tampil Inggris
            b.romaji=toRomajiLines(b.original);
            b.romajiFromLrclib=false;b.romajiPercent=kanjiCoverage(b.original);
        }
        return b;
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
            if(looksRomaji(c[0]))romCand=true;}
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
                if(!looksRomaji(c[0]))continue;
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
        +"側=soba|隣=tonari|何もかも=nanimo kamo|羽根=hane|"
        // tambahan: kata screenshot + okurigana + kana umum (sama PC)
        +"ありがとうございました=arigatou gozaimashita|見つけてあげられない=mitsukete agerarenai|おはようございます=ohayou gozaimasu|"
        +"世界の終わりまで=sekai no owari made|乗り越えられない=norikoerarenai|抱きしめてくれた=dakishimete kureta|抱きしめてくれる=dakishimete kureru|"
        +"抱きしめてほしい=dakishimete hoshii|生まれ変わりたい=umarekawaritai|見つけてあげたい=mitsukete agetai|あなたのことが=anata no koto ga|"
        +"あなたのことを=anata no koto wo|おやすみなさい=oyasumi nasai|傷つけたくない=kizutsuketakunai|彷徨っていたら=samayotte itara|"
        +"手を取り合って=te wo toriatte|抱きしめられた=dakishimerareta|止まっていたら=tomatte itara|生まれ変わって=umarekawatte|"
        +"終わりたくない=owaritakunai|見つけてあげる=mitsukete ageru|見つけてくれた=mitsukete kureta|見つけてくれる=mitsukete kureru|"
        +"見つけてほしい=mitsukete hoshii|見つけられない=mitsukerarenai|あげられない=agerarenai|あなただけが=anata dake ga|あなただけに=anata dake ni|"
        +"あなただけの=anata dake no|あなただけを=anata dake wo|あなたのこと=anata no koto|お願いします=onegai shimasu|お願いだから=onegai dakara|"
        +"かもしれない=kamo shirenai|こぼれ落ちて=koboreochite|こぼれ落ちる=koboreochiru|ごめんなさい=gomen nasai|ずっとずっと=zutto zutto|"
        +"たくさんある=takusan aru|たくさんいる=takusan iru|ちょっとだけ=chotto dake|もっともっと=motto motto|メロディーが=merodii ga|"
        +"一人ぼっちで=hitori bocchi de|一緒にいたい=issho ni itai|一緒にいよう=issho ni iyou|世界の終わり=sekai no owari|会いたかった=aitakatta|"
        +"会いたくない=aitakunai|伝わり続けて=tsutawari tsuzukete|伝わり続ける=tsutawari tsuzukeru|信じられない=shinjirarenai|"
        +"優しくなって=yasashiku natte|冷たくなって=tsumetaku natte|助けられない=tasukerarenai|夢中になって=muchuu ni natte|"
        +"大好きだった=daisuki datta|嬉しくなって=ureshiku natte|寂しくなって=sabishiku natte|帰りたかった=kaeritakatta|"
        +"広がり続けて=hirogari tsuzukete|広がり続ける=hirogari tsuzukeru|強くなりたい=tsuyoku naritai|彷徨っていた=samayotte ita|"
        +"忘れられない=wasurerarenai|思い出したい=omoidashitai|思い出せない=omoidasenai|悲しくなって=kanashiku natte|手を伸ばした=te wo nobashita|"
        +"手を伸ばして=te wo nobashite|手を取り合う=te wo toriau|手を離さない=te wo hanasanai|抱きしめたい=dakishimetai|暖かくなって=atatakaku natte|"
        +"楽しくなって=tanoshiku natte|止まっていた=tomatte ita|止まっている=tomatte iru|止まってたら=tomattetara|決まっている=kimatte iru|"
        +"浮かび上がる=ukabiagaru|温かくなって=atatakaku natte|無くならない=naku naranai|生きていたい=ikite itai|生まれ変わる=umarekawaru|"
        +"眩しくなって=mabushiku natte|知りたかった=shiritakatta|終わらせたい=owarasetai|終わらせない=owarasenai|繋がっている=tsunagatte iru|"
        +"聞いてくれた=kiite kureta|聞いてくれる=kiite kureru|聞いてほしい=kiite hoshii|自分らしくて=jibun rashikute|苦しくなって=kurushiku natte|"
        +"行きたかった=ikitakatta|見つからない=mitsukaranai|見つけ出して=mitsukedashite|覚えられない=oboerarenai|触れられない=furerarenai|"
        +"言いたかった=iitakatta|超えられない=koerarenai|輝かなかった=kagayakanakatta|離したくない=hanashitakunai|離れたかった=hanaretakatta|"
        +"離れたくない=hanaretakunai|頑張っていた=ganbatte ita|頑張っている=ganbatte iru|駆け上がって=kakeagatte|あなたから=anata kara|"
        +"あなただけ=anata dake|あなたまで=anata made|ありがとう=arigatou|いつまでも=itsu made mo|いなかった=inakatta|きらめいて=kirameite|"
        +"くださいね=kudasai ne|さようなら=sayounara|ざわめいて=zawameite|しなければ=shinakereba|てしまった=te shimatta|ときめいた=tokimeita|"
        +"ときめいて=tokimeite|どうやって=dou yatte|なっていた=natte ita|まだまだだ=mada mada da|もらえない=moraenai|メロディー=merodii|"
        +"一人ぼっち=hitori bocchi|一緒だった=issho datta|一緒にいた=issho ni ita|一緒にいる=issho ni iru|乗り越えた=norikoeta|乗り越えて=norikoete|"
        +"乗り越える=norikoeru|二人きりで=futari kiri de|会いたいの=aitai no|会いたくて=aitakute|伝え続けて=tsutae tsuzukete|"
        +"伝え続ける=tsutae tsuzukeru|伝わらない=tsutawaranai|信じ続けて=shinji tsuzukete|信じ続ける=shinji tsuzukeru|僕のことが=boku no koto ga|"
        +"僕のことを=boku no koto wo|優しくなる=yasashiku naru|光り続けて=hikari tsuzukete|光り続ける=hikari tsuzukeru|冷たくなる=tsumetaku naru|"
        +"分かってる=wakatteru|分からない=wakaranai|助け続けて=tasuke tsuzukete|助け続ける=tasuke tsuzukeru|叫び続けて=sakebi tsuzukete|"
        +"叫び続ける=sakebi tsuzukeru|君のことが=kimi no koto ga|君のことを=kimi no koto wo|吹き抜けて=fukinukete|吹き抜ける=fukinukeru|"
        +"吹き続けて=fuki tsuzukete|吹き続ける=fuki tsuzukeru|咲き続けて=saki tsuzukete|咲き続ける=saki tsuzukeru|咲き誇って=sakihokotte|"
        +"夢みたいな=yume mitai na|夢みたいに=yume mitai ni|夢中だった=muchuu datta|夢中になる=muchuu ni naru|大切だった=taisetsu datta|"
        +"好きだった=suki datta|好きなのに=suki na noni|始まらない=hajimaranai|嫌いだった=kirai datta|嬉しくなる=ureshiku naru|"
        +"守り続けて=mamori tsuzukete|守り続ける=mamori tsuzukeru|寂しくなる=sabishiku naru|寒くなって=samuku natte|寝られない=nerarenai|"
        +"届き続けて=todoki tsuzukete|届き続ける=todoki tsuzukeru|帰りたくて=kaeritakute|広がりたい=hirogaritai|弱くなって=yowaku natte|"
        +"強くなって=tsuyoku natte|忘れ続けて=wasure tsuzukete|忘れ続ける=wasure tsuzukeru|思い出した=omoidashita|思い出して=omoidashite|"
        +"思い続けて=omoi tsuzukete|思い続ける=omoi tsuzukeru|悲しくなる=kanashiku naru|想い続けて=omoi tsuzukete|想い続ける=omoi tsuzukeru|"
        +"愛おしくて=itooshikute|愛していた=aishite ita|愛している=aishite iru|愛し合って=aishiatte|愛し続けて=aishi tsuzukete|"
        +"愛し続ける=aishi tsuzukeru|懐かしくて=natsukashikute|手を伸ばす=te wo nobasu|手を繋いだ=te wo tsunaida|手を繋いで=te wo tsunaide|"
        +"手を繋ごう=te wo tsunagou|手を離して=te wo hanashite|手を離れた=te wo hanareta|抱きしめて=dakishimete|抱きしめる=dakishimeru|"
        +"探している=sagashite iru|探し続けて=sagashi tsuzukete|探し続ける=sagashi tsuzukeru|握りしめた=nigirishimeta|握りしめて=nigirishimete|"
        +"握りしめる=nigirishimeru|揺れ続けて=yure tsuzukete|揺れ続ける=yure tsuzukeru|散りゆいて=chiri yuite|散り続けて=chiri tsuzukete|"
        +"散り続ける=chiri tsuzukeru|暑くなって=atsuku natte|暖かくなる=atatakaku naru|最後の最後=saigo no saigo|月明かりに=tsukiakari ni|"
        +"未来へ続く=mirai e tsuzuku|本当のこと=hontou no koto|来たかった=kitakatta|来られない=korarenai|楽しくなる=tanoshiku naru|"
        +"欲しかった=hoshikatta|欲しがって=hoshigatte|欲しくない=hoshikunai|歌い出して=utaidashite|歌い続けて=utai tsuzukete|"
        +"歌い続ける=utai tsuzukeru|止まってた=tomatte ta|止まってる=tomatteru|止まらない=tomaranai|止まりたい=tamaritai|止まれない=tomarenai|"
        +"歩き出して=arukidashite|歩き続けて=aruki tsuzukete|歩き続ける=aruki tsuzukeru|死に続けて=shini tsuzukete|死に続ける=shini tsuzukeru|"
        +"決まってる=kimatteru|沈み続けて=shizumi tsuzukete|沈み続ける=shizumi tsuzukeru|沈んでいく=shizunde iku|沈んでゆく=shizunde yuku|"
        +"泡のように=awa no you ni|泣いていた=naite ita|泣きたくて=nakitakute|泣きながら=nakinagara|泣き続けて=naki tsuzukete|"
        +"泣き続ける=naki tsuzukeru|流れていく=nagarete iku|流れてゆく=nagarete yuku|流れ続けて=nagare tsuzukete|流れ続ける=nagare tsuzukeru|"
        +"消えていく=kiete iku|消えてゆく=kiete yuku|消え去って=kiesatte|温かくなる=atatakaku naru|溢れ出して=afuredashite|溢れ続けて=afure tsuzukete|"
        +"溢れ続ける=afure tsuzukeru|溶けていく=tokete iku|溶けてゆく=tokete yuku|溶け出して=tokedashite|無くなった=naku natta|無くなって=naku natte|"
        +"熱くなって=atsuku natte|特別だった=tokubetsu datta|生きていく=ikite iku|生きていた=ikite ita|生きている=ikite iru|生きてゆく=ikite yuku|"
        +"生き続けて=iki tsuzukete|生き続ける=iki tsuzukeru|生まれたい=umaretai|痛くなって=itaku natte|真っ暗闇に=makkurayami ni|"
        +"真っ直ぐに=massugu ni|眠り続けて=nemuri tsuzukete|眠り続ける=nemuri tsuzukeru|眩しくなる=mabushiku naru|知っていた=shitte ita|"
        +"知っている=shitte iru|知りたくて=shiritakute|祈り続けて=inori tsuzukete|祈り続ける=inori tsuzukeru|私のことが=watashi no koto ga|"
        +"私のことを=watashi no koto wo|笑い合って=waraiatte|終わらない=owaranai|終わりまで=owari made|続いていく=tsuzuite iku|"
        +"続いている=tsuzuite iru|続いてゆく=tsuzuite yuku|綺麗だった=kirei datta|繋がってる=tsunagatteru|聞こえてる=kikoeteru|聞こえない=kikoenai|"
        +"自分らしい=jibun rashii|自分らしく=jibun rashiku|舞い上がる=mai agaru|舞い落ちて=mai ochite|舞い落ちる=mai ochiru|苦しくなる=kurushiku naru|"
        +"行きたくて=ikitakute|見たかった=mitakatta|見たくない=mitakunai|見つかった=mitsukatta|見つけたい=mitsuketai|見つけ出す=mitsukedasu|"
        +"見てくれた=mite kureta|見てくれる=mite kureru|見てほしい=mite hoshii|見下ろして=mioroshite|覚えている=oboete iru|触れ合って=fureatte|"
        +"言いたくて=iitakute|走り出して=hashiridashite|走り続けて=hashiri tsuzukete|走り続ける=hashiri tsuzukeru|踊り出して=odoridashite|"
        +"輝き続けて=kagayaki tsuzukete|輝き続ける=kagayaki tsuzukeru|近くにいた=chikaku ni ita|近くにいて=chikaku ni ite|"
        +"近くにいる=chikaku ni iru|閉ざされた=tozasareta|閉じ続けて=toji tsuzukete|閉じ続ける=toji tsuzukeru|開いたドア=hiraita doa|"
        +"開き続けて=hiraki tsuzukete|開き続ける=hiraki tsuzukeru|降り出して=furidashite|降り注いで=furi sosoide|降り続けて=furi tsuzukete|"
        +"降り続ける=furi tsuzukeru|離れたくて=hanaretakute|雨上がりに=ameagari ni|震え続けて=fure tsuzukete|震え続ける=fure tsuzukeru|"
        +"響き続けて=hibiki tsuzukete|響き続ける=hibiki tsuzukeru|頑張ってた=ganbatte ta|頑張ってる=ganbatteru|頑張りたい=ganbaritai|"
        +"頑張れない=ganbarenai|願い続けて=negai tsuzukete|願い続ける=negai tsuzukeru|風に乗って=kaze ni notte|飛び立って=tobitatte|"
        +"飛び続けて=tobi tsuzukete|飛び続ける=tobi tsuzukeru|駆け上がる=kakeagaru|駆け出して=kakedashite|駆け寄って=kakeyotte|駆け抜けて=kakenukete|"
        +"駆け抜ける=kakenukeru|鳴らしたい=narashitai|鳴り続けて=nari tsuzukete|鳴り続ける=nari tsuzukeru|鳴り響いて=nari hibiite|あげたい=agetai|"
        +"あなたが=anata ga|あなたに=anata ni|あなたの=anata no|あなたへ=anata e|あなたを=anata wo|いつかは=itsuka wa|いつでも=itsu demo|"
        +"いつまで=itsu made|おはよう=ohayou|おやすみ=oyasumi|お願いだ=onegai da|お願いね=onegai ne|きっとだ=kitto da|きっとね=kitto ne|"
        +"きらめき=kirameki|きらめく=kirameku|ください=kudasai|くれない=kurenai|けれども=keredomo|こぼれた=koboreta|こぼれて=koborete|こぼれる=koboreru|"
        +"ごめんね=gomen ne|させない=sasenai|さよなら=sayonara|ざわめき=zawameki|ざわめく=zawameku|しなきゃ=shinakya|じゃった=jatta|"
        +"そよ風に=soyokaze ni|たかった=takatta|たくさん=takusan|たくない=takunai|ちゃった=chatta|ちょっと=chotto|ていたら=te itara|てしまう=te shimau|"
        +"できない=dekinai|でしょう=deshou|ときめき=tokimeki|ときめく=tokimeku|どうして=doushite|どこかで=dokoka de|どこかへ=dokoka e|"
        +"どこでも=doko demo|どこにも=doko ni mo|どこへも=doko e mo|どれだけ=dore dake|どんなに=donna ni|なかった=nakatta|なければ=nakereba|"
        +"なってる=natteru|ならない=naranai|まだまだ=mada mada|みたいだ=mitai da|みたいな=mitai na|みたいに=mitai ni|もう一度=mou ichido|"
        +"もう少し=mou sukoshi|もらえる=moraeru|やっぱり=yappari|われわれ=wareware|バイバイ=baibai|リズムが=rizumu ga|一人だけ=hitori dake|"
        +"一度だけ=ichido dake|世界中で=sekaijuu de|二人きり=futari kiri|二人だけ=futari dake|今日から=kyou kara|今日まで=kyou made|会いたい=aitai|"
        +"会えない=aenai|会わない=awanai|伝えたい=tsutaetai|伝えよう=tsutaeyou|伝わって=tsutawatte|何よりも=nani yori mo|何度でも=nando demo|"
        +"信じたい=shinjitai|信じてる=shinjiteru|側にいた=soba ni ita|側にいて=soba ni ite|側にいる=soba ni iru|傷ついた=kizutsuita|"
        +"傷ついて=kizutsuite|傷つける=kizutsukeru|僕だけが=boku dake ga|僕だけに=boku dake ni|僕だけの=boku dake no|僕だけを=boku dake wo|"
        +"僕のこと=boku no koto|優しくて=yasashikute|光の中へ=hikari no naka e|光りたい=hikaritai|冷たくて=tsumetakute|出会いが=deai ga|"
        +"出会いを=deai wo|出会えた=deaeta|出会った=deatta|出会って=deatte|分かった=wakatta|分かって=wakatte|切なくて=setsunakute|助けたい=tasuketai|"
        +"叫びたい=sakebitai|向こうで=mukou de|向こうに=mukou ni|向こうへ=mukou e|向こう側=mukou gawa|向日葵が=himawari ga|君だけが=kimi dake ga|"
        +"君だけに=kimi dake ni|君だけの=kimi dake no|君だけを=kimi dake wo|君のこと=kimi no koto|吹きたい=fukitai|告白して=kokuhaku shite|"
        +"告白する=kokuhaku suru|咲きたい=sakitai|咲き誇る=sakihokoru|嘘つきが=usotsuki ga|夕暮れに=yuugure ni|夕焼けに=yuuyake ni|"
        +"夜明け前=yoake mae|夢の中へ=yume no naka e|夢みたい=yume mitai|夢追い人=yume oibito|大好きだ=daisuki da|好きな人=suki na hito|"
        +"始まった=hajimatta|始まって=hajimatte|始めたい=hajimetai|嬉しくて=ureshikute|守りたい=mamoritai|守れない=mamorenai|寂しくて=sabishikute|"
        +"寒くなる=samuku naru|寝れない=nerenai|少しずつ=sukoshi zutsu|少しだけ=sukoshi dake|居場所が=ibasho ga|居場所に=ibasho ni|"
        +"居場所は=ibasho wa|居場所を=ibasho wo|届かない=todokanai|届けたい=todoketai|届けよう=todokeyou|帰りたい=kaeritai|帰り道で=kaerimichi de|"
        +"帰れない=kaerenai|広がった=hirogatta|広がって=hirogatte|広げたい=hirogetai|弱くなる=yowaku naru|強くなる=tsuyoku naru|彷徨った=samayotta|"
        +"彷徨って=samayotte|彼方から=kanata kara|微笑んで=hohoende|心の中へ=kokoro no naka e|忘れたい=wasuretai|忘れない=wasurenai|"
        +"忘れ物が=wasuremono ga|怖くない=kowakunai|思いたい=omoitai|思い出が=omoide ga|思い出す=omoidasu|思い出に=omoide ni|思い出の=omoide no|"
        +"思い出を=omoide wo|思えない=omoenai|思わない=omowanai|悲しくて=kanashikute|想いたい=omoitai|想えない=omoenai|愛おしい=itooshii|"
        +"愛おしさ=itooshisa|愛したい=aishitai|愛してた=aishite ta|愛してる=aishiteru|愛し合う=aishiau|愛せない=aisenai|懐かしい=natsukashii|"
        +"懐かしさ=natsukashisa|戻りたい=modoritai|戻れない=modorenai|手を繋ぐ=te wo tsunagu|手を離す=te wo hanasu|探したい=sagashitai|"
        +"探してる=sagashiteru|揺らいだ=yuraida|揺れたい=yuretai|救われた=sukuwareta|散りたい=chiritai|散りゆき=chiri yuki|散りゆく=chiri yuku|"
        +"明日まで=ashita made|暑くなる=atsuku naru|暖かくて=atatakakute|最後まで=saigo made|月明かり=tsukiakari|来たくて=kitakute|来れない=korenai|"
        +"楽しくて=tanoshikute|楽しみに=tanoshimi ni|欲しくて=hoshikute|歌いたい=utaitai|歌い出す=utaidasu|歌えない=utaenai|止まった=tomatta|"
        +"止まって=tomatte|歩きたい=arukitai|歩き出す=arukidasu|死なない=shinanai|死にたい=shinitai|殺したい=koroshitai|殺せない=korosenai|"
        +"永遠まで=ei'en made|沈みたい=shizumitai|泣いてる=naiteru|泣かない=nakanai|泣きたい=nakitai|泳ぎたい=oyogitai|流れたい=nagaretai|"
        +"流れ出す=nagaredasu|流れ星に=nagareboshi ni|浮かんだ=ukanda|浮かんで=ukande|消えたい=kietai|消えてく=kiete iku|消えない=kienai|"
        +"消え去る=kiesaru|消したい=keshitai|消せない=kesanai|溢れそう=afuresou|溢れたい=afuretai|溢れ出す=afuredasu|溶けたい=toketai|溶け出す=tokedasu|"
        +"無くした=nakushita|無くして=nakushite|無くなる=naku naru|煌めいた=kirameita|煌めいて=kirameite|熱くなる=atsuku naru|片思いが=kataomoi ga|"
        +"生きたい=ikitai|生きてる=ikiteru|生まれた=umareta|生まれて=umarete|生まれる=umareru|痛くなる=itaku naru|目覚めた=mezameta|目覚めて=mezamete|"
        +"目覚める=mezameru|真っ暗な=makkura na|真っ暗闇=makkurayami|真っ白な=masshiro na|真っ直ぐ=massugu|真っ赤な=makka na|真夜中に=mayonaka ni|"
        +"眠りたい=nemuritai|眠れない=nemurenai|眩しくて=mabushikute|知ってた=shitte ta|知ってる=shitteru|知らない=shiranai|知りたい=shiritai|"
        +"私だけが=watashi dake ga|私だけに=watashi dake ni|私だけの=watashi dake no|私だけを=watashi dake wo|私のこと=watashi no koto|"
        +"笑いたい=waraitai|笑い合う=waraiau|笑えない=waraenai|約束した=yakusoku shita|約束して=yakusoku shite|終わった=owatta|終わって=owatte|"
        +"続いてる=tsuzuiteru|続けたい=tsuzuketai|美しくて=utsukushikute|聞かない=kikanai|聞きたい=kikitai|聞こえた=kikoeta|聞こえて=kikoete|"
        +"聞こえる=kikoeru|胸騒ぎが=muna sawagi ga|花びらが=hanabira ga|花びらを=hanabira wo|苦しくて=kurushikute|虚しくて=munashikute|"
        +"行かない=ikanai|行きたい=ikitai|行き先は=ikisaki wa|行き場が=ikiba ga|行けない=ikenai|見えない=mienai|見たくて=mitakute|見つから=mitsukara|"
        +"見つけた=mitsuketa|見つけて=mitsukete|見つける=mitsukeru|見つめた=mitsumeta|見つめて=mitsumete|見つめる=mitsumeru|見ていた=mite ita|"
        +"見上げて=miagete|見上げる=miageru|見付けて=mitsukete|覚えたい=oboetai|覚えてる=oboeteru|触れたい=furetai|触れ合う=fureau|言いたい=iitai|"
        +"言えない=ienai|言ってた=itte ta|言わない=iwanai|誰よりも=dare yori mo|走りたい=hashiritai|走り出す=hashiridasu|起きたい=okitai|"
        +"踊りたい=odoritai|踊り出す=odoridasu|輝いてる=kagayaite iru|輝かない=kagayakanai|輝かなく=kagayakanaku|輝きたい=kagayakitai|"
        +"輝き出す=kagayaki dasu|辛かった=tsurakatta|迷ってる=mayotte iru|遠くから=tooku kara|遠くまで=tooku made|選べない=erabenai|"
        +"選んだ道=eranda michi|閉ざして=tozashite|閉じたい=tojitai|閉めたい=shimetai|開きたい=hirakitai|開けたい=aketai|闇の中へ=yami no naka e|"
        +"降りたい=furitai|降り出す=furidasu|降り注ぐ=furi sosogu|隣にいた=tonari ni ita|隣にいて=tonari ni ite|隣にいる=tonari ni iru|"
        +"離さない=hanasanai|離せない=hanasenai|離れたい=hanaretai|離れない=hanarenai|雨の日に=ame no hi ni|雨上がり=ameagari|"
        +"雪景色に=yukigeshiki ni|雲の上へ=kumo no ue e|震えたい=furetai|響きたい=hibikitai|響き渡る=hibiki wataru|頑張って=ganbatte|"
        +"頑張ろう=ganbarou|風に乗る=kaze ni noru|飛びたい=tobitai|飛び立つ=tobitatsu|飛べない=tobenai|駆け出す=kakedasu|駆け寄る=kakeyoru|"
        +"鳴らして=narashite|鳴りたい=naritai|鳴り響く=nari hibiku|あげて=agete|あげる=ageru|あそこ=asoko|あたし=atashi|あった=atta|あなた=anata|"
        +"あんな=anna|いたら=itara|いつか=itsuka|いつも=itsumo|いない=inai|いなく=inaku|いよう=iyou|いれば=ireba|お願い=onegai|きっと=kitto|くらい=kurai|"
        +"くれる=kureru|ぐらい=gurai|けれど=keredo|こんな=konna|ごめん=gomen|させて=sasete|させる=saseru|しない=shinai|しよう=shiyou|じゃう=jau|"
        +"すべて=subete|ずっと=zutto|そうだ=sou da|そよ風=soyokaze|そんな=sonna|たがる=tagaru|たくて=takute|だろう=darou|ちゃう=chau|ていた=te ita|"
        +"ている=te iru|てたの=te ta no|できた=dekita|できて=dekite|できる=dekiru|ところ=tokoro|どこか=dokoka|どこへ=doko e|どんな=donna|"
        +"なくて=nakute|なった=natta|なって=natte|なれる=nareru|なろう=narou|のです=no desu|はずだ=hazu da|ばかり=bakari|ほどに=hodo ni|みたい=mitai|"
        +"みんな=minna|もっと=motto|やっと=yatto|やはり=yahari|ようだ=you da|ような=you na|ように=you ni|らしい=rashii|られる=rareru|れたい=retai|"
        +"れない=rarenai|わけだ=wake da|わたし=watashi|んだね=nda ne|んだよ=nda yo|んです=ndesu|リズム=rizumu|一人で=hitori de|一度も=ichido mo|"
        +"一番星=ichibanboshi|一瞬で=isshun de|一瞬の=isshun no|一緒だ=issho da|一緒に=issho ni|一緒の=issho no|三人で=sannin de|"
        +"三日月=mikazuki|下さい=kudasai|世界が=sekai ga|世界で=sekai de|世界に=sekai ni|世界の=sekai no|世界へ=sekai e|世界を=sekai wo|"
        +"世界中=sekaijuu|二人で=futari de|二度と=nido to|今から=ima kara|今すぐ=ima sugu|今だけ=ima dake|今でも=ima demo|今まで=ima made|"
        +"今夜は=konya wa|今夜も=konya mo|今日の=kyou no|今日は=kyou wa|今日も=kyou mo|仲間が=nakama ga|仲間と=nakama to|仲間の=nakama no|"
        +"会える=aeru|会った=atta|会って=atte|伝えた=tsutaeta|伝えて=tsutaete|伝える=tsutaeru|伝わる=tsutawaru|何より=nani yori|何度も=nando mo|"
        +"信じた=shinjita|信じて=shinjite|信じる=shinjiru|傷つく=kizutsuku|僕から=boku kara|僕だけ=boku dake|僕まで=boku made|儚くて=hakanakute|"
        +"優しい=yasashii|優しく=yasashiku|優しさ=yasashisa|先生が=sensei ga|光った=hikatta|光って=hikatte|光の中=hikari no naka|"
        +"全てが=subete ga|全てに=subete ni|全てを=subete wo|全部が=zenbu ga|全部で=zenbu de|全部の=zenbu no|全部を=zenbu wo|再会が=saikai ga|"
        +"写真が=shashin ga|写真に=shashin ni|写真の=shashin no|写真を=shashin wo|冷たい=tsumetai|冷たく=tsumetaku|冷たさ=tsumetasa|出会い=deai|"
        +"出会う=deau|分かる=wakaru|切ない=setsunai|切なく=setsunaku|切なさ=setsunasa|初恋が=hatsukoi ga|初恋の=hatsukoi no|初雪が=hatsuyuki ga|"
        +"別れが=wakare ga|別れを=wakare wo|力強い=chikarazuyoi|力強く=chikarazuyoku|助けて=tasukete|助ける=tasukeru|勇気が=yuuki ga|"
        +"勇気の=yuuki no|勇気を=yuuki wo|友達が=tomodachi ga|友達と=tomodachi to|友達に=tomodachi ni|友達の=tomodachi no|叫んだ=sakenda|"
        +"叫んで=sakende|向こう=mukou|向日葵=himawari|君から=kimi kara|君だけ=kimi dake|君まで=kimi made|吹いた=fuita|吹いて=fuite|"
        +"告白が=kokuhaku ga|咲いた=saita|咲いて=saite|嘘つき=usotsuki|地球に=chikyuu ni|地球を=chikyuu wo|夏休み=natsuyasumi|夕方に=yuugata ni|"
        +"夕日に=yuuhi ni|夕暮れ=yuugure|夕焼け=yuuyake|夜明け=yoake|夜空に=yozora ni|夢から=yume kara|夢の中=yume no naka|夢まで=yume made|"
        +"夢中だ=muchuu da|夢中で=muchuu de|夢追い=yume oi|大きい=ookii|大きく=ookiku|大きな=ooki na|大事な=daiji na|大事に=daiji ni|"
        +"大人が=otona ga|大人に=otona ni|大人の=otona no|大切な=taisetsu na|大切に=taisetsu ni|太陽が=taiyou ga|太陽に=taiyou ni|"
        +"太陽の=taiyou no|太陽を=taiyou wo|失恋が=shitsuren ga|奇跡が=kiseki ga|奇跡に=kiseki ni|奇跡の=kiseki no|奇跡を=kiseki wo|"
        +"好きだ=suki da|好きで=suki de|好きな=suki na|始まり=hajimari|始まる=hajimaru|始めた=hajimeta|始めて=hajimete|始める=hajimeru|"
        +"嫌いだ=kirai da|嫌いな=kirai na|嬉しい=ureshii|嬉しく=ureshiku|嬉しさ=ureshisa|子供が=kodomo ga|子供に=kodomo ni|子供の=kodomo no|"
        +"季節が=kisetsu ga|季節に=kisetsu ni|季節の=kisetsu no|季節を=kisetsu wo|学校で=gakkou de|学校に=gakkou ni|守った=mamotta|"
        +"守って=mamotte|家族が=kazoku ga|家族と=kazoku to|家族に=kazoku ni|寂しい=sabishii|寂しく=sabishiku|寂しさ=sabishisa|寒くて=samukute|"
        +"寝たい=netai|小さい=chiisai|小さく=chiisaku|小さな=chiisa na|少女が=shoujo ga|少年が=shounen ga|居場所=ibasho|届いた=todoita|"
        +"届いて=todoite|届けて=todokete|届ける=todokeru|希望が=kibou ga|希望に=kibou ni|希望の=kibou no|希望を=kibou wo|帰った=kaetta|"
        +"帰って=kaette|帰り道=kaerimichi|広がる=hirogaru|広げて=hirogete|広げる=hirogeru|弱くて=yowakute|強くて=tsuyokute|彷徨い=samayoi|"
        +"彷徨う=samayou|彼女が=kanojo ga|彼女に=kanojo ni|彼女の=kanojo no|彼方で=kanata de|彼方に=kanata ni|彼方へ=kanata e|彼氏が=kareshi ga|"
        +"後ろに=ushiro ni|後ろの=ushiro no|後ろを=ushiro wo|微笑み=hohoemi|微笑む=hohoemu|心から=kokoro kara|心の中=kokoro no naka|"
        +"心の傷=kokoro no kizu|心の声=kokoro no koe|心の奥=kokoro no oku|心まで=kokoro made|心臓が=shinzou ga|忘れた=wasureta|"
        +"忘れて=wasurete|忘れる=wasureru|忘れ物=wasuremono|怖くて=kowakute|思い出=omoide|思った=omotta|思って=omotte|恋人が=koibito ga|"
        +"恋愛が=ren'ai ga|恐れて=osorete|恐れる=osoreru|悲しい=kanashii|悲しく=kanashiku|悲しみ=kanashimi|想った=omotta|想って=omotte|"
        +"愛して=aishite|愛し方=aishikata|愛する=aisuru|戻った=modotta|戻って=modotte|手紙が=tegami ga|手紙に=tegami ni|手紙の=tegami no|"
        +"手紙を=tegami wo|抱いて=daite|抱えた=kakaeta|抱えて=kakaete|抱える=kakaeru|探した=sagashita|探して=sagashite|探し物=sagashimono|"
        +"揺らぐ=yuragu|揺れた=yureta|揺れて=yurete|揺れる=yureru|故郷に=furusato ni|故郷の=furusato no|故郷へ=furusato e|救って=sukutte|"
        +"教室で=kyoushitsu de|教室に=kyoushitsu ni|散った=chitta|散って=chitte|文字が=moji ga|新しい=atarashii|新しく=atarashiku|"
        +"旋律が=senritsu ga|旋律に=senritsu ni|早くて=hayakute|明るい=akarui|明るく=akaruku|明るさ=akarusa|明日の=ashita no|明日は=ashita wa|"
        +"明日へ=ashita e|明日も=ashita mo|星屑に=hoshikuzu ni|昨夜は=yuube wa|昨日の=kinou no|昨日は=kinou wa|昨日も=kinou mo|時間が=jikan ga|"
        +"時間に=jikan ni|時間の=jikan no|時間を=jikan wo|暑くて=atsukute|暖かい=atatakai|暖かく=atatakaku|暖かさ=atatakasa|暗闇で=kurayami de|"
        +"暗闇に=kurayami ni|最初に=saisho ni|最初の=saisho no|最初は=saisho wa|最後に=saigo ni|最後の=saigo no|最後は=saigo wa|"
        +"月夜に=tsukiyo ni|有難う=arigatou|朝日に=asahi ni|朝焼け=asayake|未来が=mirai ga|未来に=mirai ni|未来の=mirai no|未来へ=mirai e|"
        +"未来を=mirai wo|本当だ=hontou da|本当に=hontou ni|本当の=hontou no|本当は=hontou wa|本音が=honne ga|本音を=honne wo|来たい=kitai|"
        +"来ない=konai|来よう=koyou|森の中=mori no naka|楽しい=tanoshii|楽しく=tanoshiku|楽しさ=tanoshisa|楽しみ=tanoshimi|欲しい=hoshii|"
        +"歌った=utatta|歌って=utatte|歌声が=utagoe ga|歌声に=utagoe ni|歌詞が=kashi ga|歌詞に=kashi ni|止めた=tometa|止めて=tomete|止める=tomeru|"
        +"歩いた=aruita|歩いて=aruite|死んだ=shinda|死んで=shinde|殺した=koroshita|殺して=koroshite|毎日が=mainichi ga|永遠に=ei'en ni|"
        +"永遠の=ei'en no|永遠を=ei'en wo|決めた=kimeta|決めて=kimete|決める=kimeru|沈んだ=shizunda|沈んで=shizunde|波音が=namioto ga|泣いた=naita|"
        +"泣いて=naite|泳いで=oyoide|流して=nagashite|流れた=nagareta|流れて=nagarete|流れる=nagareru|流れ星=nagareboshi|浮かぶ=ukabu|"
        +"海岸で=kaigan de|海辺で=umibe de|消えた=kieta|消えて=kiete|消える=kieru|消した=keshita|消して=keshite|深夜に=shin'ya ni|温かい=atatakai|"
        +"温かく=atatakaku|温かさ=atatakasa|満月に=mangetsu ni|溢れた=afureta|溢れて=afurete|溢れる=afureru|溶けた=toketa|溶けて=tokete|"
        +"溶ける=tokeru|無くす=nakusu|煌めき=kirameki|煌めく=kirameku|熱くて=atsukute|片思い=kataomoi|特別な=tokubetsu na|特別に=tokubetsu ni|"
        +"現在に=genzai ni|甘くて=amakute|生きた=ikita|生きて=ikite|生きる=ikiru|生き方=ikikata|痛くて=itakute|痛みを=itami wo|真っ暗=makkura|"
        +"真っ白=masshiro|真っ赤=makka|真夜中=mayonaka|真実が=shinjitsu ga|真実の=shinjitsu no|真実を=shinjitsu wo|眠くて=nemukute|"
        +"眠った=nemutta|眠って=nemutte|眩しい=mabushii|眩しく=mabushiku|眩しさ=mabushisa|瞬間に=shunkan ni|瞬間の=shunkan no|瞬間を=shunkan wo|"
        +"知った=shitta|知って=shitte|祈った=inotta|祈って=inotte|私から=watashi kara|私だけ=watashi dake|私まで=watashi made|秘密が=himitsu ga|"
        +"秘密に=himitsu ni|秘密の=himitsu no|秘密を=himitsu wo|空から=sora kara|空の上=sora no ue|空の下=sora no shita|空まで=sora made|"
        +"窓から=mado kara|笑った=waratta|笑って=waratte|笑顔が=egao ga|笑顔で=egao de|笑顔に=egao ni|笑顔の=egao no|笑顔を=egao wo|"
        +"粉雪が=konayuki ga|約束が=yakusoku ga|約束に=yakusoku ni|約束の=yakusoku no|約束を=yakusoku wo|終わり=owari|終わる=owaru|"
        +"絶対だ=zettei da|絶対に=zettei ni|絶対の=zettei no|絶望が=zetsubou ga|絶望に=zetsubou ni|絶望を=zetsubou wo|続いた=tsuzuita|"
        +"続いて=tsuzuite|続けて=tsuzukete|続ける=tsuzukeru|綺麗で=kirei de|綺麗な=kirei na|綺麗に=kirei ni|繋いだ=tsunaida|繋いで=tsunaide|"
        +"美しい=utsukushii|美しく=utsukushiku|美しさ=utsukushisa|羽根が=hane ga|聞いた=kiita|聞いて=kiite|背中が=senaka ga|背中に=senaka ni|"
        +"背中の=senaka no|背中を=senaka wo|胸騒ぎ=muna sawagi|自分が=jibun ga|自分で=jibun de|自分に=jibun ni|自分の=jibun no|自分を=jibun wo|"
        +"自由だ=jiyuu da|自由な=jiyuu na|自由に=jiyuu ni|自由を=jiyuu wo|舞った=matta|舞って=matte|花びら=hanabira|若くて=wakakute|"
        +"苦しい=kurushii|苦しく=kurushiku|苦しさ=kurushisa|苦しみ=kurushimi|薔薇が=bara ga|虚しい=munashii|虚しく=munashiku|虚しさ=munashisa|"
        +"蝶々が=chouchou ga|行き先=ikisaki|行き場=ikiba|行こう=ikou|行った=itta|行って=itte|見えた=mieta|見えて=miete|見える=mieru|見たい=mitai|"
        +"見てる=miteru|見ない=minai|覚えた=oboeta|覚えて=oboete|触れた=fureta|触れて=furete|触れる=fureru|言えば=ieba|言った=itta|言って=itte|"
        +"言葉に=kotoba ni|記憶が=kioku ga|記憶に=kioku ni|記憶の=kioku no|記憶を=kioku wo|誰かと=dareka to|誰にも=dare ni mo|誰より=dare yori|"
        +"走った=hashitta|走って=hashitte|起きた=okita|起きて=okite|起きる=okiru|超えた=koeta|超えて=koete|超える=koeru|踊って=odotte|"
        +"輝いた=kagayaita|輝いて=kagayaite|辛くて=tsurakute|近くて=chikakute|近くで=chikaku de|近くに=chikaku ni|迷った=mayotta|迷って=mayotte|"
        +"迷わず=mayowazu|遅れた=okureta|遅れて=okurete|遅れる=okureru|運命が=unmei ga|運命に=unmei ni|運命の=unmei no|運命を=unmei wo|"
        +"過去が=kako ga|過去に=kako ni|過去の=kako no|過去を=kako wo|遠くて=tookute|遠くで=tooku de|遠くに=tooku ni|遠くへ=tooku e|選んだ=eranda|"
        +"選んで=erande|部屋が=heya ga|部屋で=heya de|部屋に=heya ni|部屋の=heya no|閉じた=tojita|閉じて=tojite|閉じる=tojiru|閉めて=shimete|"
        +"閉める=shimeru|開いた=hiraita|開いて=hiraite|開けて=akete|開ける=akeru|闇の中=yami no naka|降った=futta|降って=futte|離して=hanashite|"
        +"離れた=hanareta|離れて=hanarete|離れる=hanareru|雨の日=ame no hi|雨空に=amazora ni|雨音が=amaoto ga|雪景色=yukigeshiki|"
        +"雲の上=kumo no ue|震えた=fureta|震えて=furete|震える=fureru|青空に=aozora ni|青空を=aozora wo|音楽が=ongaku ga|音楽に=ongaku ni|"
        +"音楽を=ongaku wo|響いた=hibiita|響いて=hibiite|頑張る=ganbaru|願いが=negai ga|願った=negatta|願って=negatte|風の中=kaze no naka|"
        +"飛んだ=tonda|飛んで=tonde|駆けた=kaketa|駆けて=kakete|駆ける=kakeru|鳴った=natta|鳴って=natte|鳴らす=narasu|鼓動が=kodou ga|鼓動に=kodou ni|"
        +"鼓動を=kodou wo|あの=ano|ある=aru|あれ=are|いく=iku|いた=ita|いつ=itsu|いて=ite|いる=iru|おれ=ore|かな=kana|かも=kamo|から=kara|きみ=kimi|"
        +"けど=kedo|ここ=koko|こそ=koso|こと=koto|この=kono|これ=kore|さえ=sae|しか=shika|した=shita|して=shite|じゃ=ja|する=suru|せて=sete|"
        +"せる=seru|そう=sou|そこ=soko|その=sono|それ=sore|たい=tai|たく=taku|ため=tame|たら=tara|だけ=dake|だね=da ne|だよ=da yo|だれ=dare|"
        +"だろ=daro|ちゃ=cha|てた=te ta|ては=te wa|ても=temo|てる=teru|でも=demo|どう=dou|どこ=doko|どの=dono|どれ=dore|ない=nai|なく=naku|"
        +"なぜ=naze|なに=nani|なら=nara|なる=naru|のだ=no da|ので=node|のに=noni|はず=hazu|ほど=hodo|ぼく=boku|まだ=mada|まで=made|まま=mama|"
        +"みな=mina|もう=mou|もの=mono|ゆく=yuku|より=yori|れた=rareta|れて=rarete|れば=reba|れる=reru|わけ=wake|んだ=nda|一度=ichido|一瞬=isshun|"
        +"三人=sannin|三度=sando|上に=ue ni|上の=ue no|上へ=ue e|上を=ue wo|下に=shita ni|下の=shita no|下を=shita wo|中に=naka ni|"
        +"中の=naka no|中を=naka wo|二度=nido|今の=ima no|今は=ima wa|今も=ima mo|今夜=konya|仲間=nakama|会う=au|低い=hikui|低く=hikuku|"
        +"何か=nanika|何も=nanimo|何度=nando|何故=naze|側で=soba de|側に=soba ni|傷跡=kizuato|僕が=boku ga|僕に=boku ni|僕の=boku no|"
        +"僕へ=boku e|僕を=boku wo|儚い=hakanai|儚く=hakanaku|儚さ=hakanasa|先生=sensei|光が=hikari ga|光に=hikari ni|光の=hikari no|"
        +"光へ=hikari e|光り=hikari|光る=hikaru|光を=hikari wo|全て=subete|全部=zenbu|内に=uchi ni|再会=saikai|写真=shashin|冬が=fuyu ga|"
        +"冬に=fuyu ni|冬の=fuyu no|冬空=fuyuzora|冬風=fuyukaze|初恋=hatsukoi|初雪=hatsuyuki|別れ=wakare|前に=mae ni|前の=mae no|前へ=mae e|"
        +"前を=mae wo|力が=chikara ga|力の=chikara no|力を=chikara wo|助け=tasuke|勇気=yuuki|北に=kita ni|南に=minami ni|友達=tomodachi|"
        +"口が=kuchi ga|口に=kuchi ni|口を=kuchi wo|古い=furui|叫び=sakebi|叫ぶ=sakebu|右に=migi ni|右の=migi no|右を=migi wo|君が=kimi ga|"
        +"君と=kimi to|君に=kimi ni|君の=kimi no|君へ=kimi e|君を=kimi wo|吹く=fuku|告白=kokuhaku|命が=inochi ga|命に=inochi ni|"
        +"命の=inochi no|命を=inochi wo|咲く=saku|嘘が=uso ga|嘘の=uso no|嘘を=uso wo|地球=chikyuu|壁が=kabe ga|壁に=kabe ni|壁を=kabe wo|"
        +"声が=koe ga|声で=koe de|声に=koe ni|声の=koe no|声を=koe wo|夏が=natsu ga|夏に=natsu ni|夏の=natsu no|夏空=natsuzora|"
        +"夏風=natsukaze|夕方=yuugata|夕日=yuuhi|夕空=yuuzora|外に=soto ni|外の=soto no|外へ=soto e|外を=soto wo|夜が=yoru ga|夜に=yoru ni|"
        +"夜の=yoru no|夜へ=yoru e|夜を=yoru wo|夜空=yozora|夢が=yume ga|夢で=yume de|夢に=yume ni|夢の=yume no|夢を=yume wo|夢中=muchuu|"
        +"大人=otona|失恋=shitsuren|奇跡=kiseki|子供=kodomo|学校=gakkou|守る=mamoru|家が=ie ga|家に=ie ni|家へ=ie e|家族=kazoku|寒い=samui|"
        +"寒く=samuku|寒さ=samusa|寝た=neta|寝て=nete|寝る=neru|少し=sukoshi|少女=shoujo|少年=shounen|届く=todoku|届け=todoke|山が=yama ga|"
        +"山に=yama ni|山の=yama no|山を=yama wo|島が=shima ga|島に=shima ni|島の=shima no|島を=shima wo|川が=kawa ga|川に=kawa ni|"
        +"川の=kawa no|川を=kawa wo|左に=hidari ni|左の=hidari no|左を=hidari wo|希望=kibou|帰り=kaeri|帰る=kaeru|年が=toshi ga|"
        +"年に=toshi ni|年の=toshi no|年を=toshi wo|広い=hiroi|広く=hiroku|広さ=hirosa|店が=mise ga|店に=mise ni|弱い=yowai|弱く=yowaku|"
        +"弱さ=yowasa|強い=tsuyoi|強く=tsuyoku|強さ=tsuyosa|影が=kage ga|影に=kage ni|影の=kage no|影を=kage wo|彷徨=samayoi|彼が=kare ga|"
        +"彼に=kare ni|彼の=kare no|彼女=kanojo|彼方=kanata|彼氏=kareshi|後に=ato ni|後の=ato no|後ろ=ushiro|後を=ato wo|御免=gomen|"
        +"心が=kokoro ga|心に=kokoro ni|心の=kokoro no|心を=kokoro wo|心臓=shinzou|怖い=kowai|怖さ=kowasa|思う=omou|恋人=koibito|"
        +"恋愛=ren'ai|恐い=kowai|恐れ=osore|息が=iki ga|息に=iki ni|息を=iki wo|想う=omou|戻る=modoru|扉が=tobira ga|扉に=tobira ni|"
        +"扉の=tobira no|扉を=tobira wo|手紙=tegami|抱く=daku|指が=yubi ga|指に=yubi ni|指を=yubi wo|探す=sagasu|故郷=furusato|救い=sukui|"
        +"救う=sukuu|教室=kyoushitsu|散る=chiru|文字=moji|旋律=senritsu|早い=hayai|早く=hayaku|星が=hoshi ga|星に=hoshi ni|星の=hoshi no|"
        +"星を=hoshi wo|星屑=hoshikuzu|星空=hoshizora|春が=haru ga|春に=haru ni|春の=haru no|春空=haruzora|春風=harukaze|昨夜=yuube|"
        +"時が=toki ga|時に=toki ni|時の=toki no|時を=toki wo|時間=jikan|暑い=atsui|暑く=atsuku|暑さ=atsusa|暗い=kurai|暗く=kuraku|"
        +"暗さ=kurasa|暗闇=kurayami|月が=tsuki ga|月に=tsuki ni|月の=tsuki no|月を=tsuki wo|月夜=tsukiyo|朝が=asa ga|朝に=asa ni|"
        +"朝の=asa no|朝を=asa wo|朝日=asahi|朝空=asazora|本が=hon ga|本に=hon ni|本の=hon no|本を=hon wo|本音=honne|村が=mura ga|"
        +"村に=mura ni|来た=kita|来て=kite|来る=kuru|東に=higashi ni|桜が=sakura ga|桜に=sakura ni|桜の=sakura no|桜を=sakura wo|"
        +"桜色=sakura iro|森が=mori ga|森に=mori ni|森の=mori no|森を=mori wo|橋が=hashi ga|橋に=hashi ni|橋を=hashi wo|歌う=utau|"
        +"歌が=uta ga|歌で=uta de|歌に=uta ni|歌の=uta no|歌を=uta wo|歌声=utagoe|歌詞=kashi|歩く=aruku|死ぬ=shinu|殺す=korosu|毎夜=maiyo|"
        +"毎日=mainichi|毎晩=maiban|毎朝=maiasa|水が=mizu ga|水に=mizu ni|水の=mizu no|水を=mizu wo|氷が=koori ga|氷に=koori ni|永遠=ei'en|"
        +"汗が=ase ga|汗に=ase ni|沈む=shizumu|沢山=takusan|泡が=awa ga|泡に=awa ni|泡の=awa no|波が=nami ga|波に=nami ni|波の=nami no|"
        +"波を=nami wo|波音=namioto|泣く=naku|泳ぐ=oyogu|流す=nagasu|流れ=nagare|浅い=asai|海が=umi ga|海に=umi ni|海の=umi no|海へ=umi e|"
        +"海を=umi wo|海岸=kaigan|海辺=umibe|消す=kesu|涙が=namida ga|涙を=namida wo|涙腺=ruisen|深い=fukai|深く=fukaku|深さ=fukasa|"
        +"深夜=shin'ya|満月=mangetsu|火が=hi ga|火に=hi ni|炎が=honoo ga|炎に=honoo ni|炎の=honoo no|炎を=honoo wo|無い=nai|無く=naku|"
        +"熱い=atsui|熱く=atsuku|熱さ=atsusa|犬が=inu ga|猫が=neko ga|猫に=neko ni|猫の=neko no|現在=genzai|甘い=amai|甘く=amaku|甘さ=amasa|"
        +"町が=machi ga|町に=machi ni|痛い=itai|痛く=itaku|痛み=itami|白い=shiroi|白が=shiro ga|白く=shiroku|白に=shiro ni|真実=shinjitsu|"
        +"眠い=nemui|眠さ=nemusa|眠り=nemuri|眠る=nemuru|眩い=mabayui|眩く=mabayuku|瞬間=shunkan|知る=shiru|短い=mijikai|短く=mijikaku|"
        +"祈り=inori|祈る=inoru|私が=watashi ga|私に=watashi ni|私の=watashi no|私へ=watashi e|私を=watashi wo|秋が=aki ga|秋に=aki ni|"
        +"秋の=aki no|秋空=akizora|秋風=akikaze|秘密=himitsu|空が=sora ga|空に=sora ni|空の=sora no|空へ=sora e|空を=sora wo|窓が=mado ga|"
        +"窓に=mado ni|窓の=mado no|窓を=mado wo|笑う=warau|笑顔=egao|粉雪=konayuki|約束=yakusoku|絶望=zetsubou|続く=tsuzuku|緑が=midori ga|"
        +"緑に=midori ni|繋ぐ=tsunagu|羽が=hane ga|羽に=hane ni|羽を=hane wo|羽根=hane|翼が=tsubasa ga|翼に=tsubasa ni|翼の=tsubasa no|"
        +"翼を=tsubasa wo|耳が=mimi ga|耳に=mimi ni|聞く=kiku|肩が=kata ga|肩に=kata ni|肩を=kata wo|背が=se ga|背に=se ni|背を=se wo|"
        +"背中=senaka|胸が=mune ga|胸に=mune ni|胸の=mune no|胸を=mune wo|自由=jiyuu|舞う=mau|色が=iro ga|色に=iro ni|色の=iro no|色を=iro wo|"
        +"花が=hana ga|花に=hana ni|花の=hana no|花を=hana wo|若い=wakai|若さ=wakasa|苦い=nigai|苦く=nigaku|薔薇=bara|虹が=niji ga|"
        +"虹に=niji ni|虹の=niji no|虹を=niji wo|虹色=niji iro|蝶々=chouchou|蝶が=chou ga|血が=chi ga|行く=iku|街が=machi ga|街で=machi de|"
        +"街に=machi ni|街の=machi no|街を=machi wo|西に=nishi ni|見た=mita|見て=mite|見る=miru|言う=iu|言葉=kotoba|記憶=kioku|詩が=uta ga|"
        +"詩に=uta ni|誰か=dareka|誰も=daremo|赤い=akai|赤が=aka ga|赤く=akaku|赤に=aka ni|走る=hashiru|足が=ashi ga|足に=ashi ni|"
        +"足を=ashi wo|踊る=odoru|軽い=karui|軽く=karuku|軽さ=karusa|輝き=kagayaki|輝く=kagayaku|辛い=karai|辛さ=tsurasa|近い=chikai|"
        +"近く=chikaku|迷い=mayoi|迷子=maigo|迷路=meiro|速い=hayai|速く=hayaku|遅い=osoi|遅く=osoku|運命=unmei|道が=michi ga|道に=michi ni|"
        +"道の=michi no|道へ=michi e|道を=michi wo|遠い=tooi|遠く=tooku|選ぶ=erabu|部屋=heya|重い=omoi|重く=omoku|重さ=omosa|金が=kin ga|"
        +"金に=kin ni|金色=kin'iro|銀が=gin ga|銀に=gin ni|銀色=gin'iro|鍵が=kagi ga|鍵に=kagi ni|鍵を=kagi wo|長い=nagai|長く=nagaku|"
        +"開く=hiraku|間に=aida ni|間を=aida wo|闇が=yami ga|闇に=yami ni|闇の=yami no|闇を=yami wo|降る=furu|隣で=tonari de|隣に=tonari ni|"
        +"離す=hanasu|雨が=ame ga|雨に=ame ni|雨の=ame no|雨を=ame wo|雨空=amazora|雨音=amaoto|雪が=yuki ga|雪に=yuki ni|雪の=yuki no|"
        +"雪を=yuki wo|雪空=yukizora|雲が=kumo ga|雲に=kumo ni|雲の=kumo no|雲を=kumo wo|震い=furu|震え=fure|青い=aoi|青が=ao ga|青く=aoku|"
        +"青さ=aosa|青に=ao ni|青空=aozora|音が=oto ga|音に=oto ni|音の=oto no|音を=oto wo|音楽=ongaku|響く=hibiku|顔が=kao ga|顔に=kao ni|"
        +"顔を=kao wo|願い=negai|願う=negau|風が=kaze ga|風に=kaze ni|風の=kaze no|風を=kaze wo|飛ぶ=tobu|駅が=eki ga|駅で=eki de|駅に=eki ni|"
        +"高い=takai|高く=takaku|髪が=kami ga|髪に=kami ni|髪を=kami wo|魂が=tamashii ga|魂に=tamashii ni|魂の=tamashii no|"
        +"魂を=tamashii wo|魚が=sakana ga|鳥が=tori ga|鳥に=tori ni|鳥の=tori no|鳴る=naru|黒い=kuroi|黒が=kuro ga|黒く=kuroku|黒に=kuro ni|"
        +"鼓動=kodou|鼻が=hana ga|上=ue|下=shita|中=naka|傷=kizu|内=uchi|分=fun|前=mae|力=chikara|北=kita|南=minami|口=kuchi|右=migi|"
        +"命=inochi|嘘=uso|壁=kabe|外=soto|家=ie|山=yama|島=shima|川=kawa|左=hidari|年=toshi|店=mise|影=kage|彼=kare|後=ato|息=iki|"
        +"扉=tobira|指=yubi|本=hon|村=mura|東=higashi|林=hayashi|桜=sakura|森=mori|橋=hashi|水=mizu|氷=koori|汗=ase|泡=awa|涙=namida|"
        +"火=hi|炎=honoo|無=nai|犬=inu|猫=neko|町=machi|白=shiro|秒=byou|窓=mado|緑=midori|羽=hane|翼=tsubasa|耳=mimi|肩=kata|背=se|"
        +"色=iro|蝶=chou|血=chi|街=machi|西=nishi|詩=uta|赤=aka|足=ashi|輝=kagayaki|週=shuu|道=michi|金=kin|銀=gin|鍵=kagi|間=aida|"
        +"闇=yami|青=ao|音=oto|顔=kao|駅=eki|髪=kami|魂=tamashii|魚=sakana|鳥=tori|黄=ki|黒=kuro|鼻=hana|";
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
