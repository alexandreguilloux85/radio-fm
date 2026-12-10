package fr.radiofm.player;

import android.content.SharedPreferences;
import android.text.Html;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.regex.*;

// Called only by the service's single metadata worker.
final class NowPlaying {
    private static final String GUIDE = "https://myradioenligne.fr/programme";
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final Pattern COLUMN = Pattern.compile("<div class=\"schedule-col\" data-url=\"/([^\"]+)\" data-current-date=\"([^\"]+)\"");
    private static final Pattern EVENT = Pattern.compile("itemtype=\"https://schema.org/BroadcastEvent\"");
    private static final Pattern START = Pattern.compile("itemprop=\"startDate\" content=\"([^\"]+)\"");
    private static final Pattern END = Pattern.compile("itemprop=\"endDate\" content=\"([^\"]+)\"");
    private static final Pattern NAME = Pattern.compile("<span itemprop=\"name\">([^<]+)</span>");
    private static final Pattern RTL2_CARD = Pattern.compile("data-qect-info=\"([^\"]+)\"");
    private static final java.time.format.DateTimeFormatter RTL2_DATE =
        java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ROOT);
    private final SharedPreferences cache;
    private final Set<String> slugs = new HashSet<>();
    private String loadedDay = "";
    private JSONObject schedules = new JSONObject();
    private long nextGuideAttempt;

    NowPlaying(SharedPreferences cache, List<Station> stations) {
        this.cache = cache;
        for (Station s : stations) if (!s.scheduleSlug.isEmpty()) slugs.add(s.scheduleSlug);
    }

    String read(Station station) {
        if (station.icy) {
            try {
                String title = StreamTitle.read(station.url);
                if (useful(title, station.name)) return title;
            } catch (IOException ignored) { }
        }
        if (Thread.currentThread().isInterrupted()) return "";
        if (station.id.equals("rtl2")) {
            try {
                ZonedDateTime time = ZonedDateTime.now(PARIS);
                String url = "https://www.rtl2.fr/quel-est-ce-titre/" + RTL2_DATE.format(time) +
                    "/songs?hour=" + time.getHour() + "&minute=" + time.getMinute();
                String title = rtl2Track(download(url, 100000, true), System.currentTimeMillis());
                if (!title.isEmpty()) return title;
            } catch (IOException | JSONException ignored) { }
        }
        if (!station.metadataUrl.isEmpty()) {
            try {
                String data = download(station.metadataUrl, 32768, true);
                String title = live(station.id, data, System.currentTimeMillis());
                if (useful(title, station.name)) return title;
            } catch (IOException | JSONException ignored) { }
        }
        if (station.scheduleSlug.isEmpty() || Thread.currentThread().isInterrupted()) return "";
        try {
            long now = System.currentTimeMillis();
            String today = Instant.ofEpochMilli(now).atZone(PARIS).toLocalDate().toString();
            if (!today.equals(loadedDay)) {
                schedules = today.equals(cache.getString("date", "")) ?
                    new JSONObject(cache.getString("shows", "{}")) : new JSONObject();
                loadedDay = today;
                nextGuideAttempt = 0;
            }
            if (!schedules.has(station.scheduleSlug) && now >= nextGuideAttempt) {
                nextGuideAttempt = now + 15 * 60_000L;
                JSONObject parsed = parseGuide(download(GUIDE, 4_000_000, false), today, slugs);
                for (String slug : slugs) if (parsed.has(slug)) schedules.put(slug, parsed.get(slug));
                if (parsed.length() > 0) cache.edit().putString("date", today)
                    .putString("shows", schedules.toString()).apply();
            }
            return scheduled(schedules.optJSONArray(station.scheduleSlug), System.currentTimeMillis() / 1000);
        } catch (IOException | JSONException ignored) { return ""; }
    }

    static boolean useful(String text, String station) {
        return !text.isEmpty() && !text.equalsIgnoreCase(station)
            && !text.matches("(?i)^(?:en direct|le direct|live|unknown|n/a|undefined|null)$")
            && !text.matches("(\\d{5,})\\s*-\\s*\\1");
    }

    static String rtl2Track(String html, long nowMillis) throws JSONException {
        Matcher cards = RTL2_CARD.matcher(html);
        while (cards.find()) {
            String json = cards.group(1).replace("&#034;", "\"").replace("&quot;", "\"");
            if (json.contains("&")) json = Html.fromHtml(json, Html.FROM_HTML_MODE_COMPACT).toString();
            JSONObject song = new JSONObject(json);
            long start = song.optLong("start"), duration = song.optLong("duration");
            if (start <= 0 || duration <= 0 || nowMillis < start || nowMillis - start >= duration) continue;
            String title = song.optString("title").trim(), artist = song.optString("singer").trim();
            if (!title.isEmpty()) return artist.isEmpty() ? title : artist + " — " + title;
        }
        return "";
    }

    static String live(String id, String json, long nowMillis) throws JSONException {
        if (id.equals("fip")) {
            JSONObject feed = new JSONObject(json);
            if (!"fip".equals(feed.optString("stationName"))) return "";
            for (String key : new String[]{"now", "next"}) {
                JSONObject song = feed.optJSONObject(key);
                long sec = nowMillis / 1000;
                if (song == null || song.optLong("startTime") <= 0 ||
                    song.optLong("startTime") > sec || sec >= song.optLong("endTime")) continue;
                JSONObject first = song.optJSONObject("firstLine"), second = song.optJSONObject("secondLine");
                String title = first == null ? "" : first.optString("title").trim();
                String artist = second == null ? "" : second.optString("title").trim();
                if (!title.isEmpty()) return artist.isEmpty() ? title : artist + " — " + title;
            }
        } else if (id.equals("rtl") || id.equals("rtl2")) {
            JSONObject live = new JSONObject(json), time = live.optJSONObject("schedule");
            String title = live.optString("title").trim();
            if (id.equalsIgnoreCase(live.optString("name")) && time != null && time.optLong("start") > 0 &&
                time.optLong("start") <= nowMillis && nowMillis < time.optLong("end") && !title.isEmpty())
                return "Émission · " + title;
        } else {
            JSONArray rows = new JSONArray(json);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row != null && id.equals(row.optString("stationId"))) return row.optString("title").trim();
            }
        }
        return "";
    }

    static JSONObject parseGuide(String html, String date, Set<String> wanted) throws JSONException {
        JSONObject result = new JSONObject();
        Matcher col = COLUMN.matcher(html);
        boolean found = col.find();
        while (found) {
            String slug = col.group(1), day = col.group(2);
            int start = col.end();
            found = col.find();
            int end = found ? col.start() : html.length();
            if (!date.equals(day) || !wanted.contains(slug)) continue;
            Matcher event = EVENT.matcher(html).region(start, end);
            JSONArray shows = new JSONArray();
            boolean more = event.find();
            while (more) {
                int from = event.end();
                more = event.find();
                int to = more ? event.start() : end;
                Matcher name = NAME.matcher(html).region(from, to), a = START.matcher(html).region(from, to),
                    b = END.matcher(html).region(from, to);
                if (!a.find() || !b.find() || !name.find()) continue;
                try {
                    long begin = OffsetDateTime.parse(a.group(1)).toEpochSecond();
                    long until = OffsetDateTime.parse(b.group(1)).toEpochSecond() + 1;
                    if (until > begin) shows.put(new JSONArray().put(begin).put(until).put(name.group(1)));
                } catch (DateTimeException ignored) { }
            }
            if (shows.length() > 0) result.put(slug, shows);
        }
        return result;
    }

    static String scheduled(JSONArray shows, long sec) throws JSONException {
        if (shows != null) for (int i = 0; i < shows.length(); i++) {
            JSONArray row = shows.getJSONArray(i);
            if (row.getLong(0) <= sec && sec < row.getLong(1)) {
                String title = row.getString(2).trim();
                if (title.contains("&")) title = Html.fromHtml(title, Html.FROM_HTML_MODE_COMPACT).toString().trim();
                if (!title.isEmpty()) return "Émission prévue · " + title;
            }
        }
        return "";
    }

    private static String download(String url, int limit, boolean live) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(5000);
        conn.setUseCaches(false);
        conn.setRequestProperty("User-Agent", "RadioFM/1.5 (Android)");
        if (live) conn.setRequestProperty("Cache-Control", "no-cache");
        try (InputStream in = conn.getInputStream()) {
            if (url.startsWith("https://api.radio.de/") && (conn.getDate() <= 0 ||
                System.currentTimeMillis() - conn.getDate() > 180000 || conn.getHeaderFieldInt("Age", 0) > 180))
                throw new IOException("Métadonnées périmées");
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (Thread.currentThread().isInterrupted() || data.size() + n > limit) throw new IOException();
                data.write(buf, 0, n);
            }
            return data.toString(StandardCharsets.UTF_8.name());
        } finally { conn.disconnect(); }
    }
}
