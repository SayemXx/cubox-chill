package app.moviebox.mobile;

import android.app.*;
import android.content.Intent;
import android.os.*;
import org.json.*;
import androidx.media3.exoplayer.offline.*;
import java.io.File;
import java.nio.charset.StandardCharsets;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class EpisodeInstrumentation extends Instrumentation {
    PlayerActivity a;
    boolean online;
    void localPlayback()throws Exception{
        var ctx=getTargetContext();
        runOnMainSync(()->Offline.initialize(ctx));
        File file=File.createTempFile("test-series", ".mp4",ctx.getCacheDir());
        String base="fixture-"+System.nanoTime(), prefix="test:"+base+":2:";
        var index=(WritableDownloadIndex)Offline.manager.getDownloadIndex();
        try{
            try(var in=getContext().getAssets().open("test-video.mp4");var out=new java.io.FileOutputStream(file)){
                byte[] b=new byte[8192];int n;
                while((n=in.read(b))!=-1)out.write(b,0,n);
            }
            var uri=android.net.Uri.fromFile(file);
            var plan=Engine.json("item",Engine.json("title","Test"),"provider","test","base",base,
                "order",new JSONArray().put(EpisodeOrder.code(2,12)).put(EpisodeOrder.code(2,13)),"season",2,"episode",12);
            var source=Engine.json("url",uri.toString(),"plan",plan);
            for(int i=12;i<=13;i++){
                var req=new DownloadRequest.Builder(prefix+i,uri)
                    .setData(Engine.json("source",source).toString().getBytes(StandardCharsets.UTF_8)).build();
                index.putDownload(new Download(req,Download.STATE_COMPLETED,1,2,file.length(),0,0));
            }
            a=(PlayerActivity)startActivitySync(new Intent(ctx,PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("source",source.toString()).putExtra("title","Test · S2 E12").putExtra("offline",true)
                .putExtra("key",prefix+12).putExtra("downloadId",prefix+12));
            exercise();
        }finally{
            if(a!=null)runOnMainSync(a::finish);
            index.removeDownload(prefix+12);index.removeDownload(prefix+13);
            ctx.getSharedPreferences("resume",0).edit().remove(prefix+12).remove(prefix+13).apply();
            file.delete();
        }
    }
    String stage="order";
    @Override public void onCreate(Bundle args){super.onCreate(args);online=args!=null&&"true".equals(args.getString("online"));start();}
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
        String[] diagnostic={"no player"};
        runOnMainSync(()->{
            if(a.player!=null) diagnostic[0]=a.playerTitle.getText()+" loading="+a.loadingEpisode+
                " state="+a.player.getPlaybackState()+" position="+a.player.getCurrentPosition()+
                " error="+a.player.getPlayerError();
        });
        throw new AssertionError("No frames for E"+ep+" "+diagnostic[0]);
    }
    void exercise()throws Exception{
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
            if(!online){
                stage="offline playback";
                localPlayback();
                result.putString("stream","PASS offline ordering and boundaries, Next, Previous and automatic next with video frames");
                finish(Activity.RESULT_OK,result);return;
            }
            stage="live search";
            var ctx=getTargetContext();
            JSONArray titles=(JSONArray)Engine.request(ctx,Engine.json("op","search","provider","moviebox","query","Classroom of the Elite","page",1));
            JSONObject detail=(JSONObject)Engine.request(ctx,Engine.json("op","details","provider","moviebox","id",titles.getJSONObject(0).getJSONObject("id").getString("value")));
            JSONObject plan=StreamPicker.plan(detail,2,12);
            stage="resolve S2 E12";
            JSONObject src=StreamPicker.pick(ctx,plan,null,0,false).put("plan",plan);
            ctx.getSharedPreferences("resume",0).edit().remove("moviebox:"+plan.getString("base")+":2:12").apply();
            a=(PlayerActivity)startActivitySync(new Intent(ctx,PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("source",src.toString()).putExtra("title","Classroom · S2 E12")
                .putExtra("key","moviebox:"+plan.getString("base")+":2:12"));
            exercise();
            runOnMainSync(a::finish);
            result.putString("stream","PASS order, boundaries, gaps, season changes; rendered E12 -> Next E13 -> Previous E12 -> end -> E13");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable t){
            result.putString("stream","FAIL "+stage+" "+android.util.Log.getStackTraceString(t).replaceAll("https?://\\S+","[URL]"));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}
