package fr.radiofm.player;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.browse.MediaBrowser.MediaItem;
import android.media.session.*;
import android.os.*;
import android.service.media.MediaBrowserService;
import java.util.*;
import java.text.Normalizer;

public class RadioService extends MediaBrowserService {
    private static final String CHANNEL = "direct", ROOT = "root", PAUSE = "fr.radiofm.PAUSE";
    static final String STATIONS = "stations";
    private static final String PLAYABLE_STYLE = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT";
    private static final int GRID_STYLE = 2;
    private static final int NOTICE = 1;
    private static final long ACTIONS = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE |
        PlaybackState.ACTION_STOP | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID |
        PlaybackState.ACTION_PLAY_FROM_SEARCH | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS;
    private final AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private List<Station> stations;
    private MediaSession session;
    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private boolean hasFocus, resumeAfterFocus;
    private int index;
    private String liveTitle = "";
    private final Handler titleHandler = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService titleWorker = java.util.concurrent.Executors.newSingleThreadExecutor();
    private NowPlaying nowPlaying;
    private java.util.concurrent.Future<?> pendingTitle;
    private void refreshTitle() {
        final MediaPlayer current = player;
        Station station = stations.get(index);
        if (current == null) return;
        pendingTitle = titleWorker.submit(() -> {
            String title = nowPlaying.read(station);
            titleHandler.post(() -> {
                if (player != current) return;
                if (!liveTitle.equals(title)) {
                    liveTitle = title;
                    metadata();
                    getSystemService(NotificationManager.class).notify(NOTICE,notification("En direct"));
                }
                titleHandler.postDelayed(this::refreshTitle,60000);
            });
        });
    }
    private final BroadcastReceiver unplug = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { pause(); }
    };
    @Override public void onCreate() {
        super.onCreate();
        stations = Station.read(this);
        nowPlaying = new NowPlaying(getSharedPreferences("programmes", MODE_PRIVATE), stations);
        String saved = getSharedPreferences("radio", MODE_PRIVATE).getString("station", "");
        for (int i = 0; i < stations.size(); i++) if (stations.get(i).id.equals(saved)) index = i;
        audio = getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(change -> {
                if (change == AudioManager.AUDIOFOCUS_LOSS) pause();
                else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT && player != null) {
                    resumeAfterFocus = true;
                    releasePlayer();
                    state(PlaybackState.STATE_PAUSED, null);
                } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                    if (resumeAfterFocus) play(index);
                    else if (player != null) player.setVolume(1f, 1f);
                } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && player != null) player.setVolume(.2f,.2f);
            }).build();
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL, "Lecture en direct", NotificationManager.IMPORTANCE_LOW));
        session = new MediaSession(this, "Radio FM");
        session.setSessionActivity(openApp());
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { play(index); }
            @Override public void onPause() { pause(); }
            @Override public void onStop() { pause(); }
            @Override public void onPlayFromMediaId(String id, Bundle extras) {
                for (int i = 0; i < stations.size(); i++) if (stations.get(i).id.equals(id)) { play(i); return; }
            }
            @Override public void onPlayFromSearch(String query, Bundle extras) {
                String q = normalize(query == null ? "" : query);
                if (q.isEmpty()) { play(index); return; }
                int best = -1, length = 0;
                for (int i = 0; i < stations.size(); i++) {
                    String name = normalize(stations.get(i).name);
                    if (q.contains(name) && name.length() > length) { best = i; length = name.length(); }
                }
                if (best >= 0) play(best);
            }
            @Override public void onSkipToNext() { play((index + 1) % stations.size()); }
            @Override public void onSkipToPrevious() { play((index + stations.size() - 1) % stations.size()); }
        });
        setSessionToken(session.getSessionToken());
        metadata();
        state(PlaybackState.STATE_PAUSED, null);
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unplug, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(unplug, filter);
    }
    private static String normalize(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.FRENCH), Normalizer.Form.NFD)
            .replace("deux","2").replaceAll("[^a-z0-9]", "");
    }
    @Override public BrowserRoot onGetRoot(String client, int uid, Bundle hints) {
        Bundle styles = new Bundle();
        styles.putInt(PLAYABLE_STYLE, GRID_STYLE);
        return new BrowserRoot(ROOT, styles);
    }
    private MediaItem stationsFolder() {
        Bundle styles = new Bundle();
        styles.putInt(PLAYABLE_STYLE, GRID_STYLE);
        MediaDescription folder = new MediaDescription.Builder().setMediaId(STATIONS)
            .setTitle("Mes stations").setExtras(styles)
            .setIconUri(android.net.Uri.parse("android.resource://" + getPackageName() + "/drawable/radio")).build();
        return new MediaItem(folder, MediaItem.FLAG_BROWSABLE);
    }
    @Override public void onLoadChildren(String parent, Result<List<MediaItem>> result) {
        List<MediaItem> items = new ArrayList<>();
        if (ROOT.equals(parent)) items.add(stationsFolder());
        else if (STATIONS.equals(parent)) for (Station station : stations) items.add(station.item());
        result.sendResult(items);
    }
    @Override public void onLoadItem(String id, Result<MediaItem> result) {
        if (STATIONS.equals(id)) { result.sendResult(stationsFolder()); return; }
        for (Station station : stations) if (station.id.equals(id)) { result.sendResult(station.item()); return; }
        result.sendResult(null);
    }
    private PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notification(String status) {
        Station s = stations.get(index);
        PendingIntent pause = PendingIntent.getService(this, 1, new Intent(this, RadioService.class).setAction(PAUSE), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_radio)
            .setContentTitle(s.name).setContentText(liveTitle.isEmpty() ? status : liveTitle).setLargeIcon(s.logo).setContentIntent(openApp())
            .setOnlyAlertOnce(true).setOngoing(true).setShowWhen(false)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause,"Arrêter",pause).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0)).build();
    }
    private void metadata() {
        Station s = stations.get(index);
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID,s.id)
            .putString(MediaMetadata.METADATA_KEY_TITLE,s.name).putString(MediaMetadata.METADATA_KEY_ARTIST,liveTitle)
            .putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI,s.logoUri.toString()).build());
    }
    private void state(int value, String error) {
        PlaybackState.Builder state = new PlaybackState.Builder().setActions(ACTIONS)
            .setState(value, PlaybackState.PLAYBACK_POSITION_UNKNOWN, value == PlaybackState.STATE_PLAYING ? 1f : 0f);
        if (error != null) state.setErrorMessage(error);
        session.setPlaybackState(state.build());
    }
    private void play(int requested) {
        resumeAfterFocus = false;
        releasePlayer();
        index = requested;
        getSharedPreferences("radio",MODE_PRIVATE).edit().putString("station",stations.get(index).id).apply();
        metadata();
        session.setActive(true);
        try {
            startForegroundService(new Intent(this, RadioService.class));
            startForeground(NOTICE, notification("Connexion au direct…"));
            if (!hasFocus) hasFocus = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if (!hasFocus) { fail("Audio occupé · Réessayer"); return; }
            MediaPlayer next = new MediaPlayer();
            player = next;
            next.setAudioAttributes(attributes);
            next.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            next.setOnPreparedListener(p -> {
                if (p != player) return;
                p.start();
                refreshTitle();
                state(PlaybackState.STATE_PLAYING, null);
                getSystemService(NotificationManager.class).notify(NOTICE, notification("En direct"));
            });
            next.setOnErrorListener((p, what, extra) -> { if (p == player) fail("Direct indisponible · Réessayer"); return true; });
            next.setOnCompletionListener(p -> { if (p == player) fail("Direct interrompu · Réessayer"); });
            next.setDataSource(stations.get(index).url);
            state(PlaybackState.STATE_BUFFERING, null);
            next.prepareAsync();
        } catch (Exception e) { fail("Lecture indisponible · Réessayer"); }
    }
    private void releasePlayer() {
        if (pendingTitle != null) pendingTitle.cancel(true);
        titleHandler.removeCallbacksAndMessages(null);
        if (!liveTitle.isEmpty()) { liveTitle = ""; metadata(); }
        if (player != null) { MediaPlayer old = player; player = null; old.release(); }
    }
    private void endPlayback() {
        resumeAfterFocus = false;
        releasePlayer();
        if (hasFocus) { hasFocus = false; audio.abandonAudioFocusRequest(focus); }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    private void pause() { endPlayback(); state(PlaybackState.STATE_PAUSED, null); }
    private void fail(String error) { endPlayback(); state(PlaybackState.STATE_ERROR, error); }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && PAUSE.equals(intent.getAction())) pause();
        return START_NOT_STICKY;
    }
    @Override public void onDestroy() {
        unregisterReceiver(unplug);
        releasePlayer();
        if (hasFocus) audio.abandonAudioFocusRequest(focus);
        titleWorker.shutdownNow();
        session.release();
        super.onDestroy();
    }
}
