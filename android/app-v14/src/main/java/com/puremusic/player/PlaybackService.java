package com.puremusic.player;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.*;
import android.os.*;

/** Foreground service pemutaran + MediaSession + notifikasi media.
    Notifikasi muncul tiap musik diputar (channel high-importance tanpa suara
    agar tampil mengambang/heads-up sekali, onlyAlertOnce), tetap ada saat
    pause, hilang hanya saat tombol tutup (✕) / stop ditekan.
    Kontrol diteruskan ke MainActivity lewat Listener statis. */
public class PlaybackService extends Service {
    public interface Listener {
        void onNotifPlay(); void onNotifPause(); void onNotifNext();
        void onNotifPrev(); void onNotifSeek(long pos); void onNotifStop();
    }
    public static Listener listener;
    public static Bitmap cover;
    static final String CH="playback", A_PLAY="com.puremusic.player.PLAY",
        A_PAUSE="com.puremusic.player.PAUSE", A_NEXT="com.puremusic.player.NEXT",
        A_PREV="com.puremusic.player.PREV", A_STOP="com.puremusic.player.STOP",
        A_UPDATE="com.puremusic.player.UPDATE";
    static final int NID=1001;
    MediaSession session;
    String title="", artist="", album="";
    boolean playing=false; long duration=0, position=0;

    @Override public void onCreate(){
        super.onCreate();
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel ch=new NotificationChannel(CH,"Pemutaran musik",
            NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Kontrol lagu yang sedang diputar");
        ch.setSound(null,null); ch.enableVibration(false); ch.setShowBadge(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
        session=new MediaSession(this,"PureMusicPlayer");
        session.setCallback(new MediaSession.Callback(){
            public void onPlay(){if(listener!=null)listener.onNotifPlay();}
            public void onPause(){if(listener!=null)listener.onNotifPause();}
            public void onSkipToNext(){if(listener!=null)listener.onNotifNext();}
            public void onSkipToPrevious(){if(listener!=null)listener.onNotifPrev();}
            public void onSeekTo(long pos){if(listener!=null)listener.onNotifSeek(pos);}
            public void onStop(){if(listener!=null)listener.onNotifStop(); else stopSelf();}
        });
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
            |MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setActive(true);
    }
    @Override public int onStartCommand(Intent it,int flags,int startId){
        String a=it==null?A_UPDATE:it.getAction();
        if(a==null)a=A_UPDATE;
        switch(a){
            case A_PLAY: if(listener!=null)listener.onNotifPlay(); break;
            case A_PAUSE: if(listener!=null)listener.onNotifPause(); break;
            case A_NEXT: if(listener!=null)listener.onNotifNext(); break;
            case A_PREV: if(listener!=null)listener.onNotifPrev(); break;
            case A_STOP:
                if(listener!=null)listener.onNotifStop();
                stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
                return START_NOT_STICKY;
            default: // UPDATE dari MainActivity
                title=it.getStringExtra("title"); if(title==null)title="";
                artist=it.getStringExtra("artist"); if(artist==null)artist="";
                album=it.getStringExtra("album"); if(album==null)album="";
                playing=it.getBooleanExtra("playing",false);
                duration=it.getLongExtra("duration",0);
                position=it.getLongExtra("position",0);
                showNotification();
        }
        return START_STICKY;
    }
    PendingIntent svc(String action,int code){
        Intent i=new Intent(this,PlaybackService.class).setAction(action);
        return PendingIntent.getService(this,code,i,
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    Notification.Action act(int iconRes,String label,String action,int code){
        return new Notification.Action.Builder(
            Icon.createWithResource(this,iconRes),label,svc(action,code)).build();
    }
    void showNotification(){
        // MediaSession: metadata + state (progress lock screen / panel sistem)
        MediaMetadata.Builder mb=new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE,title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST,artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM,album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION,duration);
        if(cover!=null)mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,cover);
        session.setMetadata(mb.build());
        long actions=PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE
            |PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_SKIP_TO_NEXT
            |PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_SEEK_TO
            |PlaybackState.ACTION_STOP;
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(actions)
            .setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,
                position,playing?1f:0f,SystemClock.elapsedRealtime())
            .build());
        Intent open=new Intent(this,MainActivity.class)
            .putExtra("open_now",true)
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content=PendingIntent.getActivity(this,0,open,
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=new Notification.Builder(this,CH)
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle(title.isEmpty()?"Pure Music Player":title)
            .setContentText(artist)
            .setSubText(album.isEmpty()?null:album)
            .setContentIntent(content)
            .setDeleteIntent(svc(A_STOP,9))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(act(android.R.drawable.ic_media_previous,"Sebelumnya",A_PREV,1))
            .addAction(playing
                ?act(android.R.drawable.ic_media_pause,"Jeda",A_PAUSE,2)
                :act(android.R.drawable.ic_media_play,"Putar",A_PLAY,2))
            .addAction(act(android.R.drawable.ic_media_next,"Berikutnya",A_NEXT,3))
            .addAction(act(android.R.drawable.ic_menu_close_clear_cancel,"Tutup",A_STOP,4))
            .setStyle(new Notification.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0,1,2));
        if(cover!=null)b.setLargeIcon(cover);
        if(duration>0)b.setProgress((int)Math.min(duration,Integer.MAX_VALUE),
            (int)Math.min(position,Integer.MAX_VALUE),false);
        Notification n=b.build();
        if(Build.VERSION.SDK_INT>=29)
            startForeground(NID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NID,n);
    }
    @Override public void onDestroy(){
        if(session!=null){session.setActive(false);session.release();}
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i){return null;}
}
