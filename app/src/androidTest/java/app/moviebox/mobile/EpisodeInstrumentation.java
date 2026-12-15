package app.moviebox.mobile;

import android.app.*;
import android.content.Intent;
import android.os.*;
import org.json.*;
import androidx.media3.common.Player;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class EpisodeInstrumentation extends Instrumentation {
    PlayerActivity a;
    String stage="order";
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    void playing(int ep)throws Exception{
        long end=SystemClock.elapsedRealtime()+90000;
        boolean[] ok={false};
        while(SystemClock.elapsedRealtime()<end){
            runOnMainSync(()->{
                if(a.player==null||a.loadingEpisode)return;
                var counters=a.player.getVideoDecoderCounters();
                if(counters!=null)counters.ensureUpdated();
                ok[0]=a.key.endsWith(":2:"+ep)&&a.player.isPlaying()&&counters!=null
                    &&counters.renderedOutputBufferCount>0&&a.playerTitle.getText().toString().endsWith("E"+ep);
            });
            if(ok[0])return;
            Thread.sleep(500);
        }
        throw new AssertionError("No frames for E"+ep);
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            JSONObject fixture=new JSONObject("{seasons:[{number:2,episodes:[{number:1}]},{number:1,episodes:[{number:4},{number:1},{number:4}]}]}");
            JSONObject p=Engine.json("order",EpisodeOrder.from(fixture),"season",1,"episode",1);
            check(EpisodeOrder.neighbor(p,-1)==-1,"first boundary");
            check(EpisodeOrder.neighbor(p,1)==EpisodeOrder.code(1,4),"gap");
            p.put("episode",4);
            check(EpisodeOrder.neighbor(p,1)==EpisodeOrder.code(2,1),"season change");
            p.put("season",2).put("episode",1);
            check(EpisodeOrder.neighbor(p,1)==-1,"last boundary");
            check(EpisodeOrder.neighbor(p,-1)==EpisodeOrder.code(1,4),"previous season");
            stage="live search";
            var ctx=getTargetContext();
            JSONArray titles=(JSONArray)Engine.request(ctx,Engine.json("op","search","provider","moviebox","query","Classroom of the Elite","page",1));
            JSONObject detail=(JSONObject)Engine.request(ctx,Engine.json("op","details","provider","moviebox","id",titles.getJSONObject(0).getJSONObject("id").getString("value")));
            JSONObject plan=StreamPicker.plan(detail,2,12);
            stage="resolve S2 E12";
            JSONObject src=StreamPicker.pick(ctx,plan,null,0,false).put("plan",plan);
            plan.put("base","test-episodes-"+System.nanoTime());
            a=(PlayerActivity)startActivitySync(new Intent(ctx,PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("source",src.toString()).putExtra("title","Classroom · S2 E12")
                .putExtra("key","moviebox:"+plan.getString("base")+":2:12"));
            playing(12);
            stage="manual next";
            runOnMainSync(()->a.nextEpisode.performClick());
            playing(13);
            stage="manual previous";
            runOnMainSync(()->a.previousEpisode.performClick());
            playing(12);
            stage="automatic next";
            runOnMainSync(()->a.player.seekTo(a.player.getDuration()-900));
            playing(13);
            runOnMainSync(a::finish);
            result.putString("stream","PASS order, boundaries, gaps, season changes; rendered E12 -> Next E13 -> Previous E12 -> end -> E13");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable t){
            result.putString("stream","FAIL "+stage+" "+android.util.Log.getStackTraceString(t).replaceAll("https?://\\S+","[URL]"));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}
