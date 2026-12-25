package com.puremusic.player;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.widget.RemoteViews;

/**
 * Home-screen widget: cover, title, artist, prev / play-pause / next.
 *
 * <p>Button taps are broadcast back to this provider
 * ({@link #ACTION_WIDGET_PREV}, {@link #ACTION_WIDGET_PLAY},
 * {@link #ACTION_WIDGET_NEXT}). If {@link PlaybackService#listener} is alive
 * the tap is forwarded to it directly; otherwise {@link MainActivity} is
 * started with extra {@link #EXTRA_WIDGET_ACTION} = "prev" / "play" / "next"
 * so it can handle the action once it is up.
 *
 * <p>Call {@link #update(Context, String, String, boolean, Bitmap)} whenever
 * the track or play state changes. The last title/artist/playing state is
 * kept in SharedPreferences so {@link #onUpdate} can redraw the widget after
 * a launcher restart; the cover bitmap is not persisted.
 */
public class PlayerWidget extends AppWidgetProvider {

    public static final String ACTION_WIDGET_PREV = "com.puremusic.player.WIDGET_PREV";
    public static final String ACTION_WIDGET_PLAY = "com.puremusic.player.WIDGET_PLAY";
    public static final String ACTION_WIDGET_NEXT = "com.puremusic.player.WIDGET_NEXT";

    /** Extra key used when MainActivity has to handle a widget tap itself. */
    public static final String EXTRA_WIDGET_ACTION = "widget_action";
    public static final String VALUE_PREV = "prev";
    public static final String VALUE_PLAY = "play";
    public static final String VALUE_NEXT = "next";

    private static final String PREFS = "player_widget";
    private static final String KEY_TITLE = "widgetTitle";
    private static final String KEY_ARTIST = "widgetArtist";
    private static final String KEY_PLAYING = "widgetPlaying";

    private static final String DEFAULT_TITLE = "Pure Music Player";
    private static final String DEFAULT_ARTIST = "Tap to open";

    /** Cover bitmaps travel through Binder; keep them small. */
    private static final int MAX_COVER_PX = 256;

    private static final int REQ_PREV = 1001;
    private static final int REQ_PLAY = 1002;
    private static final int REQ_NEXT = 1003;
    private static final int REQ_OPEN = 1004;

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String title = prefs.getString(KEY_TITLE, DEFAULT_TITLE);
        String artist = prefs.getString(KEY_ARTIST, DEFAULT_ARTIST);
        boolean playing = prefs.getBoolean(KEY_PLAYING, false);
        // Cover is not persisted; buildViews falls back to the launcher icon.
        RemoteViews views = buildViews(context, title, artist, playing, null);
        for (int id : appWidgetIds) {
            appWidgetManager.updateAppWidget(id, views);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (ACTION_WIDGET_PREV.equals(action)
                || ACTION_WIDGET_PLAY.equals(action)
                || ACTION_WIDGET_NEXT.equals(action)) {
            handleButton(context, action);
            return;
        }
        super.onReceive(context, intent);
    }

    private void handleButton(Context context, String action) {
        PlaybackService.Listener listener = PlaybackService.listener;
        if (listener != null) {
            if (ACTION_WIDGET_PREV.equals(action)) {
                listener.onNotifPrev();
            } else if (ACTION_WIDGET_NEXT.equals(action)) {
                listener.onNotifNext();
            } else {
                boolean playing = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .getBoolean(KEY_PLAYING, false);
                if (playing) {
                    listener.onNotifPause();
                } else {
                    listener.onNotifPlay();
                }
            }
            // The icon is refreshed when MainActivity calls update() with the
            // new state; redrawing here would lose the cover bitmap.
            return;
        }
        String value = ACTION_WIDGET_PREV.equals(action) ? VALUE_PREV
                : ACTION_WIDGET_NEXT.equals(action) ? VALUE_NEXT
                : VALUE_PLAY;
        Intent open = new Intent(context, MainActivity.class);
        open.putExtra(EXTRA_WIDGET_ACTION, value);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(open);
    }

    /**
     * Push the current playback state to every widget instance and remember
     * it for the next {@link #onUpdate}. Safe to call when no widget is
     * placed: the state is still saved and shown once one is added.
     *
     * @param cover album art, or {@code null} to show the launcher icon
     */
    public static void update(Context context, String title, String artist,
                              boolean playing, Bitmap cover) {
        String safeTitle = (title == null || title.trim().isEmpty()) ? DEFAULT_TITLE : title;
        String safeArtist = (artist == null) ? "" : artist;

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_TITLE, safeTitle)
                .putString(KEY_ARTIST, safeArtist)
                .putBoolean(KEY_PLAYING, playing)
                .apply();

        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, PlayerWidget.class));
        if (ids.length == 0) {
            return;
        }
        RemoteViews views = buildViews(context, safeTitle, safeArtist, playing, cover);
        for (int id : ids) {
            manager.updateAppWidget(id, views);
        }
    }

    private static RemoteViews buildViews(Context context, String title, String artist,
                                          boolean playing, Bitmap cover) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_player);

        views.setTextViewText(R.id.widget_title, title);
        views.setTextViewText(R.id.widget_artist, artist);

        if (cover != null) {
            views.setImageViewBitmap(R.id.widget_cover, downscale(cover));
        } else {
            views.setImageViewResource(R.id.widget_cover, R.drawable.ic_launcher);
        }

        views.setImageViewResource(R.id.widget_play,
                playing ? android.R.drawable.ic_media_pause
                        : android.R.drawable.ic_media_play);
        views.setContentDescription(R.id.widget_play, playing ? "Pause" : "Play");

        views.setOnClickPendingIntent(R.id.widget_prev,
                broadcastIntent(context, ACTION_WIDGET_PREV, REQ_PREV));
        views.setOnClickPendingIntent(R.id.widget_play,
                broadcastIntent(context, ACTION_WIDGET_PLAY, REQ_PLAY));
        views.setOnClickPendingIntent(R.id.widget_next,
                broadcastIntent(context, ACTION_WIDGET_NEXT, REQ_NEXT));

        PendingIntent open = PendingIntent.getActivity(context, REQ_OPEN,
                new Intent(context, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_cover, open);
        views.setOnClickPendingIntent(R.id.widget_title, open);
        views.setOnClickPendingIntent(R.id.widget_artist, open);

        return views;
    }

    private static PendingIntent broadcastIntent(Context context, String action, int requestCode) {
        Intent intent = new Intent(context, PlayerWidget.class).setAction(action);
        return PendingIntent.getBroadcast(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static Bitmap downscale(Bitmap cover) {
        int w = cover.getWidth();
        int h = cover.getHeight();
        if (w <= MAX_COVER_PX && h <= MAX_COVER_PX) {
            return cover;
        }
        float scale = Math.min((float) MAX_COVER_PX / w, (float) MAX_COVER_PX / h);
        return Bitmap.createScaledBitmap(cover,
                Math.max(1, Math.round(w * scale)),
                Math.max(1, Math.round(h * scale)),
                true);
    }
}
