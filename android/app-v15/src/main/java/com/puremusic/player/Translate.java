package com.puremusic.player;
import org.json.*;
import java.util.*;
/** Terjemahan lirik v15: Google Translate gtx utama, MyMemory cadangan.
    Gaya: "id-santai", "id" (baku), "en". Cache per gaya di LyricsCache. */
public class Translate {
    public static List<String> translateLines(List<String> lines,String style){
        String target=style.startsWith("id")?"id":"en";
        List<String> out=new ArrayList<>(Collections.nCopies(lines.size(),""));
        // gabung multi-baris dengan penanda agar 1 request
        List<Integer> idx=new ArrayList<>();StringBuilder joined=new StringBuilder();
        for(int i=0;i<lines.size();i++){String t=lines.get(i)==null?"":lines.get(i).trim();
            if(t.isEmpty()||t.equals("♪"))continue;
            if(joined.length()>0)joined.append("\n@@@\n");
            joined.append(t);idx.add(i);}
        if(idx.isEmpty())return out;
        String res=null;
        try{res=gtx(joined.toString(),target);}catch(Exception ignored){}
        if(res==null)try{res=myMemory(joined.toString(),target);}catch(Exception ignored){}
        if(res==null)return out;
        String[] parts=res.split("@@@");
        for(int k=0;k<idx.size()&&k<parts.length;k++){
            String v=parts[k].trim();
            if(style.equals("id-santai"))v=casual(v);
            out.set(idx.get(k),v);
        }
        return out;
    }
    static String gtx(String text,String target) throws Exception {
        String url="https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl="
            +target+"&dt=t&q="+Net.enc(text);
        JSONArray root=new JSONArray(Net.get(url));
        JSONArray segs=root.optJSONArray(0);if(segs==null)return null;
        StringBuilder sb=new StringBuilder();
        for(int i=0;i<segs.length();i++){JSONArray s=segs.optJSONArray(i);
            if(s!=null)sb.append(s.optString(0,""));}
        String r=sb.toString();
        return r.trim().isEmpty()?null:r;
    }
    static String myMemory(String text,String target) throws Exception {
        String url="https://api.mymemory.translated.net/get?q="+Net.enc(text)
            +"&langpair=autodetect|"+target;
        JSONObject root=new JSONObject(Net.get(url));
        String r=root.optJSONObject("responseData")==null?null
            :root.getJSONObject("responseData").optString("translatedText",null);
        if(r==null||r.contains("MYMEMORY WARNING")||r.contains("QUERY LENGTH LIMIT"))return null;
        return r;
    }
    /** Baku -> santai, frasa dulu baru kata, arti tidak berubah. */
    public static String casual(String s){
        String[][] phrases={
            {"terima kasih banyak","makasih banyak"},{"terima kasih","makasih"},
            {"saya ingin sekali","aku pengen banget"},{"aku ingin sekali","aku pengen banget"},
            {"sangat ingin","pengen banget"},{"ingin sekali","pengen banget"},
            {"saya ingin","aku pengen"},{"aku ingin","aku pengen"},
            {"saya tidak bisa","aku nggak bisa"},{"aku tidak bisa","aku nggak bisa"},
            {"tidak akan pernah","nggak akan pernah"},{"tidak akan","nggak akan"},
            {"tidak bisa","nggak bisa"},{"tidak ingin","nggak pengen"},
            {"merindukanmu","kangen kamu"},{"merindukan kamu","kangen kamu"},
            {"sangat merindukan","kangen banget sama"},{"bertemu denganmu","ketemu kamu"},
            {"bertemu dengan kamu","ketemu kamu"},{"bersamamu","bareng kamu"},
            {"bersama kamu","bareng kamu"},{"untukmu","buat kamu"},{"untuk kamu","buat kamu"},
            {"padamu","ke kamu"},{"kepadamu","ke kamu"},{"darimu","dari kamu"},
            {"mencintaimu","cinta kamu"},{"menyayangimu","sayang kamu"},
            {"meninggalkanmu","ninggalin kamu"},{"melupakanmu","nglupain kamu"},
            {"selamat tinggal","dadah"},{"sampai jumpa","sampai ketemu"},
            {"di mana","di mana"},{"ke mana","ke mana"},{"mengapa","kenapa"},
            {"bagaimana","gimana"},{"seperti ini","kayak gini"},{"seperti itu","kayak gitu"},
            {"seperti","kayak"},{"ketika","pas"},{"apabila","kalau"},{"jika","kalau"},
            {"namun","tapi"},{"tetapi","tapi"},{"karena itu","makanya"},
            {"oleh karena itu","makanya"},{"dengan demikian","jadi"},
            {"sangat bahagia","bahagia banget"},{"sangat sedih","sedih banget"},
            {"sangat indah","indah banget"},{"sangat jauh","jauh banget"},
            {"sangat dekat","deket banget"},{"sangat lama","lama banget"},
            {"sangat cepat","cepet banget"},{"sangat gelap","gelap banget"},
            {"sangat terang","terang banget"},{"sangat sakit","sakit banget"},
            {"menangis","nangis"},{"tertawa","ketawa"},{"berlari","lari"},
            {"berjalan","jalan"},{"melihat","ngelihat"},{"mendengar","denger"},
            {"mengetahui","tahu"},{"mengerti","ngerti"},{"memahami","paham"},
            {"berbicara","ngomong"},{"berkata","bilang"},{"mengatakan","bilang"},
            {"memikirkan","mikirin"},{"mengingat","inget"},{"melupakan","lupa"},
            {"menunggu","nunggu"},{"mencari","nyari"},{"menemukan","nemuin"},
            {"memberikan","ngasih"},{"mengambil","ngambil"},{"membawa","bawa"},
            {"kembali","balik"},{"pulang ke rumah","pulang"},{"pergi jauh","pergi jauh"},
            {"sendirian","sendiri"},{"selamanya","selamanya"},{"sekarang juga","sekarang"},
            {"hari ini","hari ini"},{"malam ini","malam ini"},
            {"saya","aku"},{"anda","kamu"},{"kau","kamu"},{"engkau","kamu"},
            {"tidak","nggak"},{"tak","nggak"},{"sudah","udah"},{"belum","belum"},
            {"hanya","cuma"},{"saja","aja"},{"ingin","pengen"},{"mau pergi","mau pergi"},
            {"sangat","banget"},{"sekali","banget"},{"benar-benar","bener-bener"},
            {"betapa","betapa"},{"alangkah","betapa"},{"adalah","itu"},
            {"merupakan","itu"},{"ialah","itu"},{"yakni","yaitu"},
            {"tersebut","itu"},{"ini adalah","ini"},{"itu adalah","itu"},
            {"di dalam","di dalam"},{"ke dalam","ke dalam"},{"dari dalam","dari dalam"},
            {"di atas","di atas"},{"di bawah","di bawah"},{"di samping","di samping"},
            {"bersama","bareng"},{"dengan","sama"},{"tanpa","tanpa"},
            {"mungkin","mungkin"},{"barangkali","mungkin"},{"pasti","pasti"},
            {"tentu saja","pastinya"},{"tentu","pasti"},{"semoga","semoga"},
            {"hendak","mau"},{"akan pergi","bakal pergi"},{"akan datang","bakal datang"},
            {"akan selalu","bakal selalu"},{"selalu akan","bakal selalu"},
            {"jangan pernah","jangan pernah"},{"jangan","jangan"},
            {"tolong","tolong"},{"mohon","tolong"},{"maafkan aku","maafin aku"},
            {"maafkan saya","maafin aku"},{"aku mohon","tolong"},{"saya mohon","tolong"},
            {"dengarkan aku","dengerin aku"},{"lihatlah","lihat"},{"dengarlah","denger"},
            {"lihat aku","lihat aku"},{"tunggu aku","tunggu aku"},
            {"pegang tanganku","pegang tanganku"},{"genggam tanganku","genggam tanganku"},
            {"peluk aku","peluk aku"},{"cium aku","cium aku"},
            {"jantungku berdebar","jantungku deg-degan"},{"hatiku hancur","hatiku hancur"},
            {"air mata","air mata"},{"berlinang air mata","berlinang air mata"},
            {"cahaya bintang","cahaya bintang"},{"sinar bulan","sinar bulan"},
            {"di bawah langit","di bawah langit"},{"di atas awan","di atas awan"},
        };
        String out=s;
        for(String[] p:phrases){
            out=out.replaceAll("(?i)\\b"+java.util.regex.Pattern.quote(p[0])+"\\b",
                java.util.regex.Matcher.quoteReplacement(p[1]));
        }
        if(!out.isEmpty())out=Character.toUpperCase(out.charAt(0))+out.substring(1);
        return out;
    }
}
