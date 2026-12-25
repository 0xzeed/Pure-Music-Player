package com.puremusic.player;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
public class Net {
    public static String get(String url) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent","PureMusicPlayer/1.0 (Android)");
        return read(c);
    }
    public static String postJson(String url,String json,String ua) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type","application/json");
        if(ua!=null)c.setRequestProperty("User-Agent",ua);
        c.setDoOutput(true);
        try(OutputStream o=c.getOutputStream()){o.write(json.getBytes(StandardCharsets.UTF_8));}
        return read(c);
    }
    static String read(HttpURLConnection c) throws Exception {
        int code=c.getResponseCode();
        InputStream in=code>=400?c.getErrorStream():c.getInputStream();
        if(in==null) throw new IOException("HTTP "+code);
        ByteArrayOutputStream b=new ByteArrayOutputStream(); byte[] buf=new byte[8192]; int n;
        while((n=in.read(buf))>0)b.write(buf,0,n);
        String s=new String(b.toByteArray(),StandardCharsets.UTF_8);
        if(code>=400) throw new IOException("HTTP "+code+": "+s.substring(0,Math.min(200,s.length())));
        return s;
    }
    public static String enc(String s){try{return URLEncoder.encode(s,"UTF-8");}catch(Exception e){return s;}}
}
