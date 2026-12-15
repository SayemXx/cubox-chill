package app.moviebox.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

final class WatchLibrary {
    static final long MONTH=30L*24*60*60*1000;
    static SharedPreferences prefs(Context c,boolean history) {
        return c.getSharedPreferences(history?"watch-history":"watch-list",0);
    }
    static String id(JSONObject title) {
        JSONObject id=title.optJSONObject("id");
        return id.optString("provider")+":"+id.optString("value");
    }
    static JSONObject compact(JSONObject detail) {
        return Engine.json("id",detail.optJSONObject("id"),"title",detail.optString("title"),
            "poster_url",Engine.str(detail,"poster_url"),"year",Engine.str(detail,"year"),
            "media_type",detail.optString("media_type"));
    }
    static void store(Context c,JSONObject title,boolean history,int season,int episode) {
        JSONObject entry=Engine.json("item",compact(title),"when",System.currentTimeMillis(),
            "season",season,"episode",episode);
        prefs(c,history).edit().putString(id(title),entry.toString()).apply();
    }
    static List<JSONObject> list(Context c,boolean history) {
        SharedPreferences p=prefs(c,history);
        List<JSONObject> all=new ArrayList<>();
        SharedPreferences.Editor cleanup=p.edit();
        for(var kv:p.getAll().entrySet()) {
            try {
                JSONObject entry=new JSONObject((String)kv.getValue());
                if(history && System.currentTimeMillis()-entry.optLong("when")>=MONTH) cleanup.remove(kv.getKey());
                else all.add(entry);
            } catch(Exception e) {cleanup.remove(kv.getKey());}
        }
        cleanup.apply();
        all.sort((a,b)->Long.compare(b.optLong("when"),a.optLong("when")));
        return all;
    }
}
