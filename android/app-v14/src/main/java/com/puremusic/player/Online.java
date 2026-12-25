package com.puremusic.player;
import org.json.*;
import java.util.*;
/** Search via YouTube Innertube (public web client). Download: try Piped instances, then Cobalt.
    yt-dlp itself needs a Python runtime, which Android does not ship; this is the native equivalent. */
public class Online {
    public static class Result{public String title,artist,videoId,thumb,duration;}
<<<<<<< HEAD
    static final String KEY=""; // isi dari local.properties, jangan commit key
=======
    static final String KEY="";
>>>>>>> 019b171deafa3f11239fd06f92051ffb299c3cdf
    static final String[] PIPED={"https://pipedapi.kavin.rocks","https://api.piped.yt","https://pipedapi.adminforge.de","https://pipedapi-libre.kavin.rocks","https://api.piped.private.coffee","https://pipedapi.darkness.services"};
    public static List<Result> search(String query) throws Exception {
        String body="{\"context\":{\"client\":{\"clientName\":\"WEB\",\"clientVersion\":\"2.20241201.00.00\",\"hl\":\"en\"}},\"query\":"+JSONObject.quote(query)+"}";
        String resp=Net.postJson("https://www.youtube.com/youtubei/v1/search?key="+KEY,body,"Mozilla/5.0");
        List<Result> out=new ArrayList<>();
        collect(new JSONObject(resp),out);
        return out;
    }
    static void collect(Object o,List<Result> out){
        if(out.size()>=30)return;
        if(o instanceof JSONObject){
            JSONObject j=(JSONObject)o;
            if(j.has("videoRenderer")){
                try{
                    JSONObject v=j.getJSONObject("videoRenderer");
                    Result r=new Result(); r.videoId=v.getString("videoId");
                    r.title=runs(v.getJSONObject("title"));
                    r.artist=v.has("ownerText")?runs(v.getJSONObject("ownerText")):"";
                    r.duration=v.has("lengthText")?runs(v.getJSONObject("lengthText")):"";
                    JSONArray th=v.getJSONObject("thumbnail").getJSONArray("thumbnails");
                    r.thumb=th.getJSONObject(th.length()-1).getString("url");
                    out.add(r);
                }catch(Exception ignored){}
            }
            Iterator<String> it=j.keys();
            while(it.hasNext())collect(j.opt(it.next()),out);
        }else if(o instanceof JSONArray){
            JSONArray a=(JSONArray)o;
            for(int i=0;i<a.length();i++)collect(a.opt(i),out);
        }
    }
    static String runs(JSONObject o){
        try{
            if(o.has("simpleText"))return o.getString("simpleText");
            JSONArray r=o.getJSONArray("runs");StringBuilder s=new StringBuilder();
            for(int i=0;i<r.length();i++)s.append(r.getJSONObject(i).getString("text"));
            return s.toString();
        }catch(Exception e){return "";}
    }
    /** Returns direct audio stream URL or throws with combined errors. */
    public static String audioUrl(String videoId) throws Exception {
        StringBuilder errs=new StringBuilder();
        for(String base:PIPED){
            try{
                JSONObject j=new JSONObject(Net.get(base+"/streams/"+videoId));
                JSONArray as=j.optJSONArray("audioStreams");
                if(as!=null&&as.length()>0){
                    JSONObject best=null;int bb=-1;
                    for(int i=0;i<as.length();i++){JSONObject s=as.getJSONObject(i);int br=s.optInt("bitrate",0);if(br>bb){bb=br;best=s;}}
                    if(best!=null&&best.has("url"))return best.getString("url");
                }
                errs.append(base).append(": no audio; ");
            }catch(Exception e){errs.append(base).append(": ").append(e.getMessage()).append("; ");}
        }
        // Cobalt public API fallback
        try{
            String body="{\"url\":\"https://www.youtube.com/watch?v="+videoId+"\",\"downloadMode\":\"audio\",\"audioFormat\":\"mp3\"}";
            String resp=Net.postJson("https://api.cobalt.tools/",body,"PureMusicPlayer/1.0");
            JSONObject j=new JSONObject(resp);
            if(j.has("url"))return j.getString("url");
            errs.append("cobalt: ").append(resp.substring(0,Math.min(150,resp.length())));
        }catch(Exception e){errs.append("cobalt: ").append(e.getMessage());}
        throw new Exception("Semua sumber download gagal. "+errs);
    }
}
