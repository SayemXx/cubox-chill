package app.moviebox.mobile;

import android.content.Context;
import org.json.JSONObject;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Map;

final class HubPlayback {
    static JSONObject resolve(Context context, JSONObject release, int selected, boolean vlc) throws Exception {
        int count = release.getJSONArray("mirrors").length();
        JSONObject first = null;
        Exception error = null;
        HashSet<String> seen = new HashSet<>();
        // A single HubCloud mirror can return different playback and download hosts.
        int mirrors = Math.min(count, 3);
        for (int i = 0; i <= mirrors; i++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            int index = (selected + i % mirrors) % count;
            try {
                JSONObject candidate = (JSONObject) Engine.request(context, Engine.json(
                    "op","resolve","provider","fourkhdhub","release",release,
                    "mirror",index,"download",i == mirrors));
                String url = candidate.getString("url");
                if (!seen.add(url)) continue;
                candidate.put("hubMirror", index);
                if (first == null) first = candidate;
                if (probe(candidate, vlc)) return candidate.put("rangeVerified", true);
            } catch (Exception failure) { error = failure; }
        }
        if (first != null) return first;
        if (error != null) throw error;
        throw new Exception("No 4KHDHub server available");
    }

    static boolean probe(JSONObject source, boolean vlc) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(source.getString("url")).openConnection();
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(4000);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            if (!vlc) for (Map.Entry<String,String> h : Offline.headers(source).entrySet())
                connection.setRequestProperty(h.getKey(), h.getValue());
            connection.setRequestProperty("Accept-Encoding","identity");
            connection.setRequestProperty("Range","bytes=1048576-1048577");
            if (!valid(connection.getResponseCode(),connection.getHeaderField("Content-Range"),
                       connection.getContentEncoding())) return false;
            try (var input = connection.getInputStream()) {
                return input.read() >= 0 && input.read() >= 0;
            }
        } catch (Exception ignored) { return false; }
        finally { if (connection != null) connection.disconnect(); }
    }

    static boolean valid(int status, String header, String encoding) {
        if (status != 206 || header == null ||
            (encoding != null && !"identity".equalsIgnoreCase(encoding))) return false;
        long[] r = FastDownloader.range(header);
        return r != null && r[0] == 1048576 && r[1] == 1048577;
    }
}
