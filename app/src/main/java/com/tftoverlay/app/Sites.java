package com.tftoverlay.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** The list of sites the overlay can show, stored in SharedPreferences. */
public final class Sites {

    public static final class Site {
        public final String name;
        public final String url;

        public Site(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    private static final String KEY_SITES = "sites";
    private static final String KEY_CURRENT = "currentSite";
    private static final String KEY_ITEMS_MOVED = "itemsChartMoved";

    /** The item combination chart bundled with the app, opened from its own toolbar button. */
    public static final Site ITEMS = new Site("아이템 조합표", "file:///android_asset/items.html");

    /** Recommended items per champion, bundled with the app (data from BROS.GG). */
    public static final Site CHAMPS = new Site("챔피언 추천 아이템", "file:///android_asset/champs.html");

    /** BROS.GG's Smeech unlock helper, opened from its own toolbar button. */
    public static final Site SMEECH = new Site("스미치 해금 도우미", "https://brosgg.com/smeech-helper");

    /** Bundled chart: artifact item -> recommended champions (data from BROS.GG). */
    public static final Site ARTIFACTS = new Site("유물 추천 챔피언", "file:///android_asset/artifacts.html");

    /** Bundled chart: OP.GG's augment tiers (OP to D) for the current patch. */
    public static final Site AUGMENTS = new Site("증강 티어", "file:///android_asset/augments.html");

    /** True for pages bundled with the app (no ad blocking needed). */
    public static boolean isBundled(String url) {
        return url != null && url.startsWith("file:///android_asset/");
    }

    private Sites() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("overlay", Context.MODE_PRIVATE);
    }

    public static List<Site> defaults() {
        List<Site> list = new ArrayList<>();
        list.add(new Site("BROS.GG", "https://brosgg.com/meta"));
        list.add(new Site("OP.GG TFT", "https://op.gg/ko/tft/meta-trends/comps"));
        list.add(new Site("롤체지지", "https://lolchess.gg/meta"));
        return list;
    }

    public static List<Site> load(Context c) {
        String raw = prefs(c).getString(KEY_SITES, null);
        if (raw == null) return defaults();
        List<Site> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                list.add(new Site(o.getString("name"), o.getString("url")));
            }
        } catch (JSONException e) {
            return defaults();
        }
        // The item chart has its own toolbar button now; a test build put it in the list.
        if (!prefs(c).getBoolean(KEY_ITEMS_MOVED, false)) {
            for (int i = list.size() - 1; i >= 0; i--) {
                if (list.get(i).url.equals(ITEMS.url)) list.remove(i);
            }
            save(c, list);
            prefs(c).edit().putBoolean(KEY_ITEMS_MOVED, true).apply();
        }
        return list;
    }

    public static void save(Context c, List<Site> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Site s : list) {
                arr.put(new JSONObject().put("name", s.name).put("url", s.url));
            }
        } catch (JSONException ignored) {
        }
        prefs(c).edit().putString(KEY_SITES, arr.toString()).apply();
    }

    /** The site currently shown, or the first one if it was deleted. Null if the list is empty. */
    public static Site current(Context c) {
        List<Site> list = load(c);
        if (list.isEmpty()) return null;
        String cur = prefs(c).getString(KEY_CURRENT, null);
        for (Site s : list) {
            if (s.url.equals(cur)) return s;
        }
        return list.get(0);
    }

    public static void setCurrent(Context c, Site s) {
        prefs(c).edit().putString(KEY_CURRENT, s.url).apply();
    }

    /** The page last viewed on this site, so switching back resumes where you were. */
    public static String lastPage(Context c, Site s) {
        return prefs(c).getString("last:" + s.url, s.url);
    }

    public static void setLastPage(Context c, Site s, String page) {
        prefs(c).edit().putString("last:" + s.url, page).apply();
    }

    /** Adds https:// when the user typed a bare address. */
    public static String normalizeUrl(String input) {
        String u = input.trim();
        if (u.isEmpty()) return u;
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
        return u;
    }
}
