package com.example.lumia.services;

import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import com.example.lumia.BuildConfig;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.util.Log;
public class NavigationService {
    public interface Callback {
        void onRoute(String placeLabel, String firstSay);
        void onError(String message);
    }

    private static class Step {
        int type; String name; double dist; double endLat, endLng; boolean warned;
    }

    private static final String ORS_BASE = "https://api.heigit.org/openrouteservice";
    private static final String GEOCODE_BASE = "https://api.heigit.org/pelias/v1";
    private static final float WARN_M = 50f, ARRIVE_M = 20f;
    private static final double OFF_ROUTE_M = 40;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private List<Step> steps = new ArrayList<>();
    private double[][] path = new double[0][];
    private int index = 0;
    private boolean finished = true;
    private double destLat, destLng;
    private String destLabel = "";

    /** Tìm địa điểm theo tên rồi tìm đường đi bộ từ vị trí hiện tại. */
    public void startTo(String query, Location from, Callback cb) {
        if (BuildConfig.ORS_API_KEY.isEmpty()) { fail(cb, "Chưa có ORS_API_KEY"); return; }
        io.execute(() -> {
            try {
                String common = "&size=1"
                        + "&boundary.circle.lon=" + from.getLongitude()
                        + "&boundary.circle.lat=" + from.getLatitude()
                        + "&boundary.circle.radius=30";            // km quanh vị trí hiện tại

                JSONArray f = new JSONArray();
                List<String> tries = variants(query);
                for (String v : tries) {                            // 1) địa điểm cụ thể
                    String text = URLEncoder.encode(v, "UTF-8");
                    f = new JSONObject(http("GET",
                            GEOCODE_BASE + "/search?text=" + text + "&layers=venue" + common, null))
                            .getJSONArray("features");
                    if (f.length() > 0) break;
                }
                if (f.length() == 0) {                              // 2) đường, khu phố...
                    String text = URLEncoder.encode(tries.get(tries.size() - 1), "UTF-8");
                    f = new JSONObject(http("GET",
                            GEOCODE_BASE + "/search?text=" + text + common, null))
                            .getJSONArray("features");
                }
                if (f.length() == 0) { fail(cb, "Không tìm thấy " + query); return; }
                JSONObject feat = f.getJSONObject(0);
                JSONArray c = feat.getJSONObject("geometry").getJSONArray("coordinates");
                destLng = c.getDouble(0);
                destLat = c.getDouble(1);
                destLabel = query;
                doRoute(from, cb);
            } catch (Exception e) { fail(cb, e.getMessage()); }
        });
    }

    /** Tìm lại đường tới cùng điểm đến khi đi lệch. */
    public void reroute(Location from, Callback cb) {
        io.execute(() -> {
            try { doRoute(from, cb); } catch (Exception e) { fail(cb, e.getMessage()); }
        });
    }

    private void doRoute(Location from, Callback cb) throws Exception {
        JSONObject body = new JSONObject()
                .put("coordinates", new JSONArray()
                        .put(new JSONArray().put(from.getLongitude()).put(from.getLatitude()))
                        .put(new JSONArray().put(destLng).put(destLat)))
                .put("instructions", true)
                .put("language", "en");
        JSONObject feat = new JSONObject(
                http("POST", ORS_BASE + "/v2/directions/foot-walking/geojson", body.toString()))
                .getJSONArray("features").getJSONObject(0);

        JSONArray coords = feat.getJSONObject("geometry").getJSONArray("coordinates");
        double[][] np = new double[coords.length()][2];            // [lat, lng]
        for (int i = 0; i < coords.length(); i++) {
            np[i][0] = coords.getJSONArray(i).getDouble(1);
            np[i][1] = coords.getJSONArray(i).getDouble(0);
        }

        JSONArray js = feat.getJSONObject("properties").getJSONArray("segments")
                .getJSONObject(0).getJSONArray("steps");
        List<Step> ns = new ArrayList<>();
        for (int i = 0; i < js.length(); i++) {
            JSONObject o = js.getJSONObject(i);
            Step s = new Step();
            s.type = o.getInt("type");
            s.name = o.optString("name", "");
            s.dist = o.getDouble("distance");
            int endIdx = o.getJSONArray("way_points").getInt(1);
            s.endLat = np[endIdx][0];
            s.endLng = np[endIdx][1];
            ns.add(s);
        }
        if (ns.size() < 2) { fail(cb, "Điểm đến quá gần"); return; }

        String first = "Bắt đầu đi, đi " + meters(ns.get(0).dist) + " mét"
                + (ns.size() > 2 ? ", sau đó " + vi(ns.get(1)) : "");
        main.post(() -> {
            steps = ns; path = np; index = 0; finished = false;
            cb.onRoute(destLabel, first);
        });
    }

    /** Gọi mỗi lần GPS cập nhật. Trả về câu cần đọc, hoặc null. */
    public String checkProgress(Location loc) {
        if (finished || steps.size() < 2) return null;
        Step cur = steps.get(index);
        float[] d = new float[1];
        Location.distanceBetween(loc.getLatitude(), loc.getLongitude(), cur.endLat, cur.endLng, d);

        if (d[0] <= ARRIVE_M) {
            index++;
            if (index >= steps.size() - 1) { finished = true; return "Bạn đã đến nơi"; }
            Step s = steps.get(index);
            return vi(s) + ", sau đó đi " + meters(s.dist) + " mét";
        }
        if (d[0] <= WARN_M && !cur.warned) {
            cur.warned = true;
            return "Còn 50 mét, " + vi(steps.get(index + 1));
        }
        return null;
    }

    public boolean isFinished() { return finished; }

    /** Cách đường đi quá 40 m thì coi là đi lệch. */
    public boolean isOffRoute(Location loc) {
        if (finished || path.length < 2) return false;
        double min = Double.MAX_VALUE;
        for (int i = 0; i < path.length - 1; i++) {
            min = Math.min(min, distToSegment(loc.getLatitude(), loc.getLongitude(),
                    path[i], path[i + 1]));
        }
        return min > OFF_ROUTE_M;
    }

    // ---- tiện ích ----

    private static double distToSegment(double lat, double lng, double[] a, double[] b) {
        double k = Math.cos(Math.toRadians(lat)), m = 111320;
        double ax = (a[1] - lng) * k * m, ay = (a[0] - lat) * m;
        double bx = (b[1] - lng) * k * m, by = (b[0] - lat) * m;
        double dx = bx - ax, dy = by - ay, len2 = dx * dx + dy * dy;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len2));
        return Math.hypot(ax + t * dx, ay + t * dy);
    }

    private static String stripAccents(String s) {
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD);
        return n.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
    }

    /** Các cách viết để thử, theo thứ tự: tên tiếng Anh trước, tên gốc sau. */
    private static List<String> variants(String query) {
        String s = stripAccents(query).toLowerCase().trim();
        String[][] map = {
                {"cho ", " market"}, {"benh vien ", " hospital"}, {"cong vien ", " park"},
                {"san bay ", " airport"}, {"nha ga ", " station"}, {"sieu thi ", " supermarket"}
        };
        List<String> v = new ArrayList<>();
        for (String[] m : map) {
            if (s.startsWith(m[0]) && s.length() > m[0].length()) {
                v.add(s.substring(m[0].length()) + m[1]);
            }
        }
        v.add(s);
        return v;
    }
    private static long meters(double m) { return Math.max(10, Math.round(m / 10) * 10); }

    /** Câu tiếng Việt cho từng loại điểm rẽ của ORS (type 0-13). */
    private static String vi(Step s) {
        boolean hasName = s.name != null && !s.name.isEmpty() && !s.name.equals("-");
        String road = hasName ? " vào " + s.name : "";
        switch (s.type) {
            case 0:  return "rẽ trái" + road;
            case 1:  return "rẽ phải" + road;
            case 2:  return "rẽ trái gấp" + road;
            case 3:  return "rẽ phải gấp" + road;
            case 4:  return "chếch sang trái" + road;
            case 5:  return "chếch sang phải" + road;
            case 6:  return "đi thẳng" + (hasName ? " theo " + s.name : "");
            case 7:  return "vào vòng xuyến";
            case 8:  return "ra khỏi vòng xuyến";
            case 9:  return "quay đầu";
            case 10: return "đến nơi";
            case 12: return "giữ bên trái";
            case 13: return "giữ bên phải";
            default: return "tiếp tục đi thẳng";
        }
    }

    private String http(String method, String url, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestMethod(method);
        c.setRequestProperty("Authorization", BuildConfig.ORS_API_KEY);
        if (body != null) {
            c.setRequestProperty("Content-Type", "application/json");
            c.setDoOutput(true);
            try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes("UTF-8")); }
        }
        int code = c.getResponseCode();
        InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        if (code >= 400) throw new Exception("HTTP " + code + ": " + sb);
        return sb.toString();
    }

    private void fail(Callback cb, String msg) { main.post(() -> cb.onError(msg)); }
    public void close() {
        io.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }
}