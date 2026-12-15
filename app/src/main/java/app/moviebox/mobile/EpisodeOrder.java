package app.moviebox.mobile;

import java.util.TreeSet;
import org.json.*;

final class EpisodeOrder {
    static long code(int season,int episode) {return ((long)season<<32)|(episode&0xffffffffL);}
    static int season(long code){return (int)(code>>>32);}
    static int episode(long code){return (int)code;}
    static JSONArray from(JSONObject detail) {
        TreeSet<Long> sorted=new TreeSet<>();
        JSONArray seasons=detail.optJSONArray("seasons");
        if(seasons!=null)for(int i=0;i<seasons.length();i++){
            JSONObject s=seasons.optJSONObject(i);
            if(s==null)continue;
            int season=s.optInt("number");
            JSONArray episodes=s.optJSONArray("episodes");
            if(episodes==null||season<0)continue;
            for(int j=0;j<episodes.length();j++){
                JSONObject e=episodes.optJSONObject(j);
                if(e!=null && e.optInt("number")>0)sorted.add(code(season,e.optInt("number")));
            }
        }
        return new JSONArray(sorted);
    }
    static long neighbor(JSONObject plan,int direction){
        if(plan==null||plan.optInt("episode")<=0)return -1;
        JSONArray list=plan.optJSONArray("order");
        if(list==null)return -1;
        long current=code(plan.optInt("season"),plan.optInt("episode"));
        for(int i=0;i<list.length();i++)if(list.optLong(i)==current)return list.optLong(i+direction,-1);
        return -1;
    }
}
