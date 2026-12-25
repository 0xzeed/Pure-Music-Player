package com.puremusic.player;
import java.util.*;

/** Pencarian lokal + sortir library (logika murni, bisa diuji di CLI). */
public class LibrarySort {
    public static final String[] MODES={
        "name_asc","name_desc","artist","album","newest","oldest",
        "duration_short","duration_long","most_played"};
    public static final String[] LABELS={
        "Nama A–Z","Nama Z–A","Artis A–Z","Album A–Z","Terbaru ditambahkan",
        "Terlama ditambahkan","Durasi terpendek","Durasi terpanjang",
        "Paling sering diputar"};
    public static String label(String mode){
        for(int i=0;i<MODES.length;i++)if(MODES[i].equals(mode))return LABELS[i];
        return LABELS[0];
    }
    static String norm(String s){
        return s==null?"":s.toLowerCase(Locale.ROOT).trim();
    }
    static int cmpText(String a,String b){
        return norm(a).compareTo(norm(b));
    }
    /** Salinan terurut; list asal (urutan manual playlist) tidak diubah. */
    public static List<Song> sorted(List<Song> in,String mode,
                                    final Map<String,Integer> playCounts){
        List<Song> out=new ArrayList<>(in);
        if(mode==null||mode.equals("manual"))return out;
        Comparator<Song> byTitle=(a,b)->cmpText(a.title,b.title);
        Comparator<Song> c;
        switch(mode){
            case "name_desc": c=(a,b)->cmpText(b.title,a.title); break;
            case "artist": c=(a,b)->{int r=cmpText(a.artist,b.artist);
                return r!=0?r:byTitle.compare(a,b);}; break;
            case "album": c=(a,b)->{int r=cmpText(a.album,b.album);
                if(r!=0)return r;
                r=cmpText(a.artist,b.artist);
                return r!=0?r:byTitle.compare(a,b);}; break;
            case "newest": c=(a,b)->{int r=Long.compare(b.dateAdded,a.dateAdded);
                return r!=0?r:byTitle.compare(a,b);}; break;
            case "oldest": c=(a,b)->{int r=Long.compare(a.dateAdded,b.dateAdded);
                return r!=0?r:byTitle.compare(a,b);}; break;
            case "duration_short": c=(a,b)->{int r=Long.compare(a.duration,b.duration);
                return r!=0?r:byTitle.compare(a,b);}; break;
            case "duration_long": c=(a,b)->{int r=Long.compare(b.duration,a.duration);
                return r!=0?r:byTitle.compare(a,b);}; break;
            case "most_played": c=(a,b)->{
                int pa=playCounts==null?0:playCounts.getOrDefault(a.uri,0);
                int pb=playCounts==null?0:playCounts.getOrDefault(b.uri,0);
                int r=Integer.compare(pb,pa);
                return r!=0?r:byTitle.compare(a,b);}; break;
            default: c=byTitle;
        }
        Collections.sort(out,c);
        return out;
    }
    /** Semua kata kunci harus cocok di judul/artis/album (tidak peka huruf). */
    public static boolean matches(Song s,String query){
        String q=norm(query);
        if(q.isEmpty())return true;
        String hay=norm(s.title)+" "+norm(s.artist)+" "+norm(s.album);
        for(String word:q.split("\\s+"))
            if(!word.isEmpty()&&!hay.contains(word))return false;
        return true;
    }
    public static List<Song> filter(List<Song> in,String query){
        List<Song> out=new ArrayList<>();
        for(Song s:in)if(matches(s,query))out.add(s);
        return out;
    }
}
