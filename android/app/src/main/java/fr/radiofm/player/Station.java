package fr.radiofm.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser.MediaItem;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

final class Station {
    final String id, name, url, metadataUrl, scheduleSlug;
    final boolean icy;
    final Bitmap logo;
    final android.net.Uri logoUri;
    Station(Context context, JSONObject row) throws Exception {
        id = row.getString("id");
        logoUri = android.net.Uri.parse("android.resource://" + context.getPackageName() + "/drawable/station_" + id);
        name = row.getString("name");
        icy = row.optBoolean("icy");
        metadataUrl = row.optString("metadataUrl");
        scheduleSlug = row.optString("scheduleSlug");
        url = row.getString("url");
        try (InputStream input = context.getAssets().open("logos/" + id + ".png")) {
            logo = Bitmap.createScaledBitmap(BitmapFactory.decodeStream(input), 128, 128, true);
        }
    }
    MediaItem item() {
        MediaDescription description = new MediaDescription.Builder().setMediaId(id)
            .setTitle(name).setIconUri(logoUri).build();
        return new MediaItem(description, MediaItem.FLAG_PLAYABLE);
    }
    static List<Station> read(Context context) {
        try (BufferedReader input = new BufferedReader(new InputStreamReader(context.getAssets().open("stations.json"), "UTF-8"))) {
            StringBuilder json = new StringBuilder();
            String line;
            while ((line = input.readLine()) != null) json.append(line);
            JSONArray rows = new JSONArray(json.toString());
            List<Station> stations = new ArrayList<>();
            for (int i = 0; i < rows.length(); i++) stations.add(new Station(context, rows.getJSONObject(i)));
            return stations;
        } catch (Exception e) { throw new IllegalStateException("Catalogue illisible", e); }
    }
}
