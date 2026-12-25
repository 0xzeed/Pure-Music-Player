package com.puremusic.player;
public class Song {
    public String title, artist, uri, album;
    public long duration, albumId, dateAdded;
    public Song(String t,String a,String u,long d,long al){this(t,a,u,d,al,"",0);}
    public Song(String t,String a,String u,long d,long al,String alb,long added){
        title=t;artist=a;uri=u;duration=d;albumId=al;
        album=alb==null?"":alb;dateAdded=added;}
    public String toString(){return title;}
}
