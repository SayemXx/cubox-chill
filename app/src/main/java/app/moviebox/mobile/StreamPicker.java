package app.moviebox.mobile;

import android.content.Context;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import java.io.InputStream;
import java.net.*;

final class StreamPicker {
    static final Pattern HEIGHT=Pattern.compile("(?<![0-9])(2160|1440|1080|720|576|540|480|360|240|144)(?![0-9])");
    static int height(String text) {
        Matcher m=HEIGHT.matcher(text);
        if(m.find())return Integer.parseInt(m.group());
        return text.toLowerCase(Locale.ROOT).contains("4k")?2160:0;
    }
    static int audioRank(String name) {
        String s=name.toLowerCase(Locale.ROOT);
        if(s.contains("hindi")||s.contains("हिन्दी")||s.contains("हिंदी"))return 0;
        if(s.contains("english")&&!s.contains("sub"))return 1;
        return 2;
    }
    static int limit(long kbps) {
        return kbps>=24000?2160:kbps>=6500?1080:kbps>=2500?720:kbps>=900?480:360;
    }
    static JSONObject plan(JSONObject detail,int season,int episode) {
        JSONObject base=detail.optJSONObject("id");
        return Engine.json("item",WatchLibrary.compact(detail),"provider",base.optString("provider"),
            "base",base.optString("value"),"dubs",detail.optJSONArray("dubs"),"order",episode>0?EpisodeOrder.from(detail):null,"season",season,"episode",episode);
    }
    static List<JSONObject> editions(JSONObject plan) {
        List<JSONObject> out=new ArrayList<>();
        JSONArray d=plan.optJSONArray("dubs");
        if(d!=null)for(int i=0;i<d.length();i++){
            JSONObject dub=d.optJSONObject(i);
            if(dub!=null && !Engine.str(dub,"subject_id").isEmpty())out.add(dub);
        }
        for(JSONObject dub:out)if(dub.optString("subject_id").equals(plan.optString("base")))return out;
        out.add(Engine.json("label","Original audio","subject_id",plan.optString("base")));
        return out;
    }
    static JSONArray releases(Context c,JSONObject p,String id)throws Exception {
        return (JSONArray)Engine.request(c,Engine.json("op","releases","provider",p.getString("provider"),
            "id",id,"season",p.getInt("season"),"episode",p.getInt("episode")));
    }
    static final class Candidate {
        final JSONObject release; final int mirror,h;
        JSONObject source;
        long rate=-1;
        Candidate(JSONObject r,int i){release=r;mirror=i;h=height(r.optString("quality")+" "+r.optString("filename"));}
    }
    static List<Candidate> candidates(JSONArray releases){
        List<Candidate> list=new ArrayList<>();
        for(int i=0;i<releases.length();i++){
            JSONObject r=releases.optJSONObject(i);
            JSONArray mirrors=r.optJSONArray("mirrors");
            if(mirrors!=null)for(int j=0;j<mirrors.length();j++)list.add(new Candidate(r,j));
        }
        list.sort((a,b)->Integer.compare(b.h,a.h));
        return list;
    }
    static JSONObject resolve(Context c,String provider,Candidate a,boolean download)throws Exception {
        JSONObject src;
        if(provider.equals("fourkhdhub")&&!download)src=HubPlayback.resolve(c,a.release,a.mirror,false);
        else src=(JSONObject)Engine.request(c,Engine.json("op","resolve","provider",provider,
            "release",a.release,"mirror",a.mirror,"download",download));
        src.remove("subtitle");
        src.put("resource_id",Engine.str(a.release,"resource_id")).put("pickedHeight",a.h);
        if(provider.equals("fourkhdhub"))src.put("hubRelease",a.release).put("hubMirror",src.optInt("hubMirror",a.mirror));
        return src;
    }
    // Compare short real reads including startup latency, without downloading the entire file.
    static long sample(JSONObject src) {
        HttpURLConnection conn=null;
        try {
            long t=System.nanoTime();
            conn=(HttpURLConnection)new URL(src.getString("url")).openConnection();
            conn.setConnectTimeout(3000);conn.setReadTimeout(3000);
            for(var h:Offline.headers(src).entrySet())conn.setRequestProperty(h.getKey(),h.getValue());
            conn.setRequestProperty("Range","bytes=0-196607");
            conn.setRequestProperty("Accept-Encoding","identity");
            int code=conn.getResponseCode();
            if(code!=200 && code!=206)return -1;
            String type=conn.getContentType();
            if(type!=null && (type.startsWith("text/html")||type.contains("json")))return -1;
            try(InputStream in=conn.getInputStream()){
                byte[] b=new byte[16384];int n,total=0;
                long first=0;
                while(total<196608 && (n=in.read(b))>0){
                    if(total==0)first=System.nanoTime();
                    total+=n;
                    if(System.nanoTime()-t>4000000000L)break;
                }
                if(total==0)return -1;
                long end=System.nanoTime();
                src.put("estimatedKbps",total*8000000L/Math.max(1000000L,end-first));
                return total*8000000L/Math.max(1000000L,end-t);
            }
        } catch(Exception e){return -1;}finally{if(conn!=null)conn.disconnect();}
    }
    static JSONObject pick(Context c,JSONObject plan,String forcedId,int quality,boolean download)throws Exception {
        List<JSONObject> dubs=editions(plan);
        dubs.sort(Comparator.comparingInt(d->audioRank(d.optString("label"))));
        Set<String> tried=new HashSet<>();
        Exception last=null;
        for(JSONObject dub:dubs) {
            String id=dub.optString("subject_id");
            if(forcedId!=null&&!forcedId.equals(id)||!tried.add(id))continue;
            try {
                JSONArray files=releases(c,plan,id);
                List<Candidate> options=candidates(files);
                if(quality>0)options.removeIf(a->a.h!=quality);
                if(options.isEmpty())continue;
                Candidate choice=best(c,plan.getString("provider"),options,download);
                JSONObject src=choice.source;
                TreeSet<Integer> heights=new TreeSet<>(Collections.reverseOrder());
                for(Candidate a:candidates(files))if(a.h>0)heights.add(a.h);
                return src.put("heights",new JSONArray(heights)).put("editionId",id)
                    .put("editionLabel",dub.optString("label")).put("autoQuality",quality==0);
            }catch(Exception e){last=e;}
        }
        throw last!=null?last:new Exception("No playable file for this episode or edition.");
    }
    static Candidate best(Context c,String provider,List<Candidate> all,boolean download)throws Exception {
        // Sample distinct qualities first, then alternate servers of each quality.
        List<Candidate> queue=new ArrayList<>();
        Set<Integer> seen=new HashSet<>();
        for(Candidate a:all)if(seen.add(a.h))queue.add(a);
        for(Candidate a:all)if(!queue.contains(a))queue.add(a);
        if(!download && queue.size()>3 && queue.get(2).h>480){
            Candidate low=queue.get(queue.size()-1);
            for(Candidate a:queue)if(a.h<=480 && a.h>0){low=a;break;}
            queue.remove(low);queue.add(2,low);
        }
        if(download)queue.sort(Comparator.comparingInt(a->a.h>=720?0:1));
        Candidate unverified=null;
        ExecutorService pool=Executors.newFixedThreadPool(3);
        try {
            for(int i=0;i<queue.size();i+=3){
                List<Callable<Candidate>> jobs=new ArrayList<>();
                for(Candidate a:queue.subList(i,Math.min(i+3,queue.size())))jobs.add(()->{
                    a.source=resolve(c,provider,a,download);
                    a.rate=sample(a.source);
                    return a;
                });
                List<Candidate> working=new ArrayList<>();
                for(Future<Candidate> f:pool.invokeAll(jobs)){
                    try {
                        Candidate a=f.get();
                        if(a.rate>0)working.add(a);
                        else if(unverified==null)unverified=a;
                    }catch(ExecutionException ignored){}
                }
                if(working.isEmpty())continue;
                long speed=0;
                for(Candidate a:working)speed=Math.max(speed,a.source.optLong("estimatedKbps"));
                int cap=limit(speed);
                working.sort((a,b)->{
                    if(download){
                        if((a.h>=720)!=(b.h>=720))return a.h>=720?-1:1;
                        if(a.h<720 && a.h!=b.h)return Integer.compare(b.h,a.h);
                        double left=a.rate*Math.sqrt(Math.max(1,a.h));
                        double right=b.rate*Math.sqrt(Math.max(1,b.h));
                        return Double.compare(right,left);
                    }else{
                        if((a.h<=cap)!=(b.h<=cap))return a.h<=cap?-1:1;
                        if(a.h>cap && a.h!=b.h)return Integer.compare(a.h,b.h);
                    }
                    return a.h!=b.h?Integer.compare(b.h,a.h):Long.compare(b.rate,a.rate);
                });
                return working.get(0);
            }
        }finally{pool.shutdownNow();}
        if(unverified!=null)return unverified;
        throw new Exception("No available server. Try again later.");
    }
}
