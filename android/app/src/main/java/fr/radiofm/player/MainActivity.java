package fr.radiofm.player;

import android.app.Activity;
import android.content.ComponentName;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.List;

public class MainActivity extends Activity {
    private MediaBrowser browser;
    private MediaController controller;
    private GridLayout stationList;
    private TextView stationName, status, programme;
    private String selectedId;
    private Button toggle;
    private boolean playing;
    private static final int INK = Color.rgb(23,39,35);
    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }
    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text); view.setTextSize(size); view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }
    private final MediaController.Callback updates = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { render(state); }
        @Override public void onMetadataChanged(MediaMetadata data) {
            if (data == null) return;
            stationName.setText(data.getString(MediaMetadata.METADATA_KEY_TITLE));
            String title = data.getString(MediaMetadata.METADATA_KEY_ARTIST);
            programme.setText(title);
            programme.setVisibility(title == null || title.isEmpty() ? View.GONE : View.VISIBLE);
            selectedId = data.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
            for (int i = 0; i < stationList.getChildCount(); i++) styleTile(stationList.getChildAt(i));
        }
        @Override public void onSessionDestroyed() { toggle.setEnabled(false); }
    };
    private void render(PlaybackState state) {
        if (state == null) return;
        int s = state.getState();
        playing = s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING;
        toggle.setText(playing ? "Arrêter" : "Écouter le direct");
        status.setText(s == PlaybackState.STATE_ERROR ? state.getErrorMessage() : s == PlaybackState.STATE_PLAYING ?
            "En direct" : s == PlaybackState.STATE_BUFFERING ? "Connexion au direct…" : "À l’arrêt");
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(244,244,236));
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL); layout.setPadding(dp(20),dp(16),dp(20),dp(16));
        scroll.addView(layout); setContentView(scroll);
        layout.addView(label("Radio FM",27,INK,true));
        LinearLayout now = new LinearLayout(this);
        now.setOrientation(LinearLayout.VERTICAL); now.setBackgroundColor(INK);
        now.setPadding(dp(18),dp(16),dp(18),dp(16));
        LinearLayout.LayoutParams panel = new LinearLayout.LayoutParams(-1,-2); panel.setMargins(0,dp(16),0,dp(16)); layout.addView(now,panel);
        status = label("Connexion au lecteur…",14,Color.rgb(212,247,130),false); now.addView(status);
        stationName = label("Direct",32,Color.WHITE,true); now.addView(stationName);
        programme = label("",18,Color.WHITE,false); programme.setVisibility(View.GONE); now.addView(programme);
        toggle = new Button(this); toggle.setText("Écouter le direct"); toggle.setEnabled(false); now.addView(toggle);
        toggle.setOnClickListener(v -> {
            if (controller == null) return;
            if (playing) controller.getTransportControls().pause(); else controller.getTransportControls().play();
        });
        layout.addView(label("Mes stations",21,INK,true));
        stationList = new GridLayout(this);
        stationList.setColumnCount(getResources().getConfiguration().screenWidthDp >= 600 ? 3 : 2);
        layout.addView(stationList);
        browser = new MediaBrowser(this,new ComponentName(this,RadioService.class), new MediaBrowser.ConnectionCallback() {
            @Override public void onConnected() {
                controller = new MediaController(MainActivity.this,browser.getSessionToken());
                setMediaController(controller); controller.registerCallback(updates);
                updates.onMetadataChanged(controller.getMetadata()); render(controller.getPlaybackState());
                toggle.setEnabled(true);
                browser.subscribe(browser.getRoot(),new MediaBrowser.SubscriptionCallback() {
                    @Override public void onChildrenLoaded(String parent,List<MediaBrowser.MediaItem> items) {
                        stationList.removeAllViews();
                        for (MediaBrowser.MediaItem item : items) addStation(item.getDescription());
                    }
                });
            }
            @Override public void onConnectionFailed() { status.setText("Lecteur indisponible"); }
        },null);
    }
    private void addStation(MediaDescription item) {
        ImageButton tile = new ImageButton(this);
        tile.setImageBitmap(item.getIconBitmap());
        tile.setPadding(dp(10),dp(10),dp(10),dp(10));
        tile.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tile.setContentDescription("Écouter " + item.getTitle()); tile.setTag(item.getMediaId());
        GridLayout.LayoutParams cell = new GridLayout.LayoutParams();
        cell.columnSpec = GridLayout.spec(GridLayout.UNDEFINED,1f); cell.width = 0;
        cell.height = dp(getResources().getConfiguration().screenWidthDp >= 600 ? 150 : 120);
        cell.setMargins(dp(4),dp(4),dp(4),dp(4));
        stationList.addView(tile,cell); styleTile(tile);
        tile.setOnClickListener(v -> { if (controller != null) controller.getTransportControls().playFromMediaId(item.getMediaId(),null); });
    }
    private void styleTile(View tile) {
        boolean selected = tile.getTag().equals(selectedId);
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setCornerRadius(dp(14)); surface.setColor(Color.WHITE);
        surface.setStroke(dp(selected ? 3 : 1), selected ? INK : Color.rgb(205,211,198));
        tile.setSelected(selected);
        tile.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x22425f43),surface,null));
    }
    @Override public void onStart() { super.onStart(); browser.connect(); }
    @Override public void onStop() {
        if (controller != null) controller.unregisterCallback(updates);
        controller=null; browser.disconnect(); toggle.setEnabled(false); super.onStop();
    }
}
