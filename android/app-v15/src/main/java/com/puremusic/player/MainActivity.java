package com.puremusic.player;
import android.*;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.media.audiofx.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.text.*;
import android.view.*;
import android.view.animation.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Pure Music Player v13 - UI modern ala Spotify/YouTube Music, tanpa AndroidX.
    Bottom navigation, home kartu cover, mini player, now playing fullscreen,
    ikon vektor digambar sendiri di Canvas (IconView). */
public class MainActivity extends Activity implements PlaybackService.Listener {
    boolean dark=true; int accent=0xFF1DB954, bg, bg2, surface, card, text, sub, line;
    SharedPreferences prefs;
    List<Song> library=new ArrayList<>(), queue=new ArrayList<>();
    List<Online.Result> onlineResults=new ArrayList<>();
    Set<String> favorites=new HashSet<>();
    JSONObject playlists=new JSONObject();
    int qIndex=-1, repeatMode=0; boolean shuffle=false;
    MediaPlayer player; Equalizer eq; BassBoost bass; Virtualizer virt;
    Map<String,Bitmap> coverCache=new HashMap<>();
    FrameLayout frame;
    LinearLayout content, miniCard;
    TextView miniTitle, miniArtist, nowTitle, nowArtist, timeCur, timeTot;
    ImageView miniCover, nowCover;
    IconView btnPlayIcon, btnMiniPlayIcon, btnShuffleIcon, btnRepeatIcon, btnFavIcon;
    SeekBar miniSeek;
    SeekBar seek;
    boolean seekDragging=false, miniDragging=false;
    View nowScreen, lyricsScreen, eqScreen, queueScreen;
    // v12: antrian eksplisit ("Putar berikutnya"/"Tambah ke antrian")
    List<Song> upNext=new ArrayList<>();
    // v12: sleep timer (0 = mati), atau berhenti di akhir lagu ini
    long sleepAtMs=0; boolean sleepEndOfSong=false;
    TextView sleepPillText;
    // v12: crossfade/gapless — player berikutnya disiapkan di muka
    int crossfadeSec=0; boolean normalizeOn=false; int dlQuality=2;
    MediaPlayer nextPlayer; Song preparedSong; int preparedIndex=-1;
    boolean preparedFromUpNext=false, nextPrepared=false, crossfading=false;
    float currentGain=1f, preparedGain=1f, fadeMul=1f;
    long fadeStartMs=0, fadeDurMs=0, fadePausedAccum=0, fadePauseStart=0;
    ScrollView lyricsScroll; LinearLayout lyricsBox;
    List<TextView> lyricViews=new ArrayList<>();
    View lyricTopSpacer, lyricBottomSpacer;
    List<Lyrics.Line> lyricLines=new ArrayList<>(); int lyricActive=-1;
    // lirik Jepang: versi asli + romaji, pilihan diingat di prefs
    List<Lyrics.Line> lyricOriginal=new ArrayList<>(), lyricRomaji=null;
    boolean lyricJapanese=false, lyricRomajiFromLrclib=false, lyricForceRebuild=false;
    int lyricRomajiPercent=-1;
    LinearLayout lyricModeRow; TextView lyricModeNote;
    LinearLayout lyricTransRow; List<String> lyricTranslation=null;
    long lyricManualUntil=0; TextView lyricBackBtn; boolean playbackStopped=false;
    Handler handler=new Handler(Looper.getMainLooper());
    ExecutorService exec=Executors.newCachedThreadPool();
    String currentTab="home", searchQuery="", searchInfo="";
    // pencarian lokal + sortir
    String localQuery="", sortMode="name_asc", playlistSortMode="manual";
    Map<String,Integer> playCounts=new HashMap<>();
    LinearLayout homeSections, homeResults; TextView homeListTitle;
    // mode tandai multi-lagu
    boolean selectionMode=false;
    Set<String> selectedUris=new LinkedHashSet<>();
    List<Song> selectionScope=new ArrayList<>();
    String selectionContext="library"; // library | favorites | playlist:<nama>
    LinearLayout selectionBar;
    String viewType="tab", collectionName=null; boolean collectionIsPlaylist=false;
    // posisi scroll tiap daftar disimpan per layar agar klik lagu /
    // tandai / metadata / kembali dari Now Playing tidak melompat ke atas
    ScrollView mainScroll; String mainScrollKey=null;
    Map<String,Integer> scrollPos=new HashMap<>();
    class SongRowRef{LinearLayout row;TextView title;FrameLayout slot;Song song;}
    List<SongRowRef> songRowRefs=new ArrayList<>();
    Map<String,IconView> navIcons=new HashMap<>();
    Map<String,TextView> navLabels=new HashMap<>();

    int dp(int v){return (int)(v*getResources().getDisplayMetrics().density);}
    void applyThemeColors(){
        dark=prefs.getBoolean("dark",true);
        accent=prefs.getInt("accent",0xFF1DB954);
        if(dark){bg=0xFF0B0B0F;bg2=0xFF16161D;surface=0xFF17171F;card=0xFF22222C;
            text=0xFFFFFFFF;sub=0xFFA7A7B3;line=0xFF2A2A35;}
        else{bg=0xFFF6F6F8;bg2=0xFFFFFFFF;surface=0xFFFFFFFF;card=0xFFFFFFFF;
            text=0xFF121218;sub=0xFF6B6B76;line=0xFFE4E4EA;}
    }
    int mix(int c1,int c2,float f){
        return Color.rgb((int)(Color.red(c1)*(1-f)+Color.red(c2)*f),
            (int)(Color.green(c1)*(1-f)+Color.green(c2)*f),
            (int)(Color.blue(c1)*(1-f)+Color.blue(c2)*f));
    }
    GradientDrawable rounded(int color,int r){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(r));return d;}
    RippleDrawable ripple(int color,int radiusDp){
        GradientDrawable mask=new GradientDrawable();mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(color),null,mask);}
    GradientDrawable gradient(int c1,int c2,int r){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{c1,c2});
        d.setCornerRadius(dp(r));return d;}
    TextView tv(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",
            bold?Typeface.BOLD:Typeface.NORMAL));
        t.setLineSpacing(0,1.08f);return t;}
    TextView sectionTitle(String s){
        TextView t=tv(s,19,text,true);t.setPadding(dp(20),dp(22),dp(20),dp(10));return t;}
    ImageView roundedImage(final int radiusDp){
        ImageView iv=new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(rounded(card,radiusDp));
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new ViewOutlineProvider(){
            public void getOutline(View v,Outline o){
                o.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(radiusDp));}});
        return iv;}
    TextView pill(String s,int bgColor,int fgColor,boolean bold){
        TextView t=tv(s,14,fgColor,bold);t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(bgColor,999));
        t.setPadding(dp(18),dp(12),dp(18),dp(12));t.setMinHeight(dp(48));t.setClickable(true);return t;}
    LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w,h);}
    LinearLayout.LayoutParams lpw(int w,int h,float weight){return new LinearLayout.LayoutParams(w,h,weight);}
    void margins(View v,int l,int t,int r,int b){
        LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)v.getLayoutParams();
        if(p==null)p=lp(-2,-2);
        p.setMargins(dp(l),dp(t),dp(r),dp(b));v.setLayoutParams(p);}

    // ---------- Ikon vektor gambar sendiri ----------
    class IconView extends View {
        String type; int color; int bgColor=0;
        IconView(String type,int color){super(MainActivity.this);this.type=type;this.color=color;
            // v7: JANGAN clickable secara default. Ikon dekoratif (mis. ikon tab
            // navigasi bawah) yang clickable tapi tanpa listener menelan sentuhan
            // sehingga tombol induknya terasa susah/tidak bisa ditekan.
            // setOnClickListener di bawah yang mengaktifkan clickable + ripple.
            setClickable(false);setFocusable(false);}
        @Override public void setOnClickListener(OnClickListener l){
            super.setOnClickListener(l);
            if(l!=null){setClickable(true);setFocusable(true);
                setForeground(ripple(mix(accent,0xFFFFFFFF,0.25f),999));}}
        void setType(String t){type=t;invalidate();}
        void setIconColor(int c){color=c;invalidate();}
        void setCircleBg(int c){bgColor=c;invalidate();}
        protected void onDraw(Canvas c){
            super.onDraw(c);
            float w=getWidth(),h=getHeight(),s=Math.min(w,h);
            if(bgColor!=0){
                Paint bp=new Paint(Paint.ANTI_ALIAS_FLAG);bp.setColor(bgColor);
                c.drawCircle(w/2,h/2,s/2,bp);s=s*0.56f;}
            final float fs=s; float x0=(w-s)/2,y0=(h-s)/2;
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color);p.setStrokeWidth(s*0.085f);
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            p.setStyle(Paint.Style.STROKE);
            Paint f=new Paint(Paint.ANTI_ALIAS_FLAG);f.setColor(color);f.setStyle(Paint.Style.FILL);
            Path path=new Path();
            java.util.function.Function<Float,Float> X=v->x0+fs*v/24f;
            java.util.function.Function<Float,Float> Y=v->y0+fs*v/24f;
            switch(type){
                case "home":
                    path.moveTo(X.apply(4f),Y.apply(11f));path.lineTo(X.apply(12f),Y.apply(4f));
                    path.lineTo(X.apply(20f),Y.apply(11f));
                    path.moveTo(X.apply(6f),Y.apply(9.5f));path.lineTo(X.apply(6f),Y.apply(20f));
                    path.lineTo(X.apply(18f),Y.apply(20f));path.lineTo(X.apply(18f),Y.apply(9.5f));
                    c.drawPath(path,p);break;
                case "search":
                    c.drawCircle(X.apply(10.5f),Y.apply(10.5f),s*6f/24f,p);
                    c.drawLine(X.apply(15f),Y.apply(15f),X.apply(20.5f),Y.apply(20.5f),p);break;
                case "library":
                    c.drawLine(X.apply(4f),Y.apply(5f),X.apply(4f),Y.apply(19f),p);
                    c.drawLine(X.apply(9f),Y.apply(5f),X.apply(9f),Y.apply(19f),p);
                    path.moveTo(X.apply(14f),Y.apply(6f));path.lineTo(X.apply(19f),Y.apply(19f));
                    c.drawPath(path,p);break;
                case "settings": case "sliders":
                    float[][] rows={{7f,15f},{12f,8f},{17f,17f}};
                    for(float[] r:rows){
                        c.drawLine(X.apply(4f),Y.apply(r[0]),X.apply(20f),Y.apply(r[0]),p);
                        c.drawCircle(X.apply(r[1]),Y.apply(r[0]),s*2.1f/24f,f);}break;
                case "play":
                    path.moveTo(X.apply(7f),Y.apply(4.5f));path.lineTo(X.apply(7f),Y.apply(19.5f));
                    path.lineTo(X.apply(19.5f),Y.apply(12f));path.close();c.drawPath(path,f);break;
                case "pause":
                    c.drawRoundRect(X.apply(6f),Y.apply(5f),X.apply(10f),Y.apply(19f),s*0.04f,s*0.04f,f);
                    c.drawRoundRect(X.apply(14f),Y.apply(5f),X.apply(18f),Y.apply(19f),s*0.04f,s*0.04f,f);break;
                case "next":
                    path.moveTo(X.apply(5f),Y.apply(5.5f));path.lineTo(X.apply(5f),Y.apply(18.5f));
                    path.lineTo(X.apply(15.5f),Y.apply(12f));path.close();c.drawPath(path,f);
                    c.drawRoundRect(X.apply(17f),Y.apply(5.5f),X.apply(19.5f),Y.apply(18.5f),s*0.04f,s*0.04f,f);break;
                case "prev":
                    path.moveTo(X.apply(19f),Y.apply(5.5f));path.lineTo(X.apply(19f),Y.apply(18.5f));
                    path.lineTo(X.apply(8.5f),Y.apply(12f));path.close();c.drawPath(path,f);
                    c.drawRoundRect(X.apply(4.5f),Y.apply(5.5f),X.apply(7f),Y.apply(18.5f),s*0.04f,s*0.04f,f);break;
                case "shuffle":
                    path.moveTo(X.apply(3f),Y.apply(7f));
                    path.cubicTo(X.apply(9f),Y.apply(7f),X.apply(15f),Y.apply(17f),X.apply(20f),Y.apply(17f));
                    path.moveTo(X.apply(3f),Y.apply(17f));
                    path.cubicTo(X.apply(9f),Y.apply(17f),X.apply(15f),Y.apply(7f),X.apply(20f),Y.apply(7f));
                    c.drawPath(path,p);path.reset();
                    path.moveTo(X.apply(16.5f),Y.apply(3.8f));path.lineTo(X.apply(20.2f),Y.apply(7f));path.lineTo(X.apply(16.5f),Y.apply(10.2f));
                    path.moveTo(X.apply(16.5f),Y.apply(13.8f));path.lineTo(X.apply(20.2f),Y.apply(17f));path.lineTo(X.apply(16.5f),Y.apply(20.2f));
                    c.drawPath(path,p);break;
                case "repeat": case "repeat1":
                    path.moveTo(X.apply(17f),Y.apply(6f));path.lineTo(X.apply(7f),Y.apply(6f));
                    path.arcTo(new RectF(X.apply(3.5f),Y.apply(6f),X.apply(10.5f),Y.apply(13f)),-90,-180,false);
                    path.moveTo(X.apply(7f),Y.apply(18f));path.lineTo(X.apply(17f),Y.apply(18f));
                    path.arcTo(new RectF(X.apply(13.5f),Y.apply(11f),X.apply(20.5f),Y.apply(18f)),90,-180,false);
                    c.drawPath(path,p);path.reset();
                    path.moveTo(X.apply(14f),Y.apply(2.8f));path.lineTo(X.apply(17.4f),Y.apply(6f));path.lineTo(X.apply(14f),Y.apply(9.2f));
                    path.moveTo(X.apply(10f),Y.apply(14.8f));path.lineTo(X.apply(6.6f),Y.apply(18f));path.lineTo(X.apply(10f),Y.apply(21.2f));
                    c.drawPath(path,p);
                    if(type.equals("repeat1")){
                        Paint tp=new Paint(Paint.ANTI_ALIAS_FLAG);tp.setColor(color);
                        tp.setTextSize(s*0.34f);tp.setTypeface(Typeface.DEFAULT_BOLD);
                        tp.setTextAlign(Paint.Align.CENTER);
                        c.drawText("1",X.apply(12f),Y.apply(15.2f),tp);}break;
                case "heart": case "heartFill":
                    path.moveTo(X.apply(12f),Y.apply(20f));
                    path.cubicTo(X.apply(4f),Y.apply(14.5f),X.apply(3f),Y.apply(9f),X.apply(6.2f),Y.apply(5.8f));
                    path.cubicTo(X.apply(8.6f),Y.apply(3.6f),X.apply(11.4f),Y.apply(4.6f),X.apply(12f),Y.apply(7f));
                    path.cubicTo(X.apply(12.6f),Y.apply(4.6f),X.apply(15.4f),Y.apply(3.6f),X.apply(17.8f),Y.apply(5.8f));
                    path.cubicTo(X.apply(21f),Y.apply(9f),X.apply(20f),Y.apply(14.5f),X.apply(12f),Y.apply(20f));
                    path.close();
                    if(type.equals("heartFill"))c.drawPath(path,f);else c.drawPath(path,p);
                    break;
                case "mic":
                    c.drawRoundRect(X.apply(9f),Y.apply(3f),X.apply(15f),Y.apply(14f),s*3f/24f,s*3f/24f,p);
                    path.moveTo(X.apply(5.5f),Y.apply(11f));
                    path.arcTo(new RectF(X.apply(5.5f),Y.apply(5f),X.apply(18.5f),Y.apply(18f)),180,-180,false);
                    c.drawPath(path,p);
                    c.drawLine(X.apply(12f),Y.apply(18f),X.apply(12f),Y.apply(21f),p);break;
                case "download":
                    c.drawLine(X.apply(12f),Y.apply(4f),X.apply(12f),Y.apply(15f),p);
                    path.moveTo(X.apply(6.5f),Y.apply(10f));path.lineTo(X.apply(12f),Y.apply(15.5f));path.lineTo(X.apply(17.5f),Y.apply(10f));
                    path.moveTo(X.apply(4.5f),Y.apply(19.5f));path.lineTo(X.apply(19.5f),Y.apply(19.5f));
                    c.drawPath(path,p);break;
                case "plus":
                    c.drawLine(X.apply(12f),Y.apply(5f),X.apply(12f),Y.apply(19f),p);
                    c.drawLine(X.apply(5f),Y.apply(12f),X.apply(19f),Y.apply(12f),p);break;
                case "chevronDown":
                    path.moveTo(X.apply(5f),Y.apply(9f));path.lineTo(X.apply(12f),Y.apply(16f));path.lineTo(X.apply(19f),Y.apply(9f));
                    c.drawPath(path,p);break;
                case "chevronLeft":
                    path.moveTo(X.apply(15f),Y.apply(5f));path.lineTo(X.apply(8f),Y.apply(12f));path.lineTo(X.apply(15f),Y.apply(19f));
                    c.drawPath(path,p);break;
                case "note":
                    path.moveTo(X.apply(9f),Y.apply(18f));path.lineTo(X.apply(9f),Y.apply(5f));
                    path.lineTo(X.apply(19f),Y.apply(3f));path.lineTo(X.apply(19f),Y.apply(16f));
                    c.drawPath(path,p);
                    c.drawOval(new RectF(X.apply(3.5f),Y.apply(15.5f),X.apply(9.5f),Y.apply(20f)),f);
                    c.drawOval(new RectF(X.apply(13.5f),Y.apply(13.5f),X.apply(19.5f),Y.apply(18f)),f);break;
                case "check":
                    path.moveTo(X.apply(4.5f),Y.apply(12.5f));path.lineTo(X.apply(9.5f),Y.apply(17.5f));path.lineTo(X.apply(19.5f),Y.apply(6.5f));
                    c.drawPath(path,p);break;
                case "circle":
                    c.drawCircle(X.apply(12f),Y.apply(12f),s*8.5f/24f,p);break;
                case "more":
                    c.drawCircle(X.apply(12f),Y.apply(5f),s*1.9f/24f,f);
                    c.drawCircle(X.apply(12f),Y.apply(12f),s*1.9f/24f,f);
                    c.drawCircle(X.apply(12f),Y.apply(19f),s*1.9f/24f,f);break;
                case "trash":
                    path.moveTo(X.apply(4f),Y.apply(7f));path.lineTo(X.apply(20f),Y.apply(7f));
                    path.moveTo(X.apply(9f),Y.apply(7f));path.lineTo(X.apply(9.5f),Y.apply(4f));
                    path.lineTo(X.apply(14.5f),Y.apply(4f));path.lineTo(X.apply(15f),Y.apply(7f));
                    path.moveTo(X.apply(6f),Y.apply(7f));path.lineTo(X.apply(7f),Y.apply(20f));
                    path.lineTo(X.apply(17f),Y.apply(20f));path.lineTo(X.apply(18f),Y.apply(7f));
                    path.moveTo(X.apply(10f),Y.apply(11f));path.lineTo(X.apply(10f),Y.apply(16.5f));
                    path.moveTo(X.apply(14f),Y.apply(11f));path.lineTo(X.apply(14f),Y.apply(16.5f));
                    c.drawPath(path,p);break;
                case "x":
                    c.drawLine(X.apply(6f),Y.apply(6f),X.apply(18f),Y.apply(18f),p);
                    c.drawLine(X.apply(18f),Y.apply(6f),X.apply(6f),Y.apply(18f),p);break;
                case "sort":
                    path.moveTo(X.apply(7f),Y.apply(4f));path.lineTo(X.apply(7f),Y.apply(20f));
                    path.moveTo(X.apply(3.8f),Y.apply(7.2f));path.lineTo(X.apply(7f),Y.apply(3.8f));path.lineTo(X.apply(10.2f),Y.apply(7.2f));
                    path.moveTo(X.apply(17f),Y.apply(20f));path.lineTo(X.apply(17f),Y.apply(4f));
                    path.moveTo(X.apply(13.8f),Y.apply(16.8f));path.lineTo(X.apply(17f),Y.apply(20.2f));path.lineTo(X.apply(20.2f),Y.apply(16.8f));
                    c.drawPath(path,p);break;
                case "clock":
                    c.drawCircle(X.apply(12f),Y.apply(12f),s*8.5f/24f,p);
                    path.moveTo(X.apply(12f),Y.apply(7f));path.lineTo(X.apply(12f),Y.apply(12f));
                    path.lineTo(X.apply(15.5f),Y.apply(14f));c.drawPath(path,p);break;
                case "bars":
                    float[] hs={0.45f,0.85f,0.6f};
                    for(int i=0;i<3;i++){
                        float bx=X.apply(5f+i*5.5f);
                        c.drawRoundRect(bx,Y.apply(20f-14f*hs[i]),bx+s*2.6f/24f,Y.apply(20f),s*0.05f,s*0.05f,f);}break;
                default:c.drawCircle(w/2,h/2,s*0.3f,f);
            }
        }
    }
    IconView icon(String type,int color,int sizeDp){
        IconView iv=new IconView(type,color);iv.setLayoutParams(lp(dp(sizeDp),dp(sizeDp)));return iv;}

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("pure",MODE_PRIVATE);
        applyThemeColors();loadPrefs();
        player=new MediaPlayer();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
        player.setOnCompletionListener(mp->{if(mp==player)onComplete();});
        try{player.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);}catch(Exception ignored){}
        PlaybackService.listener=this;
        initFx();buildUi();requestPerms();scanLibrary();
        handler.post(ticker);
        handleWidgetAction(getIntent());
    }
    void loadPrefs(){
        try{favorites=new HashSet<>(Arrays.asList(new JSONArray(prefs.getString("favorites","[]"))
            .toString().replaceAll("[\\[\\]\"]","").split(",")));}
        catch(Exception e){favorites=new HashSet<>();}
        favorites.remove("");
        try{playlists=new JSONObject(prefs.getString("playlists","{}"));}
        catch(Exception e){playlists=new JSONObject();}
        shuffle=prefs.getBoolean("shuffle",false);repeatMode=prefs.getInt("repeat",0);
        crossfadeSec=prefs.getInt("crossfadeSec",0);
        normalizeOn=prefs.getBoolean("normalizeOn",false);
        dlQuality=prefs.getInt("dlQuality",2);
        sortMode=prefs.getString("sortMode","name_asc");
        playlistSortMode=prefs.getString("playlistSortMode","manual");
        try{JSONObject pc=new JSONObject(prefs.getString("playCounts","{}"));
            Iterator<String> it=pc.keys();
            while(it.hasNext()){String k=it.next();playCounts.put(k,pc.optInt(k));}
        }catch(Exception ignored){}
    }
    void savePrefs(){
        prefs.edit().putString("favorites",new JSONArray(favorites).toString())
            .putString("playlists",playlists.toString())
            .putBoolean("shuffle",shuffle).putInt("repeat",repeatMode)
            .putInt("crossfadeSec",crossfadeSec)
            .putBoolean("normalizeOn",normalizeOn).putInt("dlQuality",dlQuality)
            .putString("sortMode",sortMode).putString("playlistSortMode",playlistSortMode)
            .putString("playCounts",new JSONObject(playCounts).toString()).apply();
    }
    void initFx(){
        try{eq=new Equalizer(0,player.getAudioSessionId());eq.setEnabled(prefs.getBoolean("eqOn",false));
            for(short i=0;i<eq.getNumberOfBands();i++)eq.setBandLevel(i,(short)prefs.getInt("eq"+i,0));
        }catch(Exception ignored){}
        try{bass=new BassBoost(0,player.getAudioSessionId());bass.setEnabled(prefs.getBoolean("bassOn",false));
            bass.setStrength((short)prefs.getInt("bass",0));}catch(Exception ignored){}
        try{virt=new Virtualizer(0,player.getAudioSessionId());virt.setEnabled(prefs.getBoolean("virtOn",false));
            virt.setStrength((short)prefs.getInt("virt",0));}catch(Exception ignored){}
    }
    void requestPerms(){
        List<String> need=new ArrayList<>();
        String p=Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO
            :Manifest.permission.READ_EXTERNAL_STORAGE;
        if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)need.add(p);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            !=PackageManager.PERMISSION_GRANTED)need.add(Manifest.permission.POST_NOTIFICATIONS);
        if(!need.isEmpty())requestPermissions(need.toArray(new String[0]),1);
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);setIntent(i);
        if(i!=null&&i.getBooleanExtra("open_now",false)&&current()!=null)showNowPlaying();
        handleWidgetAction(i);
    }
    /** Aksi tombol widget bila aplikasi belum hidup saat ditekan. */
    void handleWidgetAction(Intent i){
        if(i==null)return;
        String a=i.getStringExtra("widget_action");
        if(a==null)return;
        handler.postDelayed(()->{
            switch(a){
                case "next":next(true);break;
                case "prev":prev();break;
                case "play":
                    if(current()!=null)togglePlay();
                    else if(!library.isEmpty())playQueue(new ArrayList<>(library),0);
                    break;
            }},400);
    }
    @Override public void onRequestPermissionsResult(int c,String[] p,int[] g){scanLibrary();}

    // ---------- Kerangka ----------
    void buildUi(){
        frame=new FrameLayout(this);
        frame.setBackground(gradient(bg,bg2,0));
        LinearLayout main=new LinearLayout(this);main.setOrientation(LinearLayout.VERTICAL);
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        main.addView(content,lpw(-1,0,1));
        selectionBar=new LinearLayout(this);selectionBar.setOrientation(LinearLayout.VERTICAL);
        selectionBar.setVisibility(View.GONE);
        main.addView(selectionBar);
        main.addView(buildMini());
        main.addView(buildBottomNav());
        frame.addView(main,new FrameLayout.LayoutParams(-1,-1));
        setContentView(frame);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(surface);
        if(!dark)getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        showTab();updateNowUi();
    }
    View buildMini(){
        LinearLayout wrap=new LinearLayout(this);wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(10),dp(4),dp(10),dp(6));
        miniCard=new LinearLayout(this);miniCard.setOrientation(LinearLayout.VERTICAL);
        miniCard.setBackground(rounded(mix(card,accent,dark?0.14f:0.08f),16));
        miniCard.setElevation(dp(6));miniCard.setVisibility(View.GONE);
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(10),dp(9),dp(6),dp(9));
        miniCover=roundedImage(10);row.addView(miniCover,lp(dp(50),dp(50)));
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12),0,dp(4),0);
        miniTitle=tv("",15,text,true);miniTitle.setSingleLine(true);
        miniTitle.setEllipsize(TextUtils.TruncateAt.END);
        miniArtist=tv("",13,sub,false);miniArtist.setSingleLine(true);
        miniArtist.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(miniTitle);col.addView(miniArtist);
        row.addView(col,lpw(0,-2,1));
        btnMiniPlayIcon=icon("play",text,52);
        btnMiniPlayIcon.setContentDescription("Putar atau jeda");btnMiniPlayIcon.setOnClickListener(v->togglePlay());row.addView(btnMiniPlayIcon);
        IconView nx=icon("next",text,52);nx.setContentDescription("Lagu berikutnya");nx.setOnClickListener(v->next(true));row.addView(nx);
        miniCard.addView(row);
        // garis progress mini player kini SeekBar sungguhan: bisa diketuk/
        // digeser untuk lompat ke menit/detik tertentu. Area sentuh 36dp
        // (track tetap tipis), tidak menutupi tombol play/next di baris atas.
        miniSeek=makeSeek(true);miniSeek.setMax(1000);miniSeek.setProgress(0);
        miniSeek.setContentDescription("Geser untuk memindah posisi lagu");
        miniSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar sb,int pr,boolean u){
                if(u){try{int dur=player.getDuration();
                    if(dur>0&&timeCur!=null)timeCur.setText(fmt((long)pr*dur/1000));
                }catch(Exception ignored){}}}
            public void onStartTrackingTouch(SeekBar sb){miniDragging=true;
                if(sb.getParent()!=null)
                    sb.getParent().requestDisallowInterceptTouchEvent(true);}
            public void onStopTrackingTouch(SeekBar sb){miniDragging=false;
                try{int dur=player.getDuration();
                    if(dur>0)doSeek((int)((long)sb.getProgress()*dur/1000));
                }catch(Exception ignored){}}});
        tapToSeek(miniSeek,true);
        LinearLayout.LayoutParams pp=lp(-1,dp(36));pp.setMargins(dp(8),0,dp(8),0);
        miniCard.addView(miniSeek,pp);
        miniCard.setOnClickListener(v->showNowPlaying());
        // swipe kiri = lagu berikutnya, kanan = lagu sebelumnya.
        // Tombol play/next dan seekbar adalah anak yang mengonsumsi
        // sentuhannya sendiri, jadi swipe tidak mengganggu mereka;
        // ketukan biasa tetap membuka Now Playing.
        miniCard.setOnTouchListener(new SwipeListener(miniCard,true));
        miniCard.setContentDescription(
            "Pemutar mini. Ketuk untuk membuka, geser kiri lagu berikutnya, geser kanan lagu sebelumnya");
        wrap.addView(miniCard);return wrap;
    }
    View buildBottomNav(){
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(surface);
        // padding bawah ekstra agar tab tidak mepet gesture bar sistem
        nav.setPadding(dp(4),dp(2),dp(4),dp(10));
        nav.setElevation(dp(10));
        String[][] tabs={{"home","home","Beranda"},{"search","search","Cari"},
            {"playlists","library","Playlist"},{"settings","settings","Pengaturan"}};
        navIcons.clear();navLabels.clear();
        for(String[] t:tabs){
            LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);item.setClickable(true);item.setFocusable(true);
            item.setContentDescription("Tab "+t[2]);
            // seluruh sel (1/4 lebar layar x 68dp) yang menerima sentuhan,
            // dengan ripple sebagai umpan balik visual saat ditekan
            item.setBackground(ripple(mix(accent,0xFFFFFFFF,0.25f),16));
            IconView iv=icon(t[1],sub,28);
            iv.setClickable(false);iv.setFocusable(false);
            TextView lb=tv(t[2],12,sub,false);lb.setGravity(Gravity.CENTER);
            lb.setClickable(false);lb.setFocusable(false);
            item.addView(iv);item.addView(lb);
            navIcons.put(t[0],iv);navLabels.put(t[0],lb);
            item.setOnClickListener(v->{
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                clearSelection();currentTab=t[0];showTab();renderSelectionBar();});
            nav.addView(item,lpw(0,dp(68),1));
        }
        updateNavSelection();return nav;
    }
    void updateNavSelection(){
        for(Map.Entry<String,IconView> e:navIcons.entrySet()){
            boolean sel=e.getKey().equals(currentTab);
            e.getValue().setIconColor(sel?accent:sub);
            TextView lb=navLabels.get(e.getKey());
            if(lb!=null){lb.setTextColor(sel?accent:sub);
                lb.setTypeface(Typeface.create("sans-serif-medium",sel?Typeface.BOLD:Typeface.NORMAL));}
        }
    }
    void saveMainScroll(){
        if(mainScroll!=null&&mainScrollKey!=null)
            scrollPos.put(mainScrollKey,mainScroll.getScrollY());}
    void showTab(){
        saveMainScroll();
        viewType="tab";collectionName=null;collectionIsPlaylist=false;
        updateNavSelection();content.removeAllViews();
        switch(currentTab){
            case "search":showSearch();break;
            case "playlists":showPlaylists();break;
            case "settings":showSettings();break;
            default:showHome();
        }
    }
    ScrollView scroller(LinearLayout col){return scroller(col,null);}
    /** ScrollView daftar utama: posisi scroll disimpan terus-menerus dan
        dipulihkan saat layar yang sama dibangun ulang (refresh setelah
        tandai/metadata/scan), jadi daftar tidak kembali ke atas. */
    ScrollView scroller(LinearLayout col,String key){
        ScrollView sv=new ScrollView(this);sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);sv.addView(col);
        if(key!=null){
            mainScroll=sv;mainScrollKey=key;
            sv.setOnScrollChangeListener((v,x,y,ox,oy)->scrollPos.put(key,y));
            Integer y=scrollPos.get(key);
            if(y!=null&&y>0)sv.post(()->{sv.scrollTo(0,y);
                sv.post(()->sv.scrollTo(0,y));});
        }
        return sv;}

    // ---------- Beranda ----------
    void showHome(){
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0,0,0,dp(24));
        LinearLayout header=new LinearLayout(this);header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(20),dp(20),dp(16),dp(4));
        LinearLayout hcol=new LinearLayout(this);hcol.setOrientation(LinearLayout.VERTICAL);
        int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greet=hour<11?"Selamat pagi":hour<15?"Selamat siang":hour<19?"Selamat sore":"Selamat malam";
        hcol.addView(tv(greet,24,text,true));
        hcol.addView(tv("Pure Music Player \u2022 "+library.size()+" lagu",13,sub,false));
        header.addView(hcol,lpw(0,-2,1));
        IconView add=icon("plus",text,42);add.setCircleBg(card);
        add.setOnClickListener(v->pickFiles());header.addView(add);
        col.addView(header);
        col.addView(localSearchBar());
        homeSections=new LinearLayout(this);homeSections.setOrientation(LinearLayout.VERTICAL);
        homeSections.addView(heroCard());
        List<Song> favs=LibrarySort.sorted(favoriteSongs(),sortMode,playCounts);
        if(!favs.isEmpty()){homeSections.addView(sectionTitle("Favorit kamu"));
            homeSections.addView(horizontalCards(favs));}
        List<String> names=playlistNames();
        if(!names.isEmpty()){homeSections.addView(sectionTitle("Playlist"));
            homeSections.addView(playlistCardsRow(names));}
        col.addView(homeSections);
        LinearLayout listHead=new LinearLayout(this);listHead.setGravity(Gravity.CENTER_VERTICAL);
        listHead.setPadding(dp(20),dp(22),dp(16),dp(6));
        homeListTitle=tv("Semua lagu",19,text,true);
        listHead.addView(homeListTitle,lpw(0,-2,1));
        listHead.addView(sortButton(false));
        col.addView(listHead);
        homeResults=new LinearLayout(this);homeResults.setOrientation(LinearLayout.VERTICAL);
        col.addView(homeResults);
        renderHomeResults();
        content.addView(scroller(col,"tab:home"),lp(-1,-1));
    }
    /** Search bar lagu lokal (beda dari tab Cari online yt-dlp). */
    View localSearchBar(){
        LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);bar.setBackground(rounded(card,999));
        bar.setPadding(dp(16),dp(2),dp(6),dp(2));
        LinearLayout.LayoutParams bp=lp(-1,-2);bp.setMargins(dp(16),dp(10),dp(16),dp(2));
        bar.setLayoutParams(bp);
        bar.addView(icon("search",sub,22));
        EditText et=new EditText(this);
        et.setHint("Cari lagu di HP ini\u2026 judul, artis, album");
        et.setText(localQuery);et.setSelection(localQuery.length());
        et.setTextColor(text);et.setHintTextColor(sub);et.setTextSize(15);
        et.setBackgroundColor(0x00000000);et.setSingleLine(true);
        et.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        et.setPadding(dp(10),dp(10),dp(6),dp(10));
        bar.addView(et,lpw(0,-2,1));
        IconView clear=icon("x",sub,44);
        clear.setVisibility(localQuery.isEmpty()?View.GONE:View.VISIBLE);
        clear.setOnClickListener(v->{localQuery="";et.setText("");renderHomeResults();});
        bar.addView(clear);
        et.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence c,int a,int b,int d){}
            public void onTextChanged(CharSequence c,int a,int b,int d){}
            public void afterTextChanged(Editable e){
                String q=e.toString();
                clear.setVisibility(q.isEmpty()?View.GONE:View.VISIBLE);
                if(!q.equals(localQuery)){localQuery=q;renderHomeResults();}}});
        return bar;
    }
    /** Isi daftar Beranda: hasil filter lokal (bila mencari) atau Semua lagu, terurut sortir. */
    void renderHomeResults(){
        if(homeResults==null)return;
        homeResults.removeAllViews();
        boolean searching=!localQuery.trim().isEmpty();
        if(homeSections!=null)homeSections.setVisibility(searching?View.GONE:View.VISIBLE);
        List<Song> shown=LibrarySort.sorted(
            LibrarySort.filter(library,localQuery),sortMode,playCounts);
        if(homeListTitle!=null)homeListTitle.setText(searching?
            "Hasil pencarian lokal ("+shown.size()+")":"Semua lagu");
        TextView hint=tv(searching?
            "Pencarian di library HP ini \u2022 urutan: "+LibrarySort.label(sortMode)
            :"Tekan lama lagu untuk menandai \u2022 urutan: "+LibrarySort.label(sortMode),
            12,sub,false);
        hint.setPadding(dp(20),0,dp(20),dp(6));homeResults.addView(hint);
        if(library.isEmpty()){
            TextView e=tv("Belum ada lagu di HP ini.\nIzinkan akses audio, ketuk tombol + untuk memilih file, "+
                "atau cari & download lagu dari tab Cari (yt-dlp).",15,sub,false);
            e.setPadding(dp(20),dp(6),dp(20),0);homeResults.addView(e);
        }else if(shown.isEmpty()){
            TextView e=tv("Tidak ditemukan lagu yang cocok dengan \""+localQuery.trim()+"\" di HP ini.\n"+
                "Coba kata lain, atau download dari tab Cari (yt-dlp).",15,sub,false);
            e.setPadding(dp(20),dp(10),dp(20),dp(12));homeResults.addView(e);
            TextView clearBtn=pill("Hapus kata kunci",card,text,true);
            LinearLayout.LayoutParams cp=lp(-2,-2);cp.setMargins(dp(20),0,0,0);
            clearBtn.setLayoutParams(cp);
            clearBtn.setOnClickListener(v->{localQuery="";showTab();});
            homeResults.addView(clearBtn);
        }else for(int i=0;i<shown.size();i++)homeResults.addView(songRow(shown,i));
    }
    View sortButton(boolean forPlaylist){
        LinearLayout b=new LinearLayout(this);b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(rounded(card,999));b.setPadding(dp(14),dp(10),dp(16),dp(10));b.setMinimumHeight(dp(48));
        b.setClickable(true);
        b.addView(icon("sort",accent,18));
        String cur=forPlaylist?playlistSortMode:sortMode;
        TextView t=tv(forPlaylist&&cur.equals("manual")?"Urutan manual":LibrarySort.label(cur),
            13,text,true);
        t.setPadding(dp(6),0,0,0);b.addView(t);
        b.setOnClickListener(v->sortDialog(forPlaylist));
        return b;
    }
    void sortDialog(boolean forPlaylist){
        List<String> modes=new ArrayList<>();
        List<String> labels=new ArrayList<>();
        if(forPlaylist){modes.add("manual");labels.add("Urutan manual (sesuai ditambahkan)");}
        for(int i=0;i<LibrarySort.MODES.length;i++){
            modes.add(LibrarySort.MODES[i]);labels.add(LibrarySort.LABELS[i]);}
        String cur=forPlaylist?playlistSortMode:sortMode;
        int checked=Math.max(0,modes.indexOf(cur));
        new AlertDialog.Builder(this)
            .setTitle(forPlaylist?"Urutkan tampilan playlist":"Urutkan lagu")
            .setSingleChoiceItems(labels.toArray(new String[0]),checked,(d,w)->{
                if(forPlaylist)playlistSortMode=modes.get(w);else sortMode=modes.get(w);
                savePrefs();d.dismiss();refreshCurrentView();})
            .setNegativeButton("Batal",null).show();
    }
    View heroCard(){
        LinearLayout hero=new LinearLayout(this);hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setBackground(gradient(mix(accent,0xFF000000,0.25f),mix(accent,0xFF7B1FA2,0.45f),20));
        hero.setPadding(dp(20),dp(18),dp(16),dp(18));
        LinearLayout.LayoutParams hp=lp(-1,-2);hp.setMargins(dp(16),dp(14),dp(16),dp(2));
        hero.setLayoutParams(hp);hero.setElevation(dp(4));
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        col.addView(tv("Campuran untukmu",19,0xFFFFFFFF,true));
        col.addView(tv(library.size()+" lagu • "+favoriteSongs().size()+" favorit • "+
            playlistNames().size()+" playlist",13,0xFFE8E8E8,false));
        TextView play=pill("Putar acak",0xFFFFFFFF,0xFF121218,true);
        play.setOnClickListener(v->{
            if(library.isEmpty()){toast("Belum ada lagu");return;}
            shuffle=true;savePrefs();
            playQueue(new ArrayList<>(library),new Random().nextInt(library.size()));});
        LinearLayout.LayoutParams pp=lp(-2,-2);pp.setMargins(0,dp(12),0,0);
        col.addView(play,pp);
        hero.addView(col,lpw(0,-2,1));
        hero.addView(icon("note",0xFFFFFFFF,64));
        return hero;
    }
    View horizontalCards(List<Song> songs){
        HorizontalScrollView hs=new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(16),0,dp(8),dp(4));
        for(int i=0;i<songs.size();i++){
            Song s=songs.get(i);final int idx=i;
            LinearLayout cardL=new LinearLayout(this);cardL.setOrientation(LinearLayout.VERTICAL);
            cardL.setPadding(0,0,dp(14),0);cardL.setClickable(true);
            FrameLayout coverWrap=new FrameLayout(this);
            ImageView iv=roundedImage(14);iv.setImageBitmap(coverBitmap(s,400));
            coverWrap.addView(iv,new FrameLayout.LayoutParams(dp(132),dp(132)));
            IconView badge=icon("check",0xFFFFFFFF,30);badge.setCircleBg(accent);
            badge.setVisibility(selectionMode&&selectedUris.contains(s.uri)?View.VISIBLE:View.GONE);
            FrameLayout.LayoutParams bpp=new FrameLayout.LayoutParams(dp(30),dp(30));
            bpp.gravity=Gravity.TOP|Gravity.END;bpp.setMargins(0,dp(8),dp(8),0);
            coverWrap.addView(badge,bpp);
            cardL.addView(coverWrap,lp(dp(132),dp(132)));
            TextView t=tv(s.title,14,text,true);t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);margins(t,2,8,0,0);
            cardL.addView(t,lp(dp(132),-2));
            TextView a=tv(s.artist,12,sub,false);a.setSingleLine(true);
            a.setEllipsize(TextUtils.TruncateAt.END);margins(a,2,1,0,0);
            cardL.addView(a,lp(dp(132),-2));
            cardL.setOnClickListener(v->{
                if(selectionMode){toggleSelected(s);
                    badge.setVisibility(selectedUris.contains(s.uri)?View.VISIBLE:View.GONE);}
                else playQueue(new ArrayList<>(songs),idx);});
            cardL.setOnLongClickListener(v->{enterSelection(songs,s,"favorites");return true;});
            row.addView(cardL);
        }
        hs.addView(row);return hs;
    }
    View playlistCardsRow(List<String> names){
        HorizontalScrollView hs=new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(16),0,dp(8),dp(4));
        for(String name:names){
            List<Song> songs=playlistSongs(name);
            LinearLayout cardL=new LinearLayout(this);cardL.setOrientation(LinearLayout.VERTICAL);
            cardL.setPadding(0,0,dp(14),0);cardL.setClickable(true);
            FrameLayout cover=new FrameLayout(this);
            ImageView iv=roundedImage(14);
            iv.setImageBitmap(songs.isEmpty()?placeholder(name):coverBitmap(songs.get(0),400));
            cover.addView(iv,new FrameLayout.LayoutParams(dp(132),dp(132)));
            IconView badge=icon("library",0xFFFFFFFF,34);badge.setCircleBg(0x66000000);
            FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(dp(34),dp(34));
            bp.gravity=Gravity.BOTTOM|Gravity.END;bp.setMargins(0,0,dp(8),dp(8));
            cover.addView(badge,bp);cardL.addView(cover);
            TextView t=tv(name,14,text,true);t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);margins(t,2,8,0,0);
            cardL.addView(t,lp(dp(132),-2));
            TextView a=tv(songs.size()+" lagu",12,sub,false);margins(a,2,1,0,0);
            cardL.addView(a);
            cardL.setOnClickListener(v->openPlaylist(name));
            row.addView(cardL);
        }
        hs.addView(row);return hs;
    }
    View songRow(List<Song> songs,int i){return songRow(songs,i,"library");}
    View songRow(List<Song> songs,int i,String context){
        Song s=songs.get(i);
        boolean isCurrent=current()!=null&&current().uri.equals(s.uri);
        boolean marked=selectionMode&&selectedUris.contains(s.uri);
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(16),dp(7),dp(8),dp(7));
        row.setClickable(true);
        if(marked)row.setBackground(rounded(mix(card,accent,dark?0.22f:0.14f),14));
        else if(isCurrent)row.setBackground(rounded(mix(card,accent,dark?0.16f:0.10f),14));
        IconView check=null;
        if(selectionMode){
            check=icon(marked?"check":"circle",marked?0xFFFFFFFF:sub,30);
            if(marked)check.setCircleBg(accent);
            margins(check,0,0,10,0);row.addView(check);
        }
        ImageView iv=roundedImage(10);iv.setImageBitmap(coverBitmap(s));
        row.addView(iv,lp(dp(56),dp(56)));
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14),0,dp(6),0);
        TextView t1=tv(s.title,16,isCurrent?accent:text,isCurrent);
        t1.setSingleLine(true);t1.setEllipsize(TextUtils.TruncateAt.END);
        TextView t2=tv(s.artist+"  \u2022  "+fmt(s.duration),13,sub,false);
        t2.setSingleLine(true);t2.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t1);col.addView(t2);
        row.addView(col,lpw(0,-2,1));
        if(!selectionMode){
            // slot indikator tetap: highlight lagu aktif bisa diperbarui
            // di tempat tanpa membangun ulang daftar (scroll tidak reset)
            FrameLayout slot=new FrameLayout(this);
            if(isCurrent)slot.addView(icon("bars",accent,24),
                new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));
            else if(favorites.contains(s.uri))slot.addView(icon("heartFill",accent,20),
                new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));
            row.addView(slot,lp(dp(26),dp(26)));
            SongRowRef ref=new SongRowRef();
            ref.row=row;ref.title=t1;ref.slot=slot;ref.song=s;
            songRowRefs.add(ref);
            IconView more=icon("more",sub,48);more.setContentDescription("Menu lagu");
            more.setOnClickListener(v->songMenu(s,context));
            row.addView(more);
        }
        final IconView checkRef=check;
        row.setOnClickListener(v->{
            if(selectionMode){toggleSelected(s);boolean m=selectedUris.contains(s.uri);
                if(checkRef!=null){checkRef.setType(m?"check":"circle");
                    checkRef.setIconColor(m?0xFFFFFFFF:sub);
                    checkRef.setCircleBg(m?accent:0);}
                row.setBackground(m?rounded(mix(card,accent,dark?0.22f:0.14f),14):null);}
            else playQueue(new ArrayList<>(songs),i);});
        row.setOnLongClickListener(v->{
            if(selectionMode){row.performClick();}
            else enterSelection(songs,s,context);
            return true;});
        LinearLayout.LayoutParams rp=lp(-1,-2);rp.setMargins(dp(6),0,dp(6),0);
        row.setLayoutParams(rp);return row;
    }
    List<Song> favoriteSongs(){
        List<Song> f=new ArrayList<>();
        for(Song s:library)if(favorites.contains(s.uri))f.add(s);return f;}
    List<String> playlistNames(){
        List<String> names=new ArrayList<>();Iterator<String> it=playlists.keys();
        while(it.hasNext())names.add(it.next());
        Collections.sort(names);return names;}
    void songMenu(Song s){songMenu(s,"library");}
    void songMenu(Song s,String context){
        List<String> items=new ArrayList<>(Arrays.asList(
            "Putar berikutnya","Tambah ke antrian",
            favorites.contains(s.uri)?"Hapus dari Favorit":"Tambah ke Favorit",
            "Tambah ke Playlist\u2026","Tandai lagu","Lengkapi metadata","Pilih metadata\u2026","Lihat Lirik"));
        boolean inPlaylist=context!=null&&context.startsWith("playlist:");
        if(inPlaylist)items.add("Hapus dari playlist");
        new AlertDialog.Builder(this).setTitle(s.title)
            .setItems(items.toArray(new String[0]),(d,w)->{
            String choice=items.get(w);
            if(choice.equals("Putar berikutnya"))playNextInQueue(s,true);
            else if(choice.equals("Tambah ke antrian"))playNextInQueue(s,false);
            else if(choice.endsWith("Favorit")){
                if(favorites.contains(s.uri))favorites.remove(s.uri);else favorites.add(s.uri);
                savePrefs();refreshCurrentView();updateNowUi();}
            else if(choice.startsWith("Tambah ke Playlist"))addToPlaylistDialog(s);
            else if(choice.equals("Tandai lagu")){
                List<Song> scope=context.equals("favorites")?
                        LibrarySort.sorted(favoriteSongs(),sortMode,playCounts)
                    :inPlaylist?displaySongs(context.substring(9),true)
                    :LibrarySort.sorted(LibrarySort.filter(library,localQuery),sortMode,playCounts);
                enterSelection(scope,s,context);}
            else if(choice.equals("Hapus dari playlist"))
                confirmRemoveFromPlaylist(context.substring(9),
                    Collections.singletonList(s.uri));
            else if(choice.equals("Lengkapi metadata"))completeMetadata(s);
            else if(choice.startsWith("Pilih metadata"))showMetadataPicker(s);
            else{playQueue(new ArrayList<>(Collections.singletonList(s)),0);showLyrics();}
        }).show();
    }

    // ---------- Metadata + cover otomatis (v9) ----------
    Song pendingMetadataSong=null; Metadata.Info pendingMetadataInfo=null;
    boolean pendingMetadataAuto=false; boolean batchCancel=false;
    void completeMetadata(Song s){
        ProgressDialog pd=new ProgressDialog(this);
        pd.setTitle("Melengkapi metadata");pd.setMessage(s.title+"\nMencari di iTunes/Deezer…");
        pd.setCancelable(false);pd.show();
        exec.execute(()->{
            Metadata.Result r=Metadata.applyToSong(this,s);
            handler.post(()->{pd.dismiss();
                if(r.ok){afterMetadataApplied(s,s.title,s.artist,r.info);toast(r.message);}
                else if(r.needPermission&&Build.VERSION.SDK_INT>=30){
                    // lagu bukan milik aplikasi: minta izin tulis ke user, lalu ulangi
                    pendingMetadataSong=s;pendingMetadataInfo=null;pendingMetadataAuto=true;
                    try{startIntentSenderForResult(
                        MediaStore.createWriteRequest(getContentResolver(),
                            Collections.singletonList(Uri.parse(s.uri))).getIntentSender(),
                        3,null,0,0,0);}
                    catch(Exception e){toast(r.message);}
                }else toast(r.message);
            });
        });
    }
    void completeAllMetadata(){
        if(library.isEmpty()){toast("Belum ada lagu");return;}
        ProgressDialog pd=new ProgressDialog(this);
        pd.setTitle("Lengkapi semua metadata");
        pd.setMessage("Memeriksa lagu yang cover/albumnya kosong…");
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setCancelable(false);
        batchCancel=false;
        pd.setButton(DialogInterface.BUTTON_NEGATIVE,"Batalkan",
            (d,w)->batchCancel=true);
        pd.show();
        List<Song> all=new ArrayList<>(library);
        exec.execute(()->{
            List<Song> need=new ArrayList<>();
            for(Song s:all)if(Metadata.needsMetadata(this,s))need.add(s);
            handler.post(()->{pd.setMax(Math.max(1,need.size()));pd.setProgress(0);
                pd.setMessage(need.size()+" lagu perlu dilengkapi");});
            int ok=0,notFound=0,failed=0,skipped=0;
            for(int i=0;i<need.size();i++){
                if(batchCancel){skipped=need.size()-i;break;}
                Song s=need.get(i);
                final int idx=i;
                handler.post(()->{pd.setProgress(idx);
                    pd.setMessage((idx+1)+"/"+need.size()+"  "+s.title);});
                String ot=s.title,oa=s.artist;
                Metadata.Result r=Metadata.applyToSong(this,s);
                if(r.ok){ok++;invalidateLyricsCache(ot,oa,s.duration);
                    if(r.info!=null)invalidateLyricsCache(r.info.title,r.info.artist,s.duration);}
                else if(r.notFound)notFound++;else failed++;
            }
            final int fOk=ok,fNf=notFound,fFail=failed,fSkip=skipped,fTotal=need.size();
            handler.post(()->{pd.dismiss();coverCache.clear();scanLibrary();updateNowUi();
                handler.postDelayed(this::refreshCurrentView,600);
                String msg=fTotal==0?"Semua lagu sudah lengkap metadata & cover-nya"
                    :"Metadata: "+fOk+" dilengkapi, "+fNf+" tidak ditemukan, "+fFail+" gagal"
                    +(fSkip>0?", "+fSkip+" dibatalkan":"");
                new AlertDialog.Builder(this).setTitle("Lengkapi semua metadata")
                    .setMessage(msg+(fFail>0?"\n\nYang gagal biasanya file bukan unduhan "
                        +"aplikasi (perlu izin tulis) — lengkapi satu-satu dari menu lagu "
                        +"agar izinnya diminta.":""))
                    .setPositiveButton("OK",null).show();});
        });
    }

    // ---------- Pilih metadata manual + pilih lirik (v13) ----------
    /** Cache lirik lama dibuang; metadata salah = lirik ikut salah. */
    void invalidateLyricsCache(String title,String artist,long duration){
        LyricsCache.delete(this,title,artist,duration);
    }
    /** Sesudah metadata berubah: perbarui objek lagu di semua daftar,
        buang cache lirik lama (judul lama & baru), cari ulang lirik
        dengan judul/artis yang benar bila lagu ini sedang diputar,
        segarkan library/Now Playing/notifikasi/widget. */
    void afterMetadataApplied(Song s,String oldTitle,String oldArtist,Metadata.Info inf){
        invalidateLyricsCache(oldTitle,oldArtist,s.duration);
        if(inf!=null){
            invalidateLyricsCache(inf.title,inf.artist,s.duration);
            if(!inf.title.isEmpty())s.title=inf.title;
            s.artist=inf.artist.isEmpty()?"Unknown":inf.artist;
            s.album=inf.album;
        }
        coverCache.clear();scanLibrary();updateNowUi();
        handler.postDelayed(this::refreshCurrentView,600);
        if(current()!=null&&current().uri.equals(s.uri)){
            Song cur=current();
            cur.title=s.title;cur.artist=s.artist;cur.album=s.album;
            updateNowUi();fetchLyrics(cur);
            if(lyricsScreen!=null)showLyricMessage("Metadata diganti — mencari lirik yang benar…");
        }
    }
    void applyMetadataChoice(Song s,Metadata.Info inf){
        String oldTitle=s.title,oldArtist=s.artist;
        ProgressDialog pd=new ProgressDialog(this);
        pd.setTitle("Menerapkan metadata");pd.setMessage(inf.title.isEmpty()?"Menghapus metadata & cover…":inf.artist+" — "+inf.title);
        pd.setCancelable(false);pd.show();
        // lagu aktif: jeda sebentar agar file tidak terkunci/terpotong saat ditulis
        boolean wasPlaying=false;int resumePos=-1;
        try{if(current()==s&&player.isPlaying()){wasPlaying=true;resumePos=player.getCurrentPosition();player.pause();}}catch(Exception ignored){}
        final boolean wp=wasPlaying;final int rp=resumePos;
        exec.execute(()->{
            Metadata.Result r=Metadata.applyInfoToSong(this,s,inf);
            handler.post(()->{pd.dismiss();
                if(wp&&current()==s){try{if(rp>=0)player.seekTo(rp);player.start();}catch(Exception ignored){}}
                if(r.ok){afterMetadataApplied(s,oldTitle,oldArtist,inf);toast(r.message);}
                else if(r.needPermission&&Build.VERSION.SDK_INT>=30){
                    pendingMetadataSong=s;pendingMetadataInfo=inf;pendingMetadataAuto=false;
                    try{startIntentSenderForResult(
                        MediaStore.createWriteRequest(getContentResolver(),
                            Collections.singletonList(Uri.parse(s.uri))).getIntentSender(),
                        3,null,0,0,0);}
                    catch(Exception e){toast(r.message);}
                }else toast(r.message);
            });
        });
    }
    EditText pickerField(String hint,String value){
        EditText et=new EditText(this);et.setHint(hint);et.setText(value);
        et.setSingleLine(true);et.setTextColor(text);et.setHintTextColor(sub);
        et.setBackground(rounded(card,12));et.setPadding(dp(14),dp(10),dp(14),dp(10));
        return et;
    }
    /** Dialog kandidat metadata iTunes+Deezer + pencarian manual +
        opsi thumbnail YouTube saja / hapus metadata. */
    void showMetadataPicker(Song s){
        String[] ca=Lyrics.cleanTitleArtist(s.title,s.artist);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18),dp(8),dp(18),dp(4));
        EditText titleEt=pickerField("Judul lagu",ca[0]);
        EditText artistEt=pickerField("Artis",ca[1]);
        root.addView(titleEt);LinearLayout.LayoutParams ap=lp(-1,-2);ap.topMargin=dp(8);
        root.addView(artistEt,ap);
        TextView searchBtn=pill("Cari kandidat",accent,0xFFFFFFFF,true);
        LinearLayout.LayoutParams sp=lp(-1,-2);sp.topMargin=dp(10);
        root.addView(searchBtn,sp);
        TextView status=tv("Mencari kandidat di iTunes & Deezer…",13,sub,false);
        status.setPadding(dp(2),dp(10),dp(2),dp(6));root.addView(status);
        ScrollView scroll=new ScrollView(this);
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,lp(-1,dp(340)));
        TextView thumbBtn=pill("Pakai thumbnail YouTube saja",card,text,true);
        LinearLayout.LayoutParams tp=lp(-1,-2);tp.topMargin=dp(10);
        root.addView(thumbBtn,tp);
        TextView clearBtn=pill("Hapus metadata / cover",card,0xFFF44336,true);
        LinearLayout.LayoutParams cp2=lp(-1,-2);cp2.topMargin=dp(8);
        root.addView(clearBtn,cp2);
        AlertDialog dlg=new AlertDialog.Builder(this)
            .setTitle("Pilih metadata — "+s.title).setView(root)
            .setNegativeButton("Batal",null).create();
        Runnable doSearch=()->{
            String t=titleEt.getText().toString().trim();
            String a=artistEt.getText().toString().trim();
            status.setText("Mencari kandidat di iTunes & Deezer…");list.removeAllViews();
            exec.execute(()->{
                List<Metadata.Info> cands=Metadata.candidates(t,a,s.duration);
                handler.post(()->{
                    if(!dlg.isShowing())return;
                    list.removeAllViews();
                    status.setText(cands.isEmpty()
                        ?"Tidak ada kandidat. Ubah judul/artis lalu cari lagi."
                        :cands.size()+" kandidat — ketuk yang benar untuk menerapkan:");
                    for(Metadata.Info inf:cands){
                        LinearLayout row=new LinearLayout(this);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setPadding(dp(8),dp(8),dp(8),dp(8));
                        row.setBackground(rounded(card,14));
                        row.setClickable(true);
                        ImageView iv=roundedImage(10);
                        iv.setImageBitmap(placeholder(inf.title));
                        if(inf.thumbUrl!=null&&!inf.thumbUrl.isEmpty())loadThumb(inf.thumbUrl,iv);
                        row.addView(iv,lp(dp(56),dp(56)));
                        LinearLayout col=new LinearLayout(this);
                        col.setOrientation(LinearLayout.VERTICAL);col.setPadding(dp(12),0,0,0);
                        TextView t1=tv(inf.title,15,text,true);
                        t1.setSingleLine(true);t1.setEllipsize(TextUtils.TruncateAt.END);
                        String meta=inf.artist+(inf.album.isEmpty()?"":" • "+inf.album)
                            +(inf.year.isEmpty()?"":" • "+inf.year)
                            +(inf.durationMs>0?" • "+fmt(inf.durationMs):"")
                            +" • "+inf.source;
                        TextView t2=tv(meta,12,sub,false);
                        t2.setSingleLine(true);t2.setEllipsize(TextUtils.TruncateAt.END);
                        col.addView(t1);col.addView(t2);
                        row.addView(col,lpw(0,-2,1));
                        row.setOnClickListener(v->{dlg.dismiss();applyMetadataChoice(s,inf);});
                        LinearLayout.LayoutParams rp=lp(-1,-2);rp.topMargin=dp(8);
                        list.addView(row,rp);
                    }
                });
            });
        };
        searchBtn.setOnClickListener(v->doSearch.run());
        thumbBtn.setOnClickListener(v->{dlg.dismiss();applyThumbnailOnly(s,
            titleEt.getText().toString().trim(),artistEt.getText().toString().trim());});
        clearBtn.setOnClickListener(v->{
            dlg.dismiss();
            Metadata.Info empty=new Metadata.Info();empty.source="hapus";
            applyMetadataChoice(s,empty);});
        dlg.show();doSearch.run();
    }
    /** Cover = thumbnail YouTube hasil pencarian judul/artis, tanpa
        album/tahun/genre. Judul/artis memakai yang diketik user. */
    void applyThumbnailOnly(Song s,String title,String artist){
        ProgressDialog pd=new ProgressDialog(this);
        pd.setTitle("Thumbnail YouTube");pd.setMessage("Mencari thumbnail…");
        pd.setCancelable(false);pd.show();
        exec.execute(()->{
            Metadata.Info inf=new Metadata.Info();
            inf.title=title.isEmpty()?s.title:title;
            inf.artist=artist;inf.source="thumbnail YouTube";
            try{
                List<Online.Result> res=YtDlp.search(this,(artist+" "+inf.title).trim());
                Online.Result best=null;long bestDiff=Long.MAX_VALUE;
                for(Online.Result r:res){
                    long d=parseDuration(r.duration);
                    long diff=(s.duration>0&&d>0)?Math.abs(d-s.duration):0;
                    if(best==null||diff<bestDiff){best=r;bestDiff=diff;}
                }
                if(best!=null)inf.coverUrl=best.thumb;
            }catch(Exception ignored){}
            if(inf.coverUrl==null||inf.coverUrl.isEmpty()){
                // cadangan: cover tertanam yang sudah ada dipertahankan
                try{MediaMetadataRetriever mmr=new MediaMetadataRetriever();
                    mmr.setDataSource(this,Uri.parse(s.uri));
                    inf.coverJpeg=mmr.getEmbeddedPicture();mmr.release();
                }catch(Exception ignored){}
            }
            handler.post(()->{pd.dismiss();
                if(!inf.hasCover()&&(inf.coverUrl==null||inf.coverUrl.isEmpty()))
                    toast("Thumbnail YouTube tidak ditemukan");
                else applyMetadataChoice(s,inf);});
        });
    }
    long parseDuration(String d){
        if(d==null)return 0;
        try{String[] parts=d.trim().split(":");long sec=0;
            for(String part:parts)sec=sec*60+Long.parseLong(part.trim());
            return sec*1000;}catch(Exception e){return 0;}
    }
    /** Dialog kandidat lirik LRCLIB untuk lagu yang sedang diputar. */
    void showLyricsPicker(){
        Song s=current();if(s==null){toast("Putar lagu dulu");return;}
        String[] ca=Lyrics.cleanTitleArtist(s.title,s.artist);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18),dp(8),dp(18),dp(4));
        EditText titleEt=pickerField("Judul lagu",ca[0]);
        EditText artistEt=pickerField("Artis",ca[1]);
        root.addView(titleEt);LinearLayout.LayoutParams ap=lp(-1,-2);ap.topMargin=dp(8);
        root.addView(artistEt,ap);
        TextView searchBtn=pill("Cari lirik",accent,0xFFFFFFFF,true);
        LinearLayout.LayoutParams sp=lp(-1,-2);sp.topMargin=dp(10);
        root.addView(searchBtn,sp);
        TextView status=tv("Mencari kandidat lirik di LRCLIB…",13,sub,false);
        status.setPadding(dp(2),dp(10),dp(2),dp(6));root.addView(status);
        ScrollView scroll=new ScrollView(this);
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,lp(-1,dp(360)));
        AlertDialog dlg=new AlertDialog.Builder(this)
            .setTitle("Pilih lirik — "+s.title).setView(root)
            .setNegativeButton("Batal",null).create();
        Runnable doSearch=()->{
            String t=titleEt.getText().toString().trim();
            String a=artistEt.getText().toString().trim();
            status.setText("Mencari kandidat lirik di LRCLIB…");list.removeAllViews();
            exec.execute(()->{
                List<Lyrics.Candidate> cands=Lyrics.searchCandidates(t,a,s.duration);
                handler.post(()->{
                    if(!dlg.isShowing())return;
                    list.removeAllViews();
                    status.setText(cands.isEmpty()
                        ?"Tidak ada kandidat. Ubah judul/artis lalu cari lagi."
                        :cands.size()+" kandidat — ketuk yang benar untuk memakai:");
                    for(Lyrics.Candidate c:cands){
                        LinearLayout row=new LinearLayout(this);
                        row.setOrientation(LinearLayout.VERTICAL);
                        row.setPadding(dp(14),dp(10),dp(14),dp(10));
                        row.setBackground(rounded(card,14));
                        row.setClickable(true);
                        TextView t1=tv(c.trackName,15,text,true);
                        t1.setSingleLine(true);t1.setEllipsize(TextUtils.TruncateAt.END);
                        String meta=c.artistName
                            +(c.albumName.isEmpty()?"":" • "+c.albumName)
                            +(c.durationSec>0?" • "+fmt(c.durationSec*1000):"")
                            +" • "+(c.hasSynced()?"sinkron":"tidak sinkron")
                            +(c.isRomaji()?" • ROMAJI":"");
                        TextView t2=tv(meta,12,sub,false);
                        t2.setSingleLine(true);t2.setEllipsize(TextUtils.TruncateAt.END);
                        row.addView(t1);row.addView(t2);
                        row.setOnClickListener(v->{
                            dlg.dismiss();
                            Lyrics.Bundle b=Lyrics.bundleFromCandidate(c,cands);
                            // pilihan disimpan per lagu agar tidak kembali salah
                            LyricsCache.save(this,s.title,s.artist,s.duration,b);
                            if(current()!=null&&current().uri.equals(s.uri)){
                                lyricManualUntil=0;applyLyricBundle(b);
                                scrollLyricToActive(true);
                            }
                            toast("Lirik dipakai: "+c.artistName+" — "+c.trackName);
                        });
                        LinearLayout.LayoutParams rp=lp(-1,-2);rp.topMargin=dp(8);
                        list.addView(row,rp);
                    }
                });
            });
        };
        searchBtn.setOnClickListener(v->doSearch.run());
        dlg.show();doSearch.run();
    }

    // ---------- Mode tandai multi-lagu ----------
    void enterSelection(List<Song> scope,Song first,String context){
        selectionMode=true;selectionScope=new ArrayList<>(scope);
        selectionContext=context==null?"library":context;
        selectedUris.clear();if(first!=null)selectedUris.add(first.uri);
        refreshCurrentView();renderSelectionBar();
    }
    void clearSelection(){selectionMode=false;selectedUris.clear();}
    void exitSelection(){clearSelection();refreshCurrentView();renderSelectionBar();}
    void toggleSelected(Song s){
        if(selectedUris.contains(s.uri))selectedUris.remove(s.uri);
        else selectedUris.add(s.uri);
        renderSelectionBar();
    }
    void refreshCurrentView(){
        if(viewType.equals("collection")&&collectionName!=null){
            List<Song> songs=collectionIsPlaylist?playlistSongs(collectionName):favoriteSongs();
            openSongCollection(collectionName,songs,collectionIsPlaylist);
        }else showTab();
    }
    void renderSelectionBar(){
        if(selectionBar==null)return;
        selectionBar.removeAllViews();
        if(!selectionMode){selectionBar.setVisibility(View.GONE);return;}
        selectionBar.setVisibility(View.VISIBLE);
        LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(rounded(mix(card,accent,dark?0.18f:0.10f),18));
        bar.setElevation(dp(8));bar.setPadding(dp(16),dp(12),dp(12),dp(12));
        LinearLayout.LayoutParams bp=lp(-1,-2);bp.setMargins(dp(10),dp(4),dp(10),dp(6));
        bar.setLayoutParams(bp);
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        IconView close=icon("x",text,44);
        close.setOnClickListener(v->exitSelection());top.addView(close);
        TextView count=tv(selectedUris.size()+" lagu ditandai",16,text,true);
        count.setPadding(dp(8),0,0,0);top.addView(count,lpw(0,-2,1));
        TextView all=pill("Pilih semua",card,text,true);
        all.setOnClickListener(v->{
            for(Song s:selectionScope)selectedUris.add(s.uri);
            refreshCurrentView();renderSelectionBar();});
        top.addView(all);
        TextView cancel=pill("Batal",0x00000000,sub,true);
        cancel.setOnClickListener(v->exitSelection());top.addView(cancel);
        bar.addView(top);
        HorizontalScrollView hs=new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout actions=new LinearLayout(this);actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0,dp(10),0,0);
        boolean empty=selectedUris.isEmpty();
        TextView toPlaylist=pill("Tambah ke playlist",empty?card:accent,
            empty?sub:0xFFFFFFFF,true);
        toPlaylist.setOnClickListener(v->{if(!selectedUris.isEmpty())
            addSelectedToPlaylistDialog();});
        actions.addView(toPlaylist);
        TextView toFav=pill("Tambah ke Favorit",card,empty?sub:text,true);
        margins(toFav,10,0,0,0);
        toFav.setOnClickListener(v->{if(selectedUris.isEmpty())return;
            int n=0;for(String u:selectedUris)if(favorites.add(u))n++;
            savePrefs();toast(n+" lagu ditambahkan ke Favorit");exitSelection();});
        actions.addView(toFav);
        if(selectionContext.startsWith("playlist:")){
            String plName=selectionContext.substring(9);
            TextView remove=pill("Hapus dari playlist",card,empty?sub:0xFFF44336,true);
            margins(remove,10,0,0,0);
            remove.setOnClickListener(v->{if(!selectedUris.isEmpty())
                confirmRemoveFromPlaylist(plName,new ArrayList<>(selectedUris));});
            actions.addView(remove);
        }else if(selectionContext.equals("favorites")){
            TextView remove=pill("Hapus dari Favorit",card,empty?sub:0xFFF44336,true);
            margins(remove,10,0,0,0);
            remove.setOnClickListener(v->{if(selectedUris.isEmpty())return;
                new AlertDialog.Builder(this).setTitle("Hapus dari Favorit?")
                    .setMessage(selectedUris.size()+" lagu dihapus dari Favorit. "+
                        "File lagu tidak ikut terhapus.")
                    .setPositiveButton("Hapus",(d,w)->{
                        favorites.removeAll(selectedUris);savePrefs();
                        toast("Dihapus dari Favorit");exitSelection();updateNowUi();})
                    .setNegativeButton("Batal",null).show();});
            actions.addView(remove);
        }
        hs.addView(actions);bar.addView(hs);
        selectionBar.addView(bar);
    }
    List<String> orderedSelected(){
        List<String> out=new ArrayList<>();
        for(Song s:selectionScope)if(selectedUris.contains(s.uri)&&!out.contains(s.uri))out.add(s.uri);
        for(String u:selectedUris)if(!out.contains(u))out.add(u);
        return out;
    }
    void addSelectedToPlaylistDialog(){
        List<String> uris=orderedSelected();
        List<String> names=playlistNames();
        List<String> items=new ArrayList<>(names);items.add("+ Playlist baru\u2026");
        new AlertDialog.Builder(this)
            .setTitle(uris.size()+" lagu \u2192 tambah ke playlist")
            .setItems(items.toArray(new String[0]),(d,w)->{
                if(w<names.size())addUrisToPlaylist(names.get(w),uris);
                else{
                    EditText et=new EditText(this);et.setHint("Nama playlist");
                    new AlertDialog.Builder(this).setTitle("Playlist Baru").setView(et)
                        .setPositiveButton("Buat & Tambah",(d2,w2)->{
                            String n=et.getText().toString().trim();
                            if(n.isEmpty())return;
                            if(!playlists.has(n))
                                try{playlists.put(n,new JSONArray());}catch(Exception ignored){}
                            addUrisToPlaylist(n,uris);})
                        .setNegativeButton("Batal",null).show();
                }}).show();
    }
    void addUrisToPlaylist(String name,List<String> uris){
        int added=0;
        try{
            JSONArray a=playlists.optJSONArray(name);
            if(a==null)a=new JSONArray();
            Set<String> existing=new HashSet<>();
            for(int i=0;i<a.length();i++)existing.add(a.optString(i));
            for(String u:uris)if(existing.add(u)){a.put(u);added++;}
            playlists.put(name,a);
        }catch(Exception ignored){}
        savePrefs();
        int skipped=uris.size()-added;
        toast(added+" lagu ditambahkan ke "+name+
            (skipped>0?" ("+skipped+" sudah ada)":""));
        if(selectionMode)exitSelection();else refreshCurrentView();
    }
    void confirmRemoveFromPlaylist(String name,List<String> uris){
        new AlertDialog.Builder(this).setTitle("Hapus dari playlist?")
            .setMessage(uris.size()+" lagu dihapus dari playlist \""+name+"\".\n"+
                "File lagu tidak ikut terhapus.")
            .setPositiveButton("Hapus",(d,w)->{
                try{
                    JSONArray a=playlists.optJSONArray(name);
                    if(a!=null){
                        JSONArray kept=new JSONArray();
                        Set<String> remove=new HashSet<>(uris);
                        for(int i=0;i<a.length();i++){
                            String u=a.optString(i);
                            if(!remove.contains(u))kept.put(u);}
                        playlists.put(name,kept);}
                }catch(Exception ignored){}
                savePrefs();toast(uris.size()+" lagu dihapus dari "+name);
                if(selectionMode)exitSelection();else refreshCurrentView();})
            .setNegativeButton("Batal",null).show();
    }

    // ---------- Cari (yt-dlp) ----------
    void showSearch(){
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        TextView title=tv("Cari",26,text,true);
        title.setPadding(dp(20),dp(20),dp(20),dp(2));col.addView(title);
        TextView subT=tv("Search & download MP3 dengan yt-dlp asli di dalam aplikasi",13,sub,false);
        subT.setPadding(dp(20),0,dp(20),dp(14));col.addView(subT);
        LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);bar.setBackground(rounded(card,999));
        bar.setPadding(dp(16),dp(4),dp(6),dp(4));
        LinearLayout.LayoutParams bp=lp(-1,-2);bp.setMargins(dp(16),0,dp(16),dp(10));
        bar.setLayoutParams(bp);
        bar.addView(icon("search",sub,22));
        EditText et=new EditText(this);
        et.setHint("Lagu, artis, atau podcast…");et.setText(searchQuery);
        et.setTextColor(text);et.setHintTextColor(sub);et.setTextSize(16);
        et.setBackgroundColor(0x00000000);et.setSingleLine(true);
        et.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        et.setPadding(dp(10),dp(10),dp(6),dp(10));
        bar.addView(et,lpw(0,-2,1));
        TextView go=pill("Cari",accent,0xFFFFFFFF,true);bar.addView(go);
        col.addView(bar);
        TextView info=tv(searchInfo.isEmpty()?
            "Ketuk hasil untuk download MP3 ke Music/PureMusicPlayer lalu langsung diputar. "+
            "Tekan lama tombol Cari untuk update yt-dlp.":searchInfo,13,sub,false);
        info.setPadding(dp(20),0,dp(20),dp(8));col.addView(info);
        LinearLayout results=new LinearLayout(this);results.setOrientation(LinearLayout.VERTICAL);
        results.setPadding(0,0,0,dp(24));
        for(Online.Result r:onlineResults)results.addView(onlineRow(r));
        col.addView(results);
        Runnable doSearch=()->{
            String q=et.getText().toString().trim();if(q.isEmpty())return;
            searchQuery=q;
            info.setText("Mencari dengan yt-dlp… (pertama kali menyiapkan Python+yt-dlp, bisa agak lama)");
            exec.execute(()->{
                try{onlineResults=YtDlp.search(this,q);
                    searchInfo=onlineResults.size()+" hasil. Ketuk untuk download + putar.";
                    handler.post(()->{if(currentTab.equals("search"))showTab();});
                }catch(Exception e){searchInfo="Gagal mencari: "+e.getMessage();
                    handler.post(()->info.setText(searchInfo));}
            });};
        go.setOnClickListener(v->doSearch.run());
        et.setOnEditorActionListener((v,a,e)->{doSearch.run();return true;});
        go.setOnLongClickListener(v->{
            info.setText("Mengupdate yt-dlp…");
            exec.execute(()->{try{String st=YtDlp.update(this);
                searchInfo="Update yt-dlp: "+st+" • versi "+YtDlp.version(this);
                handler.post(()->info.setText(searchInfo));
            }catch(Exception e){handler.post(()->info.setText("Update gagal: "+e.getMessage()));}});
            return true;});
        content.addView(scroller(col,"tab:search"),lp(-1,-1));
    }
    View onlineRow(Online.Result r){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(16),dp(8),dp(14),dp(8));
        row.setClickable(true);
        ImageView iv=roundedImage(12);iv.setImageBitmap(placeholder(r.title));
        loadThumb(r.thumb,iv);row.addView(iv,lp(dp(84),dp(62)));
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14),0,dp(6),0);
        TextView t1=tv(r.title,15,text,true);t1.setMaxLines(2);
        t1.setEllipsize(TextUtils.TruncateAt.END);
        TextView t2=tv(r.artist+(r.duration!=null&&!r.duration.isEmpty()?"  •  "+r.duration:""),13,sub,false);
        t2.setSingleLine(true);t2.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t1);col.addView(t2);row.addView(col,lpw(0,-2,1));
        IconView dl=icon("download",accent,44);
        dl.setCircleBg(mix(card,accent,dark?0.18f:0.12f));row.addView(dl);
        row.setOnClickListener(v->download(r));return row;
    }
    void loadThumb(String url,ImageView iv){
        if(url==null)return;
        exec.execute(()->{try{Bitmap bm=BitmapFactory.decodeStream(new URL(url).openStream());
            if(bm!=null)handler.post(()->iv.setImageBitmap(bm));}catch(Exception ignored){}});
    }
    void download(Online.Result r){
        ProgressDialog pd=new ProgressDialog(this);
        pd.setTitle("yt-dlp mengunduh MP3");pd.setMessage(r.title);
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setMax(100);pd.setCancelable(false);pd.show();
        exec.execute(()->{
            try{
                Uri uri=YtDlp.downloadMp3(this,r,dlQuality,(percent,eta,line)->
                    handler.post(()->{
                        if(line!=null&&line.startsWith("STATUS:")){
                            pd.setProgress(0);pd.setMessage(r.title+"\n"+line.substring(7));}
                        else{pd.setProgress((int)percent);
                            pd.setMessage(r.title+"\n"+(int)percent+"%"+(eta>0?" • sisa ±"+eta+" dtk":""));}}));
                handler.post(()->{pd.dismiss();coverCache.clear();
                    toast("Terunduh ke Music/PureMusicPlayer + metadata & cover");scanLibrary();
                    handler.postDelayed(()->{for(int i=0;i<library.size();i++)
                        if(library.get(i).uri.equals(uri.toString())){
                            playQueue(new ArrayList<>(library),i);break;}},800);});
            }catch(Exception e){handler.post(()->{pd.dismiss();
                new AlertDialog.Builder(this).setTitle("Download yt-dlp gagal")
                    .setMessage(String.valueOf(e.getMessage()))
                    .setPositiveButton("OK",null).show();});}
        });
    }

    // ---------- Playlist ----------
    void showPlaylists(){
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0,0,0,dp(24));
        TextView title=tv("Playlist kamu",26,text,true);
        title.setPadding(dp(20),dp(20),dp(20),dp(14));col.addView(title);
        List<Song> favs=favoriteSongs();
        col.addView(bigListCard("heartFill","Lagu Favorit",favs.size()+" lagu",
            gradient(0xFF4A2BD8,0xFF9B7BFF,16),
            v->{if(favs.isEmpty())toast("Belum ada favorit");
                else openSongCollection("Lagu Favorit",favs,false);}));
        LinearLayout create=new LinearLayout(this);create.setOrientation(LinearLayout.HORIZONTAL);
        create.setGravity(Gravity.CENTER_VERTICAL);create.setPadding(dp(20),dp(14),dp(20),dp(14));
        create.setClickable(true);
        IconView plus=icon("plus",text,52);plus.setCircleBg(card);create.addView(plus);
        TextView ct=tv("Buat playlist baru",16,text,true);ct.setPadding(dp(16),0,0,0);
        create.addView(ct);
        create.setOnClickListener(v->{
            EditText et=new EditText(this);et.setHint("Nama playlist");
            new AlertDialog.Builder(this).setTitle("Playlist Baru").setView(et)
                .setPositiveButton("Buat",(d,w)->{String n=et.getText().toString().trim();
                    if(!n.isEmpty()){try{playlists.put(n,new JSONArray());}catch(Exception ignored){}
                        savePrefs();showTab();}})
                .setNegativeButton("Batal",null).show();});
        col.addView(create);
        List<String> names=playlistNames();
        if(names.isEmpty()){
            TextView e=tv("Belum ada playlist. Buat satu, atau tekan lama lagu di Beranda untuk menandai lalu tambah ke playlist.",14,sub,false);
            e.setPadding(dp(20),dp(8),dp(20),0);col.addView(e);}
        for(String name:names){
            List<Song> songs=playlistSongs(name);
            LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(16),dp(8),dp(16),dp(8));
            row.setClickable(true);
            ImageView iv=roundedImage(10);
            iv.setImageBitmap(songs.isEmpty()?placeholder(name):coverBitmap(songs.get(0),300));
            row.addView(iv,lp(dp(60),dp(60)));
            LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(dp(14),0,0,0);
            c.addView(tv(name,16,text,true));
            c.addView(tv("Playlist • "+songs.size()+" lagu",13,sub,false));
            row.addView(c,lpw(0,-2,1));
            row.setOnClickListener(v->openPlaylist(name));
            row.setOnLongClickListener(v->{
                new AlertDialog.Builder(this).setTitle(name)
                    .setItems(new String[]{"Hapus playlist"},(d,w)->{
                        playlists.remove(name);savePrefs();showTab();}).show();
                return true;});
            col.addView(row);
        }
        content.addView(scroller(col,"tab:playlists"),lp(-1,-1));
    }
    View bigListCard(String iconType,String title,String subtitle,
                     GradientDrawable bgd,View.OnClickListener click){
        LinearLayout cardL=new LinearLayout(this);cardL.setOrientation(LinearLayout.HORIZONTAL);
        cardL.setGravity(Gravity.CENTER_VERTICAL);cardL.setBackground(bgd);
        cardL.setPadding(dp(18),dp(16),dp(18),dp(16));
        LinearLayout.LayoutParams p=lp(-1,-2);p.setMargins(dp(16),0,dp(16),dp(6));
        cardL.setLayoutParams(p);cardL.setElevation(dp(3));cardL.setClickable(true);
        cardL.addView(icon(iconType,0xFFFFFFFF,34));
        LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14),0,0,0);
        c.addView(tv(title,17,0xFFFFFFFF,true));
        c.addView(tv(subtitle,13,0xFFE3DEFF,false));
        cardL.addView(c,lpw(0,-2,1));
        IconView play=icon("play",0xFF121218,46);play.setCircleBg(0xFFFFFFFF);
        cardL.addView(play);cardL.setOnClickListener(click);return cardL;
    }
    List<Song> playlistSongs(String name){
        List<Song> out=new ArrayList<>();JSONArray a=playlists.optJSONArray(name);
        if(a!=null)for(int i=0;i<a.length();i++){String u=a.optString(i);
            for(Song s:library)if(s.uri.equals(u))out.add(s);}
        return out;}
    void openPlaylist(String name){openSongCollection(name,playlistSongs(name),true);}
    /** Urutan tampilan koleksi; urutan tersimpan playlist tidak diubah. */
    List<Song> displaySongs(String name,boolean isPlaylist){
        List<Song> base=isPlaylist?playlistSongs(name):favoriteSongs();
        return LibrarySort.sorted(base,isPlaylist?playlistSortMode:sortMode,playCounts);
    }
    void openSongCollection(String name,List<Song> rawSongs,boolean isPlaylist){
        List<Song> songs=LibrarySort.sorted(rawSongs,
            isPlaylist?playlistSortMode:sortMode,playCounts);
        saveMainScroll();
        viewType="collection";collectionName=name;collectionIsPlaylist=isPlaylist;
        content.removeAllViews();
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0,0,0,dp(24));
        LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.VERTICAL);
        head.setBackground(gradient(mix(accent,0xFF000000,dark?0.55f:0.15f),bg,0));
        head.setPadding(dp(16),dp(14),dp(16),dp(18));
        IconView back=icon("chevronLeft",text,48);
        back.setOnClickListener(v->{clearSelection();renderSelectionBar();showTab();});
        head.addView(back);
        ImageView cover=roundedImage(16);
        cover.setImageBitmap(songs.isEmpty()?placeholder(name):coverBitmap(songs.get(0),600));
        LinearLayout.LayoutParams cp=lp(dp(180),dp(180));
        cp.gravity=Gravity.CENTER_HORIZONTAL;cp.setMargins(0,dp(8),0,dp(14));
        cover.setElevation(dp(8));head.addView(cover,cp);
        TextView t=tv(name,24,text,true);t.setGravity(Gravity.CENTER);head.addView(t);
        TextView st=tv(songs.size()+" lagu",13,sub,false);st.setGravity(Gravity.CENTER);head.addView(st);
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER);
        actions.setPadding(0,dp(14),0,0);
        IconView sh=icon("shuffle",shuffle?accent:sub,44);
        sh.setOnClickListener(v->{shuffle=!shuffle;savePrefs();sh.setIconColor(shuffle?accent:sub);prepareNext();});
        actions.addView(sh);
        IconView play=icon("play",0xFFFFFFFF,60);play.setCircleBg(accent);
        margins(play,18,0,18,0);
        play.setOnClickListener(v->{if(!songs.isEmpty())
            playQueue(new ArrayList<>(songs),shuffle?new Random().nextInt(songs.size()):0);});
        actions.addView(play);
        actions.addView(icon("download",sub,44));
        head.addView(actions);col.addView(head);
        if(songs.isEmpty()){
            TextView e=tv(isPlaylist?
                "Kosong. Di Beranda, tekan lama lagu untuk menandai, lalu Tambah ke playlist."
                :"Belum ada lagu favorit.",14,sub,false);
            e.setPadding(dp(20),dp(16),dp(20),0);col.addView(e);
        }else{
            TextView hint=tv(isPlaylist?
                "Tekan lama untuk menandai \u2022 tombol \u22ee untuk hapus dari playlist"
                :"Tekan lama untuk menandai beberapa lagu",12,sub,false);
            hint.setPadding(dp(20),dp(12),dp(20),dp(4));col.addView(hint);
            LinearLayout sortRow=new LinearLayout(this);
            sortRow.setGravity(Gravity.CENTER_VERTICAL);
            sortRow.setPadding(dp(20),dp(4),dp(16),dp(6));
            sortRow.addView(tv("Urutkan",14,sub,true),lpw(0,-2,1));
            sortRow.addView(sortButton(isPlaylist));
            col.addView(sortRow);
            String ctx=isPlaylist?"playlist:"+name:"favorites";
            for(int i=0;i<songs.size();i++)col.addView(songRow(songs,i,ctx));}
        content.addView(scroller(col,"collection:"+(isPlaylist?"playlist:":"favorites:")+name),lp(-1,-1));
    }
    void addToPlaylistDialog(Song s){
        // pakai jalur yang sama dengan mode tandai: tanpa duplikat, bisa playlist baru
        boolean wasSelection=selectionMode;
        List<Song> oldScope=selectionScope;Set<String> oldSel=new LinkedHashSet<>(selectedUris);
        selectionScope=Collections.singletonList(s);
        selectedUris=new LinkedHashSet<>(Collections.singletonList(s.uri));
        List<String> names=playlistNames();
        List<String> items=new ArrayList<>(names);items.add("+ Playlist baru\u2026");
        new AlertDialog.Builder(this).setTitle("Tambah ke playlist")
            .setItems(items.toArray(new String[0]),(d,w)->{
                Runnable restore=()->{selectionScope=oldScope;selectedUris=oldSel;};
                if(w<names.size()){addUrisToPlaylist(names.get(w),
                    Collections.singletonList(s.uri));restore.run();}
                else{
                    EditText et=new EditText(this);et.setHint("Nama playlist");
                    new AlertDialog.Builder(this).setTitle("Playlist Baru").setView(et)
                        .setPositiveButton("Buat & Tambah",(d2,w2)->{
                            String n=et.getText().toString().trim();
                            if(!n.isEmpty()){
                                if(!playlists.has(n))
                                    try{playlists.put(n,new JSONArray());}catch(Exception ignored){}
                                addUrisToPlaylist(n,Collections.singletonList(s.uri));}
                            restore.run();})
                        .setNegativeButton("Batal",(d2,w2)->restore.run()).show();
                }}).show();
    }

    // ---------- Pengaturan / tema / EQ ----------
    void showSettings(){
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0,0,0,dp(24));
        TextView title=tv("Pengaturan",26,text,true);
        title.setPadding(dp(20),dp(20),dp(20),dp(14));col.addView(title);
        LinearLayout themeCard=settingsCard("Tema");
        LinearLayout seg=new LinearLayout(this);seg.setBackground(rounded(bg,999));
        seg.setPadding(dp(4),dp(4),dp(4),dp(4));
        TextView darkB=pill("Gelap",dark?accent:0x00000000,dark?0xFFFFFFFF:sub,true);
        TextView lightB=pill("Terang",!dark?accent:0x00000000,!dark?0xFFFFFFFF:sub,true);
        darkB.setOnClickListener(v->{prefs.edit().putBoolean("dark",true).apply();
            applyThemeColors();buildUi();});
        lightB.setOnClickListener(v->{prefs.edit().putBoolean("dark",false).apply();
            applyThemeColors();buildUi();});
        seg.addView(darkB,lpw(0,-2,1));seg.addView(lightB,lpw(0,-2,1));
        themeCard.addView(seg);
        TextView ac=tv("Warna aksen",14,text,true);margins(ac,0,16,0,10);themeCard.addView(ac);
        LinearLayout colors=new LinearLayout(this);
        int[] palette={0xFF1DB954,0xFF2196F3,0xFFE91E63,0xFFFF9800,0xFF9C27B0,0xFFF44336,0xFF00BCD4};
        for(int c:palette){
            FrameLayout dot=new FrameLayout(this);
            View circle=new View(this);circle.setBackground(rounded(c,999));
            dot.addView(circle,new FrameLayout.LayoutParams(dp(40),dp(40)));
            if(c==accent){
                IconView chk=icon("check",0xFFFFFFFF,22);
                FrameLayout.LayoutParams kp=new FrameLayout.LayoutParams(dp(22),dp(22));
                kp.gravity=Gravity.CENTER;dot.addView(chk,kp);}
            LinearLayout.LayoutParams dpLp=lp(dp(48),dp(48));dpLp.setMargins(0,0,dp(10),0);
            dot.setLayoutParams(dpLp);dot.setClickable(true);
            dot.setOnClickListener(v->{prefs.edit().putInt("accent",c).apply();
                applyThemeColors();buildUi();});
            colors.addView(dot);
        }
        themeCard.addView(colors);col.addView(themeCard);
        LinearLayout audioCard=settingsCard("Audio");
        audioCard.addView(settingsRow("sliders","Equalizer",
            "Band, preset, bass boost, virtualizer",v->showEq()));
        col.addView(audioCard);
        LinearLayout ytCard=settingsCard("yt-dlp");
        ytCard.addView(settingsRow("download","Update yt-dlp",
            "Perbarui mesin download ke versi terbaru",v->{
                toast("Mengupdate yt-dlp…");
                exec.execute(()->{try{String st=YtDlp.update(this);
                    handler.post(()->toast("yt-dlp: "+st+" • "+YtDlp.version(this)));
                }catch(Exception e){handler.post(()->toast("Update gagal: "+e.getMessage()));}});}));
        col.addView(ytCard);
        LinearLayout lyrCard=settingsCard("Lirik");
        boolean romajiPref=prefs.getBoolean("lyricRomaji",false);
        LinearLayout lyrSeg=new LinearLayout(this);lyrSeg.setBackground(rounded(bg,999));
        lyrSeg.setPadding(dp(4),dp(4),dp(4),dp(4));
        TextView asliB=pill("Asli",!romajiPref?accent:0x00000000,!romajiPref?0xFFFFFFFF:sub,true);
        TextView romB=pill("Romaji",romajiPref?accent:0x00000000,romajiPref?0xFFFFFFFF:sub,true);
        asliB.setOnClickListener(v->{setLyricRomaji(false);showTab();});
        romB.setOnClickListener(v->{setLyricRomaji(true);showTab();});
        lyrSeg.addView(asliB,lpw(0,-2,1));lyrSeg.addView(romB,lpw(0,-2,1));
        lyrCard.addView(lyrSeg);
        TextView lyrNote=tv("Untuk lagu Jepang: tampilkan lirik asli atau romaji. "
            +"Romaji dicari dari LRCLIB, kalau tidak ada kana + kanji umum "
            +"dikonversi otomatis dengan kamus bacaan di aplikasi (kanji langka "
            +"tetap asli). Pilihan juga bisa diganti di layar lirik.",
            13,sub,false);
        margins(lyrNote,0,12,0,0);lyrCard.addView(lyrNote);
        lyrCard.addView(settingsRow("note","Cache lirik offline",
            LyricsCache.count(this)+" lagu tersimpan — tampil tanpa internet. Ketuk untuk menghapus cache",
            v->new AlertDialog.Builder(this).setTitle("Hapus cache lirik?")
                .setMessage("Lirik akan diambil lagi dari internet saat lagu diputar.")
                .setPositiveButton("Hapus",(d,w)->{LyricsCache.clear(this);
                    toast("Cache lirik dihapus");showTab();})
                .setNegativeButton("Batal",null).show()));
        col.addView(lyrCard);
        LinearLayout metaCard=settingsCard("Metadata & cover");
        metaCard.addView(settingsRow("note","Lengkapi semua metadata",
            "Cover, album, tahun, genre otomatis dari iTunes/Deezer untuk lagu yang belum lengkap",
            v->completeAllMetadata()));
        col.addView(metaCard);
        LinearLayout playCard=settingsCard("Pemutaran");
        playCard.addView(settingsRow("clock","Sleep timer",
            sleepStatusText()+" — 15/30/60 menit atau akhir lagu",
            v->showSleepTimerDialog()));
        playCard.addView(settingsRow("shuffle","Crossfade",
            crossfadeSec==0?"Mati (gapless)":"Aktif "+crossfadeSec+" detik antar lagu",
            v->showCrossfadeDialog()));
        playCard.addView(settingsRow("sliders","Normalisasi volume",
            normalizeOn?"Aktif — volume antar lagu diratakan (analisis RMS)"
                :"Mati — ketuk untuk meratakan volume antar lagu",
            v->{normalizeOn=!normalizeOn;savePrefs();
                currentGain=gainOf(current());applyVolume();prepareNext();
                if(normalizeOn)analyzeGainAsync(current());
                toast("Normalisasi volume "+(normalizeOn?"aktif":"mati"));
                showTab();}));
        playCard.addView(settingsRow("library","Antrian lagu",
            upNext.size()+" lagu di antrian — urut ulang / hapus",
            v->showQueue()));
        col.addView(playCard);
        LinearLayout dlCard=settingsCard("Download");
        dlCard.addView(settingsRow("download","Kualitas download",
            dlQualityName()+" — dipakai yt-dlp saat mengunduh",
            v->showDlQualityDialog()));
        col.addView(dlCard);
        LinearLayout backupCard=settingsCard("Cadangan");
        backupCard.addView(settingsRow("download","Ekspor playlist & favorit",
            "Simpan ke file JSON lewat pemilih file",v->exportBackup()));
        backupCard.addView(settingsRow("plus","Impor playlist & favorit",
            "Baca file JSON cadangan (gabung atau ganti semua)",v->importBackup()));
        col.addView(backupCard);
        TextView about=tv("Pure Music Player 13.0\nPlayer MP3 lokal, pencarian lagu lokal & sortir • search & download MP3 "+
            "dengan yt-dlp asli • metadata & cover otomatis iTunes/Deezer • notifikasi media & widget • "+
            "swipe ganti lagu • antrian • sleep timer • crossfade/gapless • normalisasi volume • "+
            "lirik sinkron LRCLIB offline (asli/romaji untuk lagu Jepang) • playlist, favorit, tema, equalizer.",13,sub,false);
        about.setPadding(dp(20),dp(18),dp(20),0);col.addView(about);
        content.addView(scroller(col,"tab:settings"),lp(-1,-1));
    }
    void showCrossfadeDialog(){
        String[] opts={"Mati (gapless)","3 detik","6 detik","10 detik"};
        int[] vals={0,3,6,10};
        new AlertDialog.Builder(this).setTitle("Crossfade antar lagu")
            .setItems(opts,(d,w)->{crossfadeSec=vals[w];savePrefs();
                cancelCrossfade();prepareNext();
                toast(crossfadeSec==0?"Crossfade mati, gapless aktif"
                    :"Crossfade "+crossfadeSec+" detik");
                showTab();}).show();
    }
    String dlQualityName(){
        return dlQuality==0?"Hemat (±96 kbps)"
            :dlQuality==1?"Standar (±192 kbps)":"Tertinggi (terbaik)";}
    void showDlQualityDialog(){
        String[] opts={"Hemat (±96 kbps, file kecil)",
            "Standar (±192 kbps)","Tertinggi (kualitas terbaik)"};
        new AlertDialog.Builder(this).setTitle("Kualitas download yt-dlp")
            .setItems(opts,(d,w)->{dlQuality=w;savePrefs();
                toast("Kualitas download: "+dlQualityName());showTab();}).show();
    }
    // ---------- Cadangan playlist & favorit (JSON) ----------
    JSONObject pendingImport=null;
    void exportBackup(){
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE,"pure-music-backup.json");
        try{startActivityForResult(i,4);}
        catch(Exception e){toast("Pemilih file tidak tersedia");}
    }
    void importBackup(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");
        try{startActivityForResult(i,5);}
        catch(Exception e){toast("Pemilih file tidak tersedia");}
    }
    String backupJson()throws Exception{
        JSONObject o=new JSONObject();
        o.put("app","PureMusicPlayer");o.put("version",12);
        o.put("exportedAt",System.currentTimeMillis());
        o.put("favorites",new JSONArray(favorites));
        o.put("playlists",playlists);
        JSONObject st=new JSONObject();
        st.put("dark",dark);st.put("accent",accent);
        st.put("shuffle",shuffle);st.put("repeat",repeatMode);
        st.put("sortMode",sortMode);st.put("playlistSortMode",playlistSortMode);
        st.put("crossfadeSec",crossfadeSec);st.put("normalizeOn",normalizeOn);
        st.put("dlQuality",dlQuality);
        st.put("lyricRomaji",prefs.getBoolean("lyricRomaji",false));
        o.put("settings",st);
        return o.toString(2);
    }
    void writeBackup(Uri u){
        exec.execute(()->{
            try(OutputStream out=getContentResolver().openOutputStream(u)){
                out.write(backupJson().getBytes("UTF-8"));
                handler.post(()->toast("Cadangan tersimpan: "
                    +favorites.size()+" favorit, "+playlistNames().size()+" playlist"));
            }catch(Exception e){
                handler.post(()->toast("Ekspor gagal: "+e.getMessage()));}
        });
    }
    void readBackup(Uri u){
        exec.execute(()->{
            try(InputStream in=getContentResolver().openInputStream(u)){
                ByteArrayOutputStream bos=new ByteArrayOutputStream();
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))>0)bos.write(buf,0,n);
                JSONObject o=new JSONObject(bos.toString("UTF-8"));
                if(!o.has("favorites")&&!o.has("playlists"))
                    throw new Exception("bukan file cadangan Pure Music Player");
                handler.post(()->{pendingImport=o;
                    new AlertDialog.Builder(this).setTitle("Impor cadangan")
                        .setMessage("Gabung dengan yang ada, atau ganti semua "
                            +"playlist & favorit dengan isi file?")
                        .setPositiveButton("Gabung",(d,w)->applyImport(false))
                        .setNegativeButton("Ganti semua",(d,w)->applyImport(true))
                        .setNeutralButton("Batal",null).show();});
            }catch(Exception e){
                handler.post(()->toast("Impor gagal: "+e.getMessage()));}
        });
    }
    void applyImport(boolean replace){
        JSONObject o=pendingImport;pendingImport=null;
        if(o==null)return;
        try{
            JSONArray fav=o.optJSONArray("favorites");
            if(replace)favorites=new HashSet<>();
            int favAdded=0;
            if(fav!=null)for(int i=0;i<fav.length();i++){
                String u=fav.optString(i);
                if(!u.isEmpty()&&favorites.add(u))favAdded++;}
            JSONObject pl=o.optJSONObject("playlists");
            if(replace)playlists=new JSONObject();
            int plCount=0;
            if(pl!=null){
                Iterator<String> it=pl.keys();
                while(it.hasNext()){
                    String name=it.next();plCount++;
                    JSONArray incoming=pl.optJSONArray(name);
                    if(incoming==null)continue;
                    JSONArray cur=playlists.optJSONArray(name);
                    if(cur==null){playlists.put(name,incoming);continue;}
                    Set<String> have=new HashSet<>();
                    for(int i=0;i<cur.length();i++)have.add(cur.optString(i));
                    for(int i=0;i<incoming.length();i++){
                        String u=incoming.optString(i);
                        if(!u.isEmpty()&&have.add(u))cur.put(u);}
                    playlists.put(name,cur);
                }
            }
            JSONObject st=o.optJSONObject("settings");
            if(st!=null){
                shuffle=st.optBoolean("shuffle",shuffle);
                repeatMode=st.optInt("repeat",repeatMode);
                sortMode=st.optString("sortMode",sortMode);
                playlistSortMode=st.optString("playlistSortMode",playlistSortMode);
                crossfadeSec=st.optInt("crossfadeSec",crossfadeSec);
                normalizeOn=st.optBoolean("normalizeOn",normalizeOn);
                dlQuality=st.optInt("dlQuality",dlQuality);
                prefs.edit().putBoolean("dark",st.optBoolean("dark",dark))
                    .putInt("accent",st.optInt("accent",accent))
                    .putBoolean("lyricRomaji",st.optBoolean("lyricRomaji",false))
                    .apply();
            }
            savePrefs();applyThemeColors();buildUi();
            toast("Impor selesai: "+favAdded+" favorit baru, "
                +plCount+" playlist dari file");
        }catch(Exception e){toast("Impor gagal: "+e.getMessage());}
    }
    LinearLayout settingsCard(String title){
        LinearLayout cardL=new LinearLayout(this);cardL.setOrientation(LinearLayout.VERTICAL);
        cardL.setBackground(rounded(card,18));cardL.setPadding(dp(18),dp(16),dp(18),dp(16));
        LinearLayout.LayoutParams p=lp(-1,-2);p.setMargins(dp(16),0,dp(16),dp(14));
        cardL.setLayoutParams(p);
        TextView t=tv(title,16,text,true);margins(t,0,0,0,12);cardL.addView(t);
        return cardL;
    }
    View settingsRow(String iconType,String title,String subtitle,View.OnClickListener click){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);row.setClickable(true);
        IconView iv=icon(iconType,accent,44);
        iv.setCircleBg(mix(card,accent,dark?0.18f:0.12f));row.addView(iv);
        LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14),0,0,0);
        c.addView(tv(title,16,text,true));c.addView(tv(subtitle,13,sub,false));
        row.addView(c,lpw(0,-2,1));row.setOnClickListener(click);return row;
    }
    /** SeekBar dengan area sentuh besar dan thumb besar mudah dipegang.
        Track digambar tipis (4dp now playing / 3dp mini) di tengah area
        sentuh, jadi tampilannya tetap ramping tapi jarinya tidak meleset. */
    SeekBar makeSeek(boolean mini){
        SeekBar sb=new SeekBar(this);
        int trackH=dp(mini?3:5), thumbD=dp(mini?14:24);
        GradientDrawable bgTrack=rounded(line,99);bgTrack.setSize(0,trackH);
        GradientDrawable fgTrack=rounded(accent,99);fgTrack.setSize(0,trackH);
        ClipDrawable clip=new ClipDrawable(fgTrack,Gravity.LEFT,ClipDrawable.HORIZONTAL);
        LayerDrawable layers=new LayerDrawable(new Drawable[]{bgTrack,clip});
        layers.setId(0,android.R.id.background);
        layers.setId(1,android.R.id.progress);
        sb.setProgressDrawable(layers);
        GradientDrawable thumb=new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);thumb.setColor(accent);
        thumb.setStroke(dp(2),0xFFFFFFFF);thumb.setSize(thumbD,thumbD);
        sb.setThumb(thumb);sb.setSplitTrack(false);
        sb.setMinHeight(dp(mini?36:48));
        sb.setPadding(dp(14),0,dp(14),0);
        sb.setClickable(true);sb.setFocusable(true);
        return sb;}
    /** Ketuk di titik mana pun pada track langsung memindah thumb ke titik
        itu (lalu bisa lanjut digeser), dan melepas jari melakukan seek ke
        titik tersebut. Ditangani sendiri karena tidak semua HP memulai
        tracking bila yang disentuh track-nya, bukan thumb-nya. */
    void tapToSeek(final SeekBar sb,final boolean mini){
        sb.setOnTouchListener((v,ev)->{
            int act=ev.getActionMasked();
            if(act==MotionEvent.ACTION_DOWN||act==MotionEvent.ACTION_MOVE
               ||act==MotionEvent.ACTION_UP){
                int w=v.getWidth()-v.getPaddingLeft()-v.getPaddingRight();
                if(w>0){float f=(ev.getX()-v.getPaddingLeft())/w;
                    f=Math.max(0f,Math.min(1f,f));
                    sb.setProgress(Math.round(f*sb.getMax()));}
                if(v.getParent()!=null)
                    v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            if(act==MotionEvent.ACTION_DOWN){
                if(mini)miniDragging=true;else seekDragging=true;
                previewSeek(sb,mini);
            }else if(act==MotionEvent.ACTION_MOVE){
                previewSeek(sb,mini);
            }else if(act==MotionEvent.ACTION_UP){
                if(mini)miniDragging=false;else seekDragging=false;
                try{int dur=player.getDuration();
                    if(dur>0)doSeek(mini?(int)((long)sb.getProgress()*dur/1000)
                                         :sb.getProgress());
                }catch(Exception ignored){}
            }else if(act==MotionEvent.ACTION_CANCEL){
                if(mini)miniDragging=false;else seekDragging=false;
                if(timeCur!=null)timeCur.setTextColor(sub);
            }
            return false;});}
    void previewSeek(SeekBar sb,boolean mini){
        if(timeCur==null)return;
        try{int dur=player.getDuration();if(dur<=0)return;
            int ms=mini?(int)((long)sb.getProgress()*dur/1000):sb.getProgress();
            timeCur.setText(fmt(ms));timeCur.setTextColor(accent);
        }catch(Exception ignored){}}
    /** Seek sungguhan, dipanggil sekali saat jari dilepas (bukan tiap
        gerakan drag): posisi, lirik sinkron, dan notifikasi ikut pindah. */
    void doSeek(int ms){
        boolean wasFading=crossfading;
        if(wasFading){ // seek membatalkan crossfade, siapkan ulang
            cancelCrossfade();releasePrepared();}
        try{int dur=player.getDuration();if(dur<=0)return;
            ms=Math.max(0,Math.min(ms,Math.max(0,dur-300)));
            player.seekTo(ms);
            if(seek!=null){seek.setMax(dur);seek.setProgress(ms);}
            if(miniSeek!=null)miniSeek.setProgress((int)(1000L*ms/dur));
            if(timeCur!=null){timeCur.setText(fmt(ms));timeCur.setTextColor(sub);}
            lyricManualUntil=0;
            if(lyricBackBtn!=null)lyricBackBtn.setVisibility(View.GONE);
            updateLyricHighlight(ms);
            scrollLyricToActive(true);
            updatePlaybackNotification();
            if(wasFading)prepareNext();
        }catch(Exception ignored){}}
    SeekBar tintedSeek(){
        SeekBar sb=new SeekBar(this);
        sb.setProgressTintList(ColorStateList.valueOf(accent));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(line));
        sb.setThumbTintList(ColorStateList.valueOf(accent));return sb;}
    void showEq(){
        if(eq==null){toast("Equalizer tidak tersedia di perangkat ini");return;}
        if(eqScreen!=null)frame.removeView(eqScreen);
        LinearLayout scr=new LinearLayout(this);scr.setOrientation(LinearLayout.VERTICAL);
        scr.setBackground(gradient(bg2,bg,0));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(12),dp(14),dp(20),dp(6));
        IconView close=icon("chevronDown",text,44);
        close.setOnClickListener(v->{frame.removeView(scr);eqScreen=null;});
        top.addView(close);top.addView(tv("Equalizer",20,text,true));scr.addView(top);
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(22),dp(8),dp(22),dp(28));
        LinearLayout onRow=new LinearLayout(this);onRow.setGravity(Gravity.CENTER_VERTICAL);
        onRow.addView(tv("Aktifkan Equalizer",16,text,true),lpw(0,-2,1));
        Switch sw=new Switch(this);sw.setChecked(eq.getEnabled());
        sw.setOnCheckedChangeListener((v,c)->{eq.setEnabled(c);
            prefs.edit().putBoolean("eqOn",c).apply();});
        onRow.addView(sw);col.addView(onRow);
        LinearLayout presets=new LinearLayout(this);presets.setPadding(0,dp(16),0,dp(8));
        for(String name:new String[]{"Flat","Bass","Treble","Vocal"}){
            TextView chip=pill(name,card,text,true);margins(chip,0,0,10,0);
            chip.setOnClickListener(v->{applyPreset(name);showEq();});
            presets.addView(chip);}
        col.addView(presets);
        short[] range=eq.getBandLevelRange();
        for(short i=0;i<eq.getNumberOfBands();i++){
            final short band=i;int hz=eq.getCenterFreq(i)/1000;
            LinearLayout labelRow=new LinearLayout(this);
            labelRow.addView(tv(hz>=1000?(hz/1000)+" kHz":hz+" Hz",14,text,false),lpw(0,-2,1));
            TextView val=tv(String.format("%+.1f dB",eq.getBandLevel(i)/100f),13,sub,false);
            labelRow.addView(val);margins(labelRow,0,12,0,2);col.addView(labelRow);
            SeekBar sb=tintedSeek();sb.setMax(range[1]-range[0]);
            sb.setProgress(eq.getBandLevel(i)-range[0]);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar s,int pr,boolean u){
                    if(u){short lvl=(short)(pr+range[0]);eq.setBandLevel(band,lvl);
                        prefs.edit().putInt("eq"+band,lvl).apply();
                        val.setText(String.format("%+.1f dB",lvl/100f));}}
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}});
            col.addView(sb);
        }
        if(bass!=null){
            TextView t=tv("Bass Boost",15,text,true);margins(t,0,20,0,4);col.addView(t);
            SeekBar sb=tintedSeek();sb.setMax(1000);sb.setProgress(bass.getRoundedStrength());
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar s,int p,boolean u){
                    if(u){bass.setEnabled(p>0);bass.setStrength((short)p);
                        prefs.edit().putInt("bass",p).putBoolean("bassOn",p>0).apply();}}
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}});
            col.addView(sb);}
        if(virt!=null){
            TextView t=tv("Virtualizer (suara ruang)",15,text,true);margins(t,0,16,0,4);col.addView(t);
            SeekBar sb=tintedSeek();sb.setMax(1000);sb.setProgress(virt.getRoundedStrength());
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar s,int p,boolean u){
                    if(u){virt.setEnabled(p>0);virt.setStrength((short)p);
                        prefs.edit().putInt("virt",p).putBoolean("virtOn",p>0).apply();}}
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}});
            col.addView(sb);}
        scr.addView(scroller(col),lpw(-1,0,1));
        eqScreen=scr;frame.addView(scr,new FrameLayout.LayoutParams(-1,-1));
    }
    void applyPreset(String name){
        if(eq==null)return;
        short n=eq.getNumberOfBands();short[] range=eq.getBandLevelRange();
        for(short i=0;i<n;i++){
            double f=n<=1?0.5:(double)i/(n-1);short lvl=0;
            switch(name){
                case "Bass":lvl=(short)(range[1]*(1-f)*0.8);break;
                case "Treble":lvl=(short)(range[1]*f*0.8);break;
                case "Vocal":lvl=(short)(range[1]*Math.sin(f*Math.PI)*0.7);break;}
            eq.setBandLevel(i,lvl);prefs.edit().putInt("eq"+i,lvl).apply();}
        eq.setEnabled(true);prefs.edit().putBoolean("eqOn",true).apply();toast("Preset "+name);
    }

    // ---------- Library ----------
    void scanLibrary(){
        exec.execute(()->{
            List<Song> out=new ArrayList<>();
            try{
                Uri uri=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                String[] proj={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.ALBUM_ID,MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.DATE_ADDED};
                Cursor c=getContentResolver().query(uri,proj,
                    MediaStore.Audio.Media.IS_MUSIC+"!=0",null,MediaStore.Audio.Media.TITLE+" ASC");
                if(c!=null){while(c.moveToNext()){
                    long id=c.getLong(0);
                    out.add(new Song(c.getString(1),c.getString(2)==null?"Unknown":c.getString(2),
                        ContentUris.withAppendedId(uri,id).toString(),c.getLong(3),c.getLong(4),
                        c.getString(5),c.getLong(6)));
                }c.close();}
            }catch(Exception ignored){}
            handler.post(()->{library=out;
                if(viewType.equals("tab")&&!selectionMode&&
                    (currentTab.equals("home")||currentTab.equals("playlists")))showTab();});
        });
    }
    void pickFiles(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("audio/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i,2);
    }
    @Override protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data);
        if(req==4){ // ekspor cadangan JSON
            if(res==RESULT_OK&&data!=null&&data.getData()!=null)
                writeBackup(data.getData());
            return;}
        if(req==5){ // impor cadangan JSON
            if(res==RESULT_OK&&data!=null&&data.getData()!=null)
                readBackup(data.getData());
            return;}
        if(req==3){ // izin tulis metadata disetujui user -> ulangi
            Song s=pendingMetadataSong;Metadata.Info inf=pendingMetadataInfo;
            boolean auto=pendingMetadataAuto;
            pendingMetadataSong=null;pendingMetadataInfo=null;pendingMetadataAuto=false;
            if(res==RESULT_OK&&s!=null){
                if(auto||inf==null)completeMetadata(s);
                else applyMetadataChoice(s,inf);}

            else if(s!=null)toast("Izin tulis ditolak, metadata tidak diubah");
            return;}
        if(req!=2||res!=RESULT_OK||data==null)return;
        List<Uri> uris=new ArrayList<>();
        if(data.getClipData()!=null)
            for(int i=0;i<data.getClipData().getItemCount();i++)uris.add(data.getClipData().getItemAt(i).getUri());
        else if(data.getData()!=null)uris.add(data.getData());
        List<Song> songs=new ArrayList<>();
        for(Uri u:uris){
            try{getContentResolver().takePersistableUriPermission(u,
                Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            String name=u.getLastPathSegment();
            if(name!=null&&name.contains("/"))name=name.substring(name.lastIndexOf('/')+1);
            songs.add(new Song(name==null?"Audio":name,"File pilihan",u.toString(),0,-1));}
        if(!songs.isEmpty())playQueue(songs,0);
    }

    // ---------- Playback ----------
    void playQueue(List<Song> songs,int index){queue=songs;qIndex=index;playCurrent();}
    Song current(){return qIndex>=0&&qIndex<queue.size()?queue.get(qIndex):null;}
    void playCurrent(){
        Song s=current();if(s==null)return;
        cancelCrossfade();releasePrepared();
        try{player.reset();player.setDataSource(this,Uri.parse(s.uri));
            player.prepare();requestAudioFocus();
            currentGain=gainOf(s);fadeMul=1f;applyVolume();
            player.start();playbackStopped=false;
            afterSongStarted(s);
        }catch(Exception e){toast("Tidak bisa memutar: "+e.getMessage());}
    }
    /** Urusan bersama tiap lagu mulai bunyi (manual, gapless, crossfade). */
    void afterSongStarted(Song s){
        updateNowUi();fetchLyrics(s);
        playCounts.put(s.uri,playCounts.getOrDefault(s.uri,0)+1);savePrefs();
        // JANGAN showTab()/bangun ulang daftar di sini: itu yang membuat
        // halaman kembali ke atas tiap lagu diklik/berganti. Cukup
        // perbarui highlight baris aktif di tempat.
        updateActiveRows();
        analyzeGainAsync(s);
        prepareNext();
    }
    // ---------- Normalisasi volume (ReplayGain sederhana) ----------
    float gainOf(Song s){
        if(!normalizeOn||s==null)return 1f;
        float g=Loudness.cachedGain(this,s);
        return g>0?g:1f;
    }
    void applyVolume(){
        try{player.setVolume(currentGain*fadeMul,currentGain*fadeMul);}
        catch(Exception ignored){}
    }
    /** Analisis RMS di background bila belum ada di cache, lalu terapkan
        bila lagu itu masih yang diputar/disiapkan. */
    void analyzeGainAsync(final Song s){
        if(!normalizeOn||s==null)return;
        if(Loudness.cachedGain(this,s)>0)return;
        exec.execute(()->{
            float g=Loudness.analyze(this,s);
            if(g<=0)return;
            handler.post(()->{
                if(current()==s){currentGain=g;if(!crossfading)applyVolume();}
                if(preparedSong==s){preparedGain=g;
                    if(nextPlayer!=null&&!crossfading)try{
                        nextPlayer.setVolume(g,g);}catch(Exception ignored){}}
            });});
    }
    // ---------- Antrian + player berikutnya (gapless/crossfade) ----------
    void playNextInQueue(Song s,boolean atHead){
        if(current()==null){playQueue(new ArrayList<>(Collections.singletonList(s)),0);
            toast("Memutar: "+s.title);return;}
        if(atHead)upNext.add(0,s);else upNext.add(s);
        toast(atHead?"Diputar berikutnya: "+s.title
            :"Ditambah ke antrian ("+upNext.size()+"): "+s.title);
        prepareNext(); // kepala antrian mungkin berubah
    }
    /** Lagu yang akan bunyi setelah ini, atau null di ujung antrean.
        Menghormati antrian eksplisit, shuffle, dan repeat-all. */
    Song peekNextSong(){
        if(!upNext.isEmpty())return upNext.get(0);
        if(queue.size()<=1)return repeatMode==1&&queue.size()==1?queue.get(0):null;
        if(shuffle){
            if(preparedSong!=null&&!preparedFromUpNext
                &&queue.contains(preparedSong)&&preparedSong!=current())
                return preparedSong;
            int n;do{n=new Random().nextInt(queue.size());}while(n==qIndex);
            return queue.get(n);
        }
        if(qIndex+1<queue.size())return queue.get(qIndex+1);
        if(repeatMode==1)return queue.get(0);
        return null;
    }
    boolean canGoNext(){return peekNextSong()!=null;}
    void releasePrepared(){
        if(nextPlayer!=null){try{nextPlayer.release();}catch(Exception ignored){}}
        nextPlayer=null;preparedSong=null;preparedIndex=-1;
        preparedFromUpNext=false;nextPrepared=false;
    }
    /** Siapkan player lagu berikutnya di muka: crossfade 0 = dipasang
        sebagai nextMediaPlayer (gapless), >0 = dimulai manual saat
        sisa waktu lagu ini masuk durasi crossfade. Sesi audio disamakan
        agar equalizer/bass/virtualizer tetap berlaku. */
    void prepareNext(){
        if(crossfading)return; // perubahan antrian berlaku setelah fade selesai
        releasePrepared();
        if(current()==null||sleepEndOfSong)return;
        Song cand=peekNextSong();
        if(cand==null)return;
        preparedSong=cand;
        preparedFromUpNext=!upNext.isEmpty()&&upNext.get(0)==cand;
        preparedIndex=preparedFromUpNext?-1:queue.indexOf(cand);
        preparedGain=gainOf(cand);
        try{
            final MediaPlayer np=new MediaPlayer();
            np.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            try{np.setAudioSessionId(player.getAudioSessionId());}
            catch(Exception ignored){}
            try{np.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);}
            catch(Exception ignored){}
            np.setDataSource(this,Uri.parse(cand.uri));
            np.setVolume(preparedGain,preparedGain);
            np.setOnCompletionListener(mp->{if(mp==player)onComplete();});
            np.setOnPreparedListener(mp->{
                if(nextPlayer!=mp)return;
                nextPrepared=true;
                if(crossfadeSec==0&&!crossfading)try{
                    player.setNextMediaPlayer(mp);}catch(Exception ignored){}
            });
            nextPlayer=np;
            np.prepareAsync();
            analyzeGainAsync(cand);
        }catch(Exception e){releasePrepared();}
    }
    /** Pindah ke lagu yang sudah disiapkan. alreadyStarted=true untuk
        gapless (sistem sudah memulai nextMediaPlayer sendiri). */
    boolean advanceToPrepared(boolean alreadyStarted){
        if(nextPlayer==null||preparedSong==null||!nextPrepared)return false;
        Song s=preparedSong;
        if(preparedFromUpNext){
            if(!upNext.isEmpty()&&upNext.get(0)==s)upNext.remove(0);
            queue.add(qIndex+1,s);qIndex=qIndex+1;
        }else qIndex=preparedIndex>=0?preparedIndex:queue.indexOf(s);
        MediaPlayer old=player;
        player=nextPlayer;nextPlayer=null;preparedSong=null;
        preparedIndex=-1;preparedFromUpNext=false;nextPrepared=false;
        currentGain=preparedGain;fadeMul=1f;applyVolume();
        try{if(!alreadyStarted){requestAudioFocus();player.start();}
            playbackStopped=false;}catch(Exception e){
            try{old.release();}catch(Exception ignored){}
            playCurrent();return true;}
        try{old.release();}catch(Exception ignored){}
        afterSongStarted(s);
        return true;
    }
    void startCrossfade(long remainingMs){
        if(crossfading||nextPlayer==null||!nextPrepared)return;
        crossfading=true;
        fadeDurMs=Math.max(300,Math.min(crossfadeSec*1000L,remainingMs));
        fadeStartMs=System.currentTimeMillis();
        fadePausedAccum=0;fadePauseStart=0;
        try{nextPlayer.setVolume(0,0);nextPlayer.start();}
        catch(Exception e){crossfading=false;return;}
        handler.post(fadeStep);
    }
    Runnable fadeStep=new Runnable(){public void run(){
        if(!crossfading)return;
        boolean playing=false;
        try{playing=player.isPlaying();}catch(Exception ignored){}
        long now=System.currentTimeMillis();
        if(!playing){ // jeda di tengah crossfade: bekukan kemajuan fade
            if(fadePauseStart==0)fadePauseStart=now;
            handler.postDelayed(this,150);return;
        }
        if(fadePauseStart>0){fadePausedAccum+=now-fadePauseStart;fadePauseStart=0;}
        float p=Math.min(1f,(now-fadeStartMs-fadePausedAccum)/(float)fadeDurMs);
        fadeMul=1f-p;applyVolume();
        if(nextPlayer!=null)try{nextPlayer.setVolume(
            preparedGain*p,preparedGain*p);}catch(Exception ignored){}
        if(p>=1f){finishCrossfade();return;}
        handler.postDelayed(this,80);
    }};
    void finishCrossfade(){
        if(!crossfading)return;
        crossfading=false;handler.removeCallbacks(fadeStep);
        advanceToPrepared(true);
    }
    void cancelCrossfade(){
        if(!crossfading)return;
        crossfading=false;handler.removeCallbacks(fadeStep);
        fadeMul=1f;applyVolume();
    }
    /** Perbarui highlight baris lagu aktif tanpa rebuild daftar. */
    void updateActiveRows(){
        Song cur=current();
        Iterator<SongRowRef> it=songRowRefs.iterator();
        while(it.hasNext()){
            SongRowRef r=it.next();
            if(r.row.getParent()==null){it.remove();continue;}
            boolean active=cur!=null&&cur.uri.equals(r.song.uri);
            r.row.setBackground(active?
                rounded(mix(card,accent,dark?0.16f:0.10f),14):null);
            r.title.setTextColor(active?accent:text);
            r.title.setTypeface(Typeface.create("sans-serif-medium",
                active?Typeface.BOLD:Typeface.NORMAL));
            r.slot.removeAllViews();
            if(active)r.slot.addView(icon("bars",accent,24),
                new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));
            else if(favorites.contains(r.song.uri))
                r.slot.addView(icon("heartFill",accent,20),
                    new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER));
        }
    }
    void togglePlay(){
        if(playbackStopped&&current()!=null){playCurrent();return;}
        try{if(player.isPlaying()){player.pause();
                if(crossfading&&nextPlayer!=null)nextPlayer.pause();}
            else{requestAudioFocus();player.start();
                if(crossfading&&nextPlayer!=null)nextPlayer.start();}
            updatePlayButtons();}
        catch(Exception e){if(current()!=null)playCurrent();}
    }
    // ---------- Notifikasi media / foreground service ----------
    AudioManager.OnAudioFocusChangeListener focusListener=change->{
        if(change==AudioManager.AUDIOFOCUS_LOSS
           ||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT){
            try{if(player.isPlaying()){player.pause();updatePlayButtons();}}catch(Exception ignored){}}};
    void requestAudioFocus(){
        try{AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);
            if(Build.VERSION.SDK_INT>=26)
                am.requestAudioFocus(new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setOnAudioFocusChangeListener(focusListener).build());
            else am.requestAudioFocus(focusListener,AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN);
        }catch(Exception ignored){}
    }
    void updatePlaybackNotification(){
        Song s=current();if(s==null||playbackStopped)return;
        boolean playing=false;long pos=0,dur=s.duration;
        try{playing=player.isPlaying();pos=player.getCurrentPosition();
            if(player.getDuration()>0)dur=player.getDuration();}catch(Exception ignored){}
        PlaybackService.cover=coverBitmap(s,400);
        Intent i=new Intent(this,PlaybackService.class)
            .setAction(PlaybackService.A_UPDATE)
            .putExtra("title",s.title).putExtra("artist",s.artist)
            .putExtra("album",s.album).putExtra("playing",playing)
            .putExtra("duration",dur).putExtra("position",pos);
        try{if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);}
        catch(Exception ignored){}
    }
    public void onNotifPlay(){handler.post(()->{
        if(playbackStopped){playCurrent();return;}
        try{requestAudioFocus();player.start();
            if(crossfading&&nextPlayer!=null)nextPlayer.start();}
        catch(Exception e){playCurrent();return;}
        updatePlayButtons();});}
    public void onNotifPause(){handler.post(()->{
        try{player.pause();
            if(crossfading&&nextPlayer!=null)nextPlayer.pause();}
        catch(Exception ignored){}updatePlayButtons();});}
    public void onNotifNext(){handler.post(()->next(true));}
    public void onNotifPrev(){handler.post(()->prev());}
    public void onNotifSeek(long pos){handler.post(()->doSeek((int)pos));}
    public void onNotifStop(){handler.post(()->{
        playbackStopped=true;cancelCrossfade();releasePrepared();
        try{player.pause();player.seekTo(0);}catch(Exception ignored){}
        if(miniCard!=null)miniCard.setVisibility(View.GONE);
        updatePlayButtons();});}
    /** Berikutnya: antrian eksplisit didahulukan, lalu shuffle/urutan/
        repeat-all. Player yang sudah disiapkan dipakai bila ada
        (gapless/crossfade), selain itu jalur biasa. */
    void next(boolean manual){
        if(queue.isEmpty()&&upNext.isEmpty())return;
        if(crossfading){finishCrossfade();return;}
        if(repeatMode==2&&!manual&&upNext.isEmpty()){
            try{player.seekTo(0);player.start();}catch(Exception ignored){}
            return;}
        if(advanceToPrepared(false))return;
        Song cand=peekNextSong();
        if(cand==null){updatePlayButtons();return;}
        if(!upNext.isEmpty()&&upNext.get(0)==cand){
            upNext.remove(0);queue.add(qIndex+1,cand);qIndex=qIndex+1;
        }else qIndex=queue.indexOf(cand);
        playCurrent();
    }
    void prev(){
        if(queue.isEmpty())return;
        if(crossfading){ // mundur dari tengah crossfade = lagu lama lagi
            cancelCrossfade();releasePrepared();prepareNext();return;}
        try{if(player.getCurrentPosition()>3000){player.seekTo(0);
            prepareNext();return;}}catch(Exception ignored){}
        qIndex=Math.max(0,qIndex-1);playCurrent();
    }
    /** Ganti lagu karena swipe: kiri = berikutnya, kanan = sebelumnya,
        selalu lagu lain sesuai urutan antrean (tidak mengulang dari
        awal seperti tombol prev bila sudah lewat 3 detik).
        Ujung antrean mengikuti mode repeat: repeat-all memutar ke
        ujung lain, selain itu tidak berubah (pemanggil memantulkan
        tampilan + toast). Shuffle untuk berikutnya memilih acak
        lagu lain; sebelumnya tetap urutan antrean. */
    boolean swipeChange(boolean toNext){
        if(toNext){
            if(!canGoNext())return false;
            next(true);return true;
        }
        if(queue.size()<=1)return false;
        if(qIndex>0)qIndex--;
        else if(repeatMode==1)qIndex=queue.size()-1;
        else return false;
        playCurrent();return true;
    }
    /** Swipe horizontal mengikuti jari + snap untuk ganti lagu.
        Hanya gerakan yang jelas horizontal yang diambil alih:
        gerakan vertikal (scroll lirik, tutup layar) dan ketukan
        biasa diteruskan apa adanya, jadi tombol/seekbar/klik
        mini player tetap bekerja. Ganti lagu bila jarak melewati
        ambang atau lemparan (fling) cukup cepat. */
    class SwipeListener implements View.OnTouchListener{
        final View move; final boolean mini;
        float downX,downY; long downTime;
        boolean dragging,vertical;
        SwipeListener(View move,boolean mini){this.move=move;this.mini=mini;}
        public boolean onTouch(View v,MotionEvent e){
            int slop=ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    downX=e.getRawX();downY=e.getRawY();
                    downTime=e.getEventTime();dragging=false;vertical=false;
                    move.animate().cancel();
                    // mini: kembalikan false agar klik (buka Now Playing)
                    // tetap hidup; view clickable tetap menerima MOVE.
                    // Now Playing: area ini milik swipe, konsumsi.
                    return !mini;
                case MotionEvent.ACTION_MOVE:{
                    if(vertical)return false;
                    float dx=e.getRawX()-downX,dy=e.getRawY()-downY;
                    if(!dragging){
                        if(Math.abs(dy)>slop&&Math.abs(dy)>=Math.abs(dx)*1.4f){
                            vertical=true;return false;}
                        if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.4f){
                            dragging=true;
                            if(v.getParent()!=null)
                                v.getParent().requestDisallowInterceptTouchEvent(true);
                        }else return !mini;
                    }
                    // mengikuti jari dengan sedikit redaman + memudar
                    move.setTranslationX(dx*0.92f);
                    float w=Math.max(1,move.getWidth());
                    move.setAlpha(1f-Math.min(0.35f,Math.abs(dx)/w*0.5f));
                    return true;}
                case MotionEvent.ACTION_UP:{
                    if(!dragging){reset();return !mini;}
                    float dx=e.getRawX()-downX;
                    long dt=Math.max(1,e.getEventTime()-downTime);
                    float vel=Math.abs(dx)/dt; // px per ms
                    int w=Math.max(1,move.getWidth());
                    float distThresh=Math.min(dp(80),w/4f);
                    boolean fling=Math.abs(dx)>dp(28)
                        &&vel>0.45f*getResources().getDisplayMetrics().density;
                    if(Math.abs(dx)>=distThresh||fling)finish(dx<0,dx);
                    else bounce();
                    dragging=false;return true;}
                case MotionEvent.ACTION_CANCEL:
                    if(dragging)bounce();else reset();
                    dragging=false;return true;
            }
            return false;
        }
        void reset(){move.setTranslationX(0);move.setAlpha(1f);}
        void bounce(){
            move.animate().translationX(0).alpha(1f).setDuration(220)
                .setInterpolator(new OvershootInterpolator(1.2f)).start();}
        /** Animasi keluar searah swipe, ganti lagu, masuk dari sisi
            berlawanan. Di ujung antrean (tanpa repeat-all) lagu
            tidak berubah: pantulan halus + toast kecil. */
        void finish(final boolean toNext,float dx){
            final float w=Math.max(1,move.getWidth());
            final float out=toNext?-w:w;
            move.animate().translationX(out).alpha(0.15f).setDuration(150)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(()->{
                    if(swipeChange(toNext)){
                        move.performHapticFeedback(
                            HapticFeedbackConstants.CLOCK_TICK);
                        move.setTranslationX(-out*0.7f);move.setAlpha(0.15f);
                        move.animate().translationX(0).alpha(1f)
                            .setDuration(240)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                    }else{
                        toast(queue.size()<=1?"Tidak ada lagu lain"
                            :toNext?"Lagu terakhir":"Lagu pertama");
                        bounce();
                    }
                }).start();
        }
    }
    void onComplete(){
        if(sleepEndOfSong){ // sleep timer "akhir lagu": berhenti di sini
            sleepEndOfSong=false;cancelCrossfade();releasePrepared();
            try{player.pause();player.seekTo(0);}catch(Exception ignored){}
            updatePlayButtons();updateSleepPill();
            toast("Sleep timer: berhenti di akhir lagu");return;}
        if(crossfading){finishCrossfade();return;}
        // gapless: nextMediaPlayer sudah dimulai sistem sendiri
        if(crossfadeSec==0&&advanceToPrepared(true))return;
        next(false);
    }
    // ---------- Sleep timer ----------
    String sleepStatusText(){
        if(sleepEndOfSong)return "Berhenti di akhir lagu ini";
        if(sleepAtMs>0){
            long rem=sleepAtMs-System.currentTimeMillis();
            if(rem>0)return "Sisa "+fmt(rem);
        }
        return "Mati";
    }
    void updateSleepPill(){
        if(sleepPillText==null)return;
        sleepPillText.setText(sleepAtMs>0||sleepEndOfSong
            ?"Timer "+(sleepEndOfSong?"akhir lagu"
                :fmt(Math.max(0,sleepAtMs-System.currentTimeMillis())))
            :"Timer");
    }
    void showSleepTimerDialog(){
        String[] opts={"15 menit","30 menit","60 menit","Akhir lagu ini","Matikan"};
        new AlertDialog.Builder(this)
            .setTitle("Sleep timer — sekarang: "+sleepStatusText())
            .setItems(opts,(d,w)->{
                sleepAtMs=0;sleepEndOfSong=false;
                if(w<3){int[] mins={15,30,60};
                    sleepAtMs=System.currentTimeMillis()+mins[w]*60000L;
                    toast("Sleep timer "+mins[w]+" menit");}
                else if(w==3){sleepEndOfSong=true;
                    // lepas player berikutnya agar gapless tidak
                    // tetap memulai lagu lain di akhir lagu ini
                    cancelCrossfade();releasePrepared();
                    try{player.setNextMediaPlayer(null);}catch(Exception ignored){}
                    toast("Berhenti di akhir lagu ini");}
                else toast("Sleep timer dimatikan");
                updateSleepPill();prepareNext();
            }).show();
    }
    void checkSleepTimer(){
        if(sleepAtMs>0&&System.currentTimeMillis()>=sleepAtMs){
            sleepAtMs=0;cancelCrossfade();
            try{player.pause();
                if(nextPlayer!=null&&nextPlayer.isPlaying())nextPlayer.pause();
            }catch(Exception ignored){}
            updatePlayButtons();toast("Sleep timer: musik dijeda");
        }
        updateSleepPill();
    }
    void updatePlayButtons(){
        boolean playing=false;try{playing=player.isPlaying();}catch(Exception ignored){}
        if(btnPlayIcon!=null)btnPlayIcon.setType(playing?"pause":"play");
        if(btnMiniPlayIcon!=null)btnMiniPlayIcon.setType(playing?"pause":"play");
        updatePlaybackNotification();
        Song ws=current();
        if(ws!=null)PlayerWidget.update(this,ws.title,ws.artist,playing,
            coverBitmap(ws,300));
    }
    void updateNowUi(){
        Song s=current();
        if(s==null){if(miniCard!=null)miniCard.setVisibility(View.GONE);return;}
        miniCard.setVisibility(View.VISIBLE);
        miniTitle.setText(s.title);miniArtist.setText(s.artist);
        miniCover.setImageBitmap(coverBitmap(s));
        if(nowTitle!=null){nowTitle.setText(s.title);nowArtist.setText(s.artist);
            nowCover.setImageBitmap(coverBitmap(s,700));}
        if(btnFavIcon!=null){boolean fav=favorites.contains(s.uri);
            btnFavIcon.setType(fav?"heartFill":"heart");
            btnFavIcon.setIconColor(fav?accent:text);}
        if(btnShuffleIcon!=null)btnShuffleIcon.setIconColor(shuffle?accent:sub);
        if(btnRepeatIcon!=null){btnRepeatIcon.setType(repeatMode==2?"repeat1":"repeat");
            btnRepeatIcon.setIconColor(repeatMode>0?accent:sub);}
        updatePlayButtons();
    }
    Runnable ticker=new Runnable(){public void run(){
        try{
            if(current()!=null&&player.getDuration()>0){
                int pos=player.getCurrentPosition(),dur=player.getDuration();
                if(miniSeek!=null&&!miniDragging)
                    miniSeek.setProgress((int)(1000L*pos/dur));
                if(seek!=null&&nowScreen!=null&&nowScreen.getParent()!=null){
                    if(seek.getMax()!=dur)seek.setMax(dur);
                    // saat drag, thumb & label waktu milik jari user;
                    // ticker tidak boleh menimpanya (dulu tiap 250ms
                    // posisi dipaksa balik sehingga seek terasa macet)
                    if(!seekDragging){seek.setProgress(pos);
                        timeCur.setText(fmt(pos));}
                    timeTot.setText(fmt(dur));}
                updateLyricHighlight(pos);
                // pemicu crossfade saat sisa lagu masuk durasi fade
                if(crossfadeSec>0&&!crossfading&&!sleepEndOfSong
                        &&repeatMode!=2||crossfadeSec>0&&!crossfading
                        &&!sleepEndOfSong&&!upNext.isEmpty()){
                    long rem=dur-pos;
                    boolean playing=false;
                    try{playing=player.isPlaying();}catch(Exception ignored){}
                    if(playing&&rem>0&&rem<=crossfadeSec*1000L)
                        startCrossfade(rem);
                }
            }
        }catch(Exception ignored){}
        checkSleepTimer();
        handler.postDelayed(this,250);}};
    String fmt(long ms){if(ms<=0)return "0:00";long s=ms/1000;
        return (s/60)+":"+String.format("%02d",s%60);}
    Bitmap placeholder(String title){
        int[] cols={0xFF1DB954,0xFF7B1FA2,0xFFE91E63,0xFF2196F3,0xFFFF9800,0xFF009688};
        int h=title==null?0:Math.abs(title.hashCode());
        int c1=cols[h%cols.length],c2=cols[(h/7+3)%cols.length];
        Bitmap bm=Bitmap.createBitmap(300,300,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(bm);
        Paint gp=new Paint(Paint.ANTI_ALIAS_FLAG);
        gp.setShader(new LinearGradient(0,0,300,300,c1,c2,Shader.TileMode.CLAMP));
        c.drawRect(0,0,300,300,gp);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(0xCCFFFFFF);p.setTextSize(130);
        p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextAlign(Paint.Align.CENTER);
        String ch=title!=null&&!title.isEmpty()?title.substring(0,1).toUpperCase():"♪";
        c.drawText(ch,150,195,p);return bm;
    }
    Bitmap coverBitmap(Song s){return coverBitmap(s,220);}
    Bitmap coverBitmap(Song s,int size){
        String key=s.uri+"@"+size;Bitmap cached=coverCache.get(key);
        if(cached!=null)return cached;
        Bitmap result=null;
        if(s.albumId>0){
            try{Uri u=ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"),s.albumId);
                Bitmap bm=MediaStore.Images.Media.getBitmap(getContentResolver(),u);
                if(bm!=null)result=Bitmap.createScaledBitmap(bm,size,size,true);
            }catch(Exception ignored){}}
        if(result==null){
            try{MediaMetadataRetriever mmr=new MediaMetadataRetriever();
                mmr.setDataSource(this,Uri.parse(s.uri));
                byte[] art=mmr.getEmbeddedPicture();mmr.release();
                if(art!=null){Bitmap bm=BitmapFactory.decodeByteArray(art,0,art.length);
                    if(bm!=null)result=Bitmap.createScaledBitmap(bm,size,size,true);}
            }catch(Exception ignored){}}
        if(result==null)result=placeholder(s.title);
        if(coverCache.size()<300)coverCache.put(key,result);
        return result;
    }

    // ---------- Now Playing ----------
    void showNowPlaying(){
        if(current()==null)return;
        if(nowScreen!=null)frame.removeView(nowScreen);
        LinearLayout scr=new LinearLayout(this);scr.setOrientation(LinearLayout.VERTICAL);
        scr.setBackground(gradient(mix(accent,0xFF000000,dark?0.62f:0.10f),bg,0));
        scr.setPadding(dp(24),dp(12),dp(24),dp(26));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        IconView close=icon("chevronDown",text,44);
        close.setOnClickListener(v->{frame.removeView(scr);nowScreen=null;});
        top.addView(close);
        TextView label=tv("SEDANG DIPUTAR",12,sub,true);
        label.setGravity(Gravity.CENTER);label.setLetterSpacing(0.18f);
        top.addView(label,lpw(0,-2,1));
        IconView eqTop=icon("sliders",text,44);
        eqTop.setOnClickListener(v->showEq());top.addView(eqTop);
        scr.addView(top);
        // area cover + judul: swipe kiri = lagu berikutnya,
        // swipe kanan = lagu sebelumnya (mengikuti jari, lalu snap).
        // Seekbar/kontrol di bawah area ini, jadi tidak konflik;
        // tombol favorit di dalam area tetap menerima ketukannya.
        LinearLayout swipeArea=new LinearLayout(this);
        swipeArea.setOrientation(LinearLayout.VERTICAL);
        swipeArea.setContentDescription(
            "Geser kiri untuk lagu berikutnya, geser kanan untuk lagu sebelumnya");
        nowCover=roundedImage(18);
        int coverSize=Math.min(getResources().getDisplayMetrics().widthPixels-dp(56),dp(340));
        LinearLayout.LayoutParams cp=lp(coverSize,coverSize);
        cp.gravity=Gravity.CENTER_HORIZONTAL;cp.setMargins(0,dp(18),0,dp(24));
        nowCover.setElevation(dp(12));swipeArea.addView(nowCover,cp);
        LinearLayout titleRow=new LinearLayout(this);titleRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tcol=new LinearLayout(this);tcol.setOrientation(LinearLayout.VERTICAL);
        nowTitle=tv("",22,text,true);nowTitle.setSingleLine(true);
        nowTitle.setEllipsize(TextUtils.TruncateAt.END);
        nowArtist=tv("",16,sub,false);nowArtist.setSingleLine(true);
        nowArtist.setEllipsize(TextUtils.TruncateAt.END);
        tcol.addView(nowTitle);tcol.addView(nowArtist);
        titleRow.addView(tcol,lpw(0,-2,1));
        btnFavIcon=icon("heart",text,52);
        btnFavIcon.setOnClickListener(v->{Song s=current();if(s==null)return;
            if(favorites.contains(s.uri))favorites.remove(s.uri);else favorites.add(s.uri);
            savePrefs();updateNowUi();});
        titleRow.addView(btnFavIcon);swipeArea.addView(titleRow);
        swipeArea.setOnTouchListener(new SwipeListener(swipeArea,false));
        scr.addView(swipeArea);
        seek=makeSeek(false);
        seek.setContentDescription("Geser untuk memindah posisi lagu");
        try{int dur=player.getDuration();if(dur>0){seek.setMax(dur);
            seek.setProgress(player.getCurrentPosition());}}catch(Exception ignored){}
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean u){
                // selama drag hanya preview label menit:detik; seek
                // sungguhan sekali saja saat jari dilepas
                if(u&&timeCur!=null){timeCur.setText(fmt(p));
                    timeCur.setTextColor(accent);}}
            public void onStartTrackingTouch(SeekBar s){seekDragging=true;
                if(s.getParent()!=null)
                    s.getParent().requestDisallowInterceptTouchEvent(true);}
            public void onStopTrackingTouch(SeekBar s){seekDragging=false;
                doSeek(s.getProgress());}});
        tapToSeek(seek,false);
        LinearLayout.LayoutParams skp=lp(-1,dp(48));skp.setMargins(0,dp(10),0,0);
        scr.addView(seek,skp);
        LinearLayout times=new LinearLayout(this);
        timeCur=tv("0:00",12,sub,false);timeTot=tv("0:00",12,sub,false);
        times.addView(timeCur,lpw(0,-2,1));times.addView(timeTot);scr.addView(times);
        LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);
        controls.setPadding(0,dp(14),0,dp(16));
        btnShuffleIcon=icon("shuffle",shuffle?accent:sub,48);
        btnShuffleIcon.setOnClickListener(v->{shuffle=!shuffle;savePrefs();updateNowUi();prepareNext();});
        controls.addView(btnShuffleIcon);
        IconView pv=icon("prev",text,56);margins(pv,10,0,6,0);
        pv.setOnClickListener(v->prev());controls.addView(pv);
        btnPlayIcon=icon("play",0xFFFFFFFF,76);btnPlayIcon.setCircleBg(accent);
        btnPlayIcon.setElevation(dp(8));
        btnPlayIcon.setOnClickListener(v->togglePlay());controls.addView(btnPlayIcon);
        IconView nx=icon("next",text,56);margins(nx,6,0,10,0);
        nx.setOnClickListener(v->next(true));controls.addView(nx);
        btnRepeatIcon=icon(repeatMode==2?"repeat1":"repeat",repeatMode>0?accent:sub,48);
        btnRepeatIcon.setOnClickListener(v->{repeatMode=(repeatMode+1)%3;savePrefs();updateNowUi();prepareNext();});
        controls.addView(btnRepeatIcon);scr.addView(controls);
        LinearLayout row2=new LinearLayout(this);row2.setGravity(Gravity.CENTER);
        LinearLayout lyrBtn=iconPill("mic","Lirik");
        lyrBtn.setOnClickListener(v->showLyrics());row2.addView(lyrBtn);
        LinearLayout qBtn=iconPill("library","Antrian");margins(qBtn,10,0,0,0);
        qBtn.setOnClickListener(v->showQueue());row2.addView(qBtn);
        LinearLayout sleepBtn=iconPill("clock","Timer");margins(sleepBtn,10,0,0,0);
        sleepPillText=(TextView)sleepBtn.getChildAt(1);
        sleepBtn.setOnClickListener(v->showSleepTimerDialog());
        row2.addView(sleepBtn);
        scr.addView(row2);updateSleepPill();
        nowScreen=scr;frame.addView(scr,new FrameLayout.LayoutParams(-1,-1));
        updateNowUi();
    }
    LinearLayout iconPill(String iconType,String label){
        LinearLayout b=new LinearLayout(this);b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);b.setBackground(rounded(card,999));
        b.setPadding(dp(16),dp(9),dp(18),dp(9));b.setClickable(true);
        b.addView(icon(iconType,accent,20));
        TextView t=tv(label,14,text,true);t.setPadding(dp(8),0,0,0);b.addView(t);
        return b;
    }

    // ---------- Layar antrian ----------
    void showQueue(){
        if(queueScreen!=null)frame.removeView(queueScreen);
        LinearLayout scr=new LinearLayout(this);scr.setOrientation(LinearLayout.VERTICAL);
        scr.setBackground(gradient(bg2,bg,0));
        scr.setPadding(dp(16),dp(12),dp(16),dp(16));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        IconView close=icon("chevronDown",text,44);
        close.setOnClickListener(v->{frame.removeView(scr);queueScreen=null;});
        top.addView(close);
        TextView label=tv("Antrian",20,text,true);label.setPadding(dp(8),0,0,0);
        top.addView(label,lpw(0,-2,1));
        if(!upNext.isEmpty()){
            TextView clear=tv("Kosongkan",14,accent,true);
            clear.setPadding(dp(12),dp(10),dp(4),dp(10));clear.setClickable(true);
            clear.setOnClickListener(v->{upNext.clear();prepareNext();
                toast("Antrian dikosongkan");showQueue();});
            top.addView(clear);
        }
        scr.addView(top);
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        Song cur=current();
        if(cur!=null){
            col.addView(queueSection("Sedang diputar"));
            col.addView(queueRow(cur,-1,true));
        }
        col.addView(queueSection("Antrian kamu ("+upNext.size()+")"
            +(upNext.isEmpty()?" — tambah dari menu lagu ⋮":"")));
        for(int i=0;i<upNext.size();i++)
            col.addView(queueRow(upNext.get(i),i,false));
        // sisa daftar putar setelah lagu ini (di luar antrian eksplisit)
        List<Song> rest=new ArrayList<>();
        for(int i=qIndex+1;i<queue.size()&&rest.size()<30;i++)rest.add(queue.get(i));
        if(!rest.isEmpty()){
            col.addView(queueSection("Berikutnya dari daftar"));
            for(Song s:rest)col.addView(queueRow(s,-2,false));
        }
        if(cur==null&&upNext.isEmpty())
            col.addView(tv("Belum ada lagu yang diputar.",15,sub,false));
        ScrollView sv=new ScrollView(this);sv.addView(col);
        scr.addView(sv,lpw(-1,0,1));
        queueScreen=scr;frame.addView(scr,new FrameLayout.LayoutParams(-1,-1));
    }
    TextView queueSection(String s){
        TextView t=tv(s,14,sub,true);t.setPadding(dp(4),dp(18),dp(4),dp(8));
        return t;
    }
    /** Baris antrian. idx>=0: item antrian eksplisit (naik/turun/hapus);
        idx=-1: sedang diputar; idx=-2: sisa daftar (ketuk untuk lompat). */
    View queueRow(final Song s,final int idx,boolean isCurrent){
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8),dp(7),dp(4),dp(7));
        if(isCurrent)row.setBackground(rounded(mix(card,accent,dark?0.16f:0.10f),14));
        ImageView cov=roundedImage(8);cov.setImageBitmap(coverBitmap(s));
        row.addView(cov,lp(dp(46),dp(46)));
        LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(12),0,dp(4),0);
        TextView t=tv(s.title,15,isCurrent?accent:text,true);
        t.setSingleLine(true);t.setEllipsize(TextUtils.TruncateAt.END);
        TextView a=tv(s.artist,13,sub,false);
        a.setSingleLine(true);a.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(t);c.addView(a);row.addView(c,lpw(0,-2,1));
        if(idx>=0){
            TextView up=tv("▲",16,sub,true);up.setPadding(dp(10),dp(12),dp(6),dp(12));
            up.setClickable(true);up.setContentDescription("Naikkan urutan");
            up.setOnClickListener(v->{if(idx>0){
                Collections.swap(upNext,idx,idx-1);prepareNext();showQueue();}});
            row.addView(up);
            TextView dn=tv("▼",16,sub,true);dn.setPadding(dp(6),dp(12),dp(6),dp(12));
            dn.setClickable(true);dn.setContentDescription("Turunkan urutan");
            dn.setOnClickListener(v->{if(idx<upNext.size()-1){
                Collections.swap(upNext,idx,idx+1);prepareNext();showQueue();}});
            row.addView(dn);
            IconView del=icon("trash",sub,40);del.setContentDescription("Hapus dari antrian");
            del.setOnClickListener(v->{upNext.remove(idx);prepareNext();
                toast("Dihapus dari antrian");showQueue();});
            row.addView(del);
            row.setOnClickListener(v->{ // ketuk: putar sekarang
                upNext.remove(idx);queue.add(qIndex+1,s);qIndex=qIndex+1;
                playCurrent();showQueue();});
        }else if(idx==-2){
            row.setOnClickListener(v->{
                int i=queue.indexOf(s);if(i>=0){qIndex=i;playCurrent();showQueue();}});
        }
        return row;
    }

    // ---------- Lirik sinkron ----------
    void applyLyricBundle(Lyrics.Bundle b){
        lyricOriginal=b.original;lyricRomaji=b.romaji;
        lyricJapanese=b.japanese;lyricRomajiFromLrclib=b.romajiFromLrclib;lyricRomajiPercent=b.romajiPercent;
        applyLyricMode();refreshLyricsList();fetchTranslation();
    }
    /** Cache-first: lirik yang pernah dimuat tampil dari cache offline
        (termasuk romaji), lalu diperbarui dari LRCLIB bila online dan
        disimpan lagi ke cache. Tanpa internet, cache tetap tampil. */
    void fetchLyrics(Song s){
        lyricLines=new ArrayList<>();lyricOriginal=new ArrayList<>();
        lyricRomaji=null;lyricJapanese=false;lyricActive=-1;lyricManualUntil=0;
        exec.execute(()->{
            Lyrics.Bundle cached=LyricsCache.load(this,s.title,s.artist,s.duration);
            if(cached!=null)handler.post(()->{
                if(current()==s)applyLyricBundle(cached);});
            if(cached!=null&&cached.manualChoice)return; // pilihan user, jangan ditimpa
            try{Lyrics.Bundle b=Lyrics.fetchBundle(s.title,s.artist,s.duration);
                if(b!=null&&b.original!=null&&!b.original.isEmpty()){
                    LyricsCache.save(this,s.title,s.artist,s.duration,b);
                    handler.post(()->{if(current()==s)applyLyricBundle(b);});
                }
            }catch(Exception ignored){/* offline: cache di atas tetap dipakai */}});
    }
    boolean romajiChosen(){return prefs.getBoolean("lyricRomaji",false);}
    /** Terapkan pilihan Asli/Romaji ke daftar yang ditampilkan. */
    void applyLyricMode(){
        boolean useRomaji=romajiChosen()&&lyricJapanese&&lyricRomaji!=null;
        lyricLines=useRomaji?lyricRomaji:lyricOriginal;
        lyricForceRebuild=true;
        updateLyricModeRow();
    }
    void setLyricRomaji(boolean romaji){
        prefs.edit().putBoolean("lyricRomaji",romaji).apply();
        if(romaji&&!lyricOriginal.isEmpty()&&!lyricJapanese)
            toast("Lirik lagu ini bukan bahasa Jepang");
        applyLyricMode();
        if(lyricsScreen!=null&&!lyricLines.isEmpty()){
            lyricManualUntil=0;refreshLyricsList();scrollLyricToActive(true);}
    }
    /** Baris pilihan Asli/Romaji di layar lirik (hanya lagu Jepang). */
    void updateLyricModeRow(){
        if(lyricModeRow==null)return;
        lyricModeRow.removeAllViews();
        if(!lyricJapanese){lyricModeRow.setVisibility(View.GONE);
            if(lyricModeNote!=null)lyricModeNote.setVisibility(View.GONE);return;}
        lyricModeRow.setVisibility(View.VISIBLE);
        boolean romaji=romajiChosen();
        TextView asli=pill("Asli",!romaji?accent:0x33FFFFFF,0xFFFFFFFF,true);
        TextView rom=pill("Romaji",romaji?accent:0x33FFFFFF,0xFFFFFFFF,true);
        asli.setOnClickListener(v->setLyricRomaji(false));
        rom.setOnClickListener(v->setLyricRomaji(true));
        lyricModeRow.addView(asli,lpw(0,-2,1));
        LinearLayout.LayoutParams rp=lpw(0,-2,1);rp.setMargins(dp(8),0,0,0);
        lyricModeRow.addView(rom,rp);
        if(lyricModeNote!=null){
            lyricModeNote.setVisibility(romaji?View.VISIBLE:View.GONE);
            lyricModeNote.setText(lyricRomajiFromLrclib
                ?"Romaji dari LRCLIB (kanji ikut teromaji)"
                :lyricRomajiPercent>=100
                    ?"Romaji dari konversi kana + kamus kanji — semua kanji terkonversi"
                    :lyricRomajiPercent>=0
                        ?"Romaji dari konversi kana + kamus kanji — "+lyricRomajiPercent
                            +"% kanji terkonversi, sisanya tampil asli"
                        :"Romaji dari konversi kana + kamus kanji");
        }
    }
    String transStyle(){return prefs.getString("lyricTrans","off");}
    void setTransStyle(String st){
        prefs.edit().putString("lyricTrans",st).apply();
        lyricTranslation=null;lyricForceRebuild=true;updateTransRow();
        refreshLyricsList();fetchTranslation();
    }
    void updateTransRow(){
        if(lyricTransRow==null)return;
        lyricTransRow.removeAllViews();
        String[][] opts={{"off","Terjemahan: Mati"},{"id-santai","ID Santai"},{"id","ID Baku"},{"en","English"}};
        String cur=transStyle();
        for(String[] o:opts){
            TextView b=pill(o[1],o[0].equals(cur)?accent:0x33FFFFFF,0xFFFFFFFF,true);
            b.setTextSize(12);
            b.setOnClickListener(v->setTransStyle(o[0]));
            LinearLayout.LayoutParams lp=lpw(0,-2,1);
            if(lyricTransRow.getChildCount()>0)lp.setMargins(dp(6),0,0,0);
            lyricTransRow.addView(b,lp);
        }
    }
    /** Terjemahan dari lirik ASLI (bukan romaji), cache per gaya. */
    void fetchTranslation(){
        String style=transStyle();
        if(style.equals("off")||lyricOriginal.isEmpty())return;
        Song s=current();if(s==null)return;
        List<String> src=new ArrayList<>();
        for(Lyrics.Line l:lyricOriginal)src.add(l.text);
        exec.execute(()->{
            List<String> tr=LyricsCache.loadTranslation(this,s.title,s.artist,s.duration,style);
            if(tr==null||tr.size()!=src.size()){
                tr=Translate.translateLines(src,style);
                boolean any=false;for(String x:tr)if(!x.isEmpty())any=true;
                if(any)LyricsCache.saveTranslation(this,s.title,s.artist,s.duration,style,tr);
                else {handler.post(()->toast("Terjemahan gagal, coba lagi nanti"));return;}
            }
            final List<String> ft=tr;
            handler.post(()->{if(current()==s&&transStyle().equals(style)){
                lyricTranslation=ft;lyricForceRebuild=true;refreshLyricsList();}});
        });
    }
    void showLyrics(){
        Song s=current();if(s==null){toast("Putar lagu dulu");return;}
        if(lyricsScreen!=null)frame.removeView(lyricsScreen);
        // Layar lirik SELALU gelap (gaya Spotify) agar teks kontras cukup
        // di tema terang / aksen hijau sekalipun.
        LinearLayout scr=new LinearLayout(this);scr.setOrientation(LinearLayout.VERTICAL);
        scr.setBackground(gradient(mix(accent,0xFF000000,0.72f),0xFF0B0B0F,0));
        scr.setPadding(dp(20),dp(12),dp(20),dp(8));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        IconView close=icon("chevronDown",0xFFFFFFFF,44);
        close.setOnClickListener(v->{frame.removeView(scr);lyricsScreen=null;});
        top.addView(close);
        LinearLayout tcol=new LinearLayout(this);tcol.setOrientation(LinearLayout.VERTICAL);
        tcol.setPadding(dp(6),0,0,0);
        TextView lt=tv(s.title,17,0xFFFFFFFF,true);lt.setSingleLine(true);
        lt.setEllipsize(TextUtils.TruncateAt.END);
        tcol.addView(lt);tcol.addView(tv(s.artist+" • lirik sinkron LRCLIB",13,0xFFC9C9D1,false));
        top.addView(tcol,lpw(0,-2,1));scr.addView(top);
        lyricModeRow=new LinearLayout(this);
        lyricModeRow.setPadding(0,dp(8),0,0);
        scr.addView(lyricModeRow);
        lyricModeNote=tv("",12,0xFFC9C9D1,false);
        lyricModeNote.setPadding(dp(4),dp(6),0,0);
        scr.addView(lyricModeNote);
        TextView pickLyric=pill("Lirik salah? Pilih lirik",0x33FFFFFF,0xFFFFFFFF,true);
        LinearLayout.LayoutParams plp=lp(-1,-2);plp.topMargin=dp(8);
        pickLyric.setOnClickListener(v->showLyricsPicker());
        scr.addView(pickLyric,plp);
        lyricTransRow=new LinearLayout(this);
        lyricTransRow.setPadding(0,dp(8),0,0);
        scr.addView(lyricTransRow);updateTransRow();
        updateLyricModeRow();
        // ScrollView + kolom baris: posisi tengah dihitung eksak dari
        // koordinat baris aktif, bukan tebakan offset ListView.
        lyricsScroll=new ScrollView(this);
        lyricsScroll.setVerticalScrollBarEnabled(false);
        lyricsScroll.setFillViewport(true);
        lyricsBox=new LinearLayout(this);lyricsBox.setOrientation(LinearLayout.VERTICAL);
        lyricsBox.setPadding(dp(4),0,dp(4),0);
        lyricsScroll.addView(lyricsBox,new ScrollView.LayoutParams(-1,-2));
        // scroll manual user: jeda auto-scroll, tombol kembali baru muncul
        lyricsScroll.setOnTouchListener((v,ev)->{
            if(ev.getAction()==MotionEvent.ACTION_MOVE){
                lyricManualUntil=System.currentTimeMillis()+5000;
                if(lyricBackBtn!=null)lyricBackBtn.setVisibility(View.VISIBLE);}
            return false;});
        FrameLayout lyrWrap=new FrameLayout(this);
        lyrWrap.addView(lyricsScroll,new FrameLayout.LayoutParams(-1,-1));
        lyricBackBtn=tv("↓  Kembali ke lirik aktif",14,0xFFFFFFFF,true);
        lyricBackBtn.setBackground(rounded(mix(accent,0xFF000000,0.25f),20));
        lyricBackBtn.setPadding(dp(18),dp(10),dp(18),dp(10));
        lyricBackBtn.setVisibility(View.GONE);
        lyricBackBtn.setOnClickListener(v->{
            lyricManualUntil=0;lyricBackBtn.setVisibility(View.GONE);
            scrollLyricToActive(true);});
        FrameLayout.LayoutParams bbLp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        bbLp.bottomMargin=dp(14);
        lyrWrap.addView(lyricBackBtn,bbLp);
        scr.addView(lyrWrap,lpw(-1,0,1));
        lyricsScreen=scr;frame.addView(scr,new FrameLayout.LayoutParams(-1,-1));
        lyricViews=new ArrayList<>();
        if(lyricLines.isEmpty()){
            showLyricMessage("Mencari lirik di LRCLIB…");
            fetchLyrics(s);
            handler.postDelayed(()->{if(lyricLines.isEmpty()&&lyricsScreen==scr)
                showLyricMessage("Lirik tidak ditemukan untuk lagu ini.");},6000);
        }else refreshLyricsList();
    }
    void showLyricMessage(String msg){
        if(lyricsBox==null)return;
        lyricsBox.removeAllViews();lyricViews=new ArrayList<>();
        TextView t=tv(msg,17,0xFFC9C9D1,false);t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10),dp(120),dp(10),dp(10));lyricsBox.addView(t);
    }
    void styleLyricViews(){
        for(int i=0;i<lyricViews.size();i++){
            TextView t=lyricViews.get(i);boolean active=i==lyricActive;
            t.setTextSize(active?24:17);
            t.setTextColor(active?0xFFFFFFFF:0xFFB9B9C4);
            t.setTypeface(Typeface.create("sans-serif-medium",
                active?Typeface.BOLD:Typeface.NORMAL));
            t.setBackground(active?rounded(mix(accent,0xFF000000,0.38f),14):null);
        }
    }
    void refreshLyricsList(){
        if(lyricsBox==null)return;
        if(lyricForceRebuild||lyricViews.size()!=lyricLines.size()){
            lyricForceRebuild=false;
            lyricsBox.removeAllViews();lyricViews=new ArrayList<>();
            // spacer setengah layar: baris pertama & terakhir bisa ke tengah
            lyricTopSpacer=new View(this);lyricsBox.addView(lyricTopSpacer,lp(-1,dp(300)));
            for(int i=0;i<lyricLines.size();i++){
                final int idx=i;
                String main=lyricLines.get(i).text.isEmpty()?"♪":lyricLines.get(i).text;
                String tr=(lyricTranslation!=null&&i<lyricTranslation.size())
                    ?lyricTranslation.get(i):"";
                TextView t=tv(main,17,0xFFB9B9C4,false);
                if(tr!=null&&!tr.isEmpty()&&!tr.equalsIgnoreCase(main)){
                    android.text.SpannableString ss=new android.text.SpannableString(main+"\n"+tr);
                    ss.setSpan(new android.text.style.RelativeSizeSpan(0.72f),
                        main.length()+1,ss.length(),0);
                    ss.setSpan(new android.text.style.ForegroundColorSpan(0xFF9FD8B4),
                        main.length()+1,ss.length(),0);
                    t.setText(ss);
                }
                t.setPadding(dp(14),dp(12),dp(14),dp(12));t.setGravity(Gravity.CENTER);
                t.setOnClickListener(v->{
                    long tm=lyricLines.get(idx).time;
                    if(tm>=0){player.seekTo((int)tm);try{player.start();}catch(Exception ignored){}lyricManualUntil=0;
                        if(lyricBackBtn!=null)lyricBackBtn.setVisibility(View.GONE);
                        lyricActive=idx;styleLyricViews();
                        updatePlaybackNotification();scrollLyricToActive(true);}});
                lyricViews.add(t);lyricsBox.addView(t,lp(-1,-2));
            }
            lyricBottomSpacer=new View(this);lyricsBox.addView(lyricBottomSpacer,lp(-1,dp(300)));
        }
        try{int pos=player.getCurrentPosition();
            int idx=Lyrics.activeIndex(lyricLines,pos);
            if(idx>=0)lyricActive=idx;
        }catch(Exception ignored){}
        styleLyricViews();
        if(lyricsScroll!=null)lyricsScroll.post(()->{
            sizeLyricSpacers();scrollLyricToActive(false);});
    }
    void sizeLyricSpacers(){
        if(lyricsScroll==null)return;
        int half=Math.max(dp(120),lyricsScroll.getHeight()/2);
        if(lyricTopSpacer!=null)lyricTopSpacer.setLayoutParams(lp(-1,half));
        if(lyricBottomSpacer!=null)lyricBottomSpacer.setLayoutParams(lp(-1,half));
    }
    /** Baris aktif selalu di TENGAH vertikal layar lirik. */
    void scrollLyricToActive(boolean force){
        if(lyricsScroll==null||lyricActive<0||lyricActive>=lyricViews.size())return;
        if(!force&&System.currentTimeMillis()<lyricManualUntil)return;
        lyricsScroll.post(()->{
            if(lyricActive<0||lyricActive>=lyricViews.size())return;
            sizeLyricSpacers();
            lyricsBox.requestLayout();
            lyricsScroll.post(()->{
                if(lyricActive<0||lyricActive>=lyricViews.size())return;
                TextView t=lyricViews.get(lyricActive);
                int target=t.getTop()+t.getHeight()/2-lyricsScroll.getHeight()/2;
                lyricsScroll.smoothScrollTo(0,Math.max(0,target));
            });
        });
    }
    void updateLyricHighlight(int pos){
        if(lyricLines.isEmpty()||lyricsScreen==null||lyricsScreen.getParent()==null)return;
        int idx=Lyrics.activeIndex(lyricLines,pos);
        if(idx!=lyricActive){
            lyricActive=idx;styleLyricViews();scrollLyricToActive(false);
        }
        if(lyricBackBtn!=null&&lyricBackBtn.getVisibility()==View.VISIBLE
           &&System.currentTimeMillis()>=lyricManualUntil){
            lyricBackBtn.setVisibility(View.GONE);scrollLyricToActive(false);}
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override public void onBackPressed(){
        if(eqScreen!=null){frame.removeView(eqScreen);eqScreen=null;}
        else if(lyricsScreen!=null){frame.removeView(lyricsScreen);lyricsScreen=null;}
        else if(nowScreen!=null){frame.removeView(nowScreen);nowScreen=null;}
        else if(selectionMode)exitSelection();
        else if(viewType.equals("collection"))showTab();
        else super.onBackPressed();
    }
    @Override protected void onDestroy(){handler.removeCallbacks(ticker);super.onDestroy();}
}
