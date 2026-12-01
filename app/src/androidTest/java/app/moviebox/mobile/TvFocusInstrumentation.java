package app.moviebox.mobile;
import android.app.*;
import android.os.Bundle;
import android.widget.*;
/** Exercises TV focus setup directly, including on a non-TV emulator. */
public class TvFocusInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();Throwable[] failure={null}; MainActivity activity=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); runOnMainSync(()->{
        try{
            LinearLayout root=new LinearLayout(getTargetContext());TextView button=new TextView(getTargetContext());button.setText("TV test");button.setOnClickListener(v->{});root.addView(button);
            TvSupport.focus(root);TvSupport.focus(root);
            int[] clicks={0};button.setOnClickListener(v->clicks[0]++);
            for(int key:new int[]{23,66,160}){
                TvSupport.activate(button,key,new android.view.KeyEvent(0,key));
                TvSupport.activate(button,key,new android.view.KeyEvent(1,key));
            }
            if(clicks[0]!=3)throw new AssertionError("Remote activation count: "+clicks[0]);
                        activity.tvShell("browse");
            LinearLayout tile=new LinearLayout(activity);TextView child=new TextView(activity);child.setText("Movie fixture");child.setFocusableInTouchMode(true);tile.addView(child);activity.body.addView(tile);
            int[] opened={0};tile.setOnClickListener(v->opened[0]++);
            child.requestFocus();
            for(int code:new int[]{23,66,160,96,109}){
                activity.dispatchKeyEvent(new android.view.KeyEvent(0,code));
                tile.setPressed(false);
                activity.dispatchKeyEvent(new android.view.KeyEvent(1,code));
            }
            if(opened[0]!=5)throw new AssertionError("Activity did not activate focused poster parent: "+opened[0]);
            // Some TV input bridges emit only release events. Still open exactly once.
            activity.dispatchKeyEvent(new android.view.KeyEvent(1,66));
            if(opened[0]!=6)throw new AssertionError("Release-only Enter failed");
            long now=android.os.SystemClock.uptimeMillis();
            activity.dispatchKeyEvent(new android.view.KeyEvent(now,now,0,23,0));
            activity.dispatchKeyEvent(new android.view.KeyEvent(now,now+100,0,23,1));
            activity.dispatchKeyEvent(new android.view.KeyEvent(now,now+200,1,23,0));
            if(opened[0]!=7)throw new AssertionError("Held OK activated more than once");
            android.view.KeyEvent canceled=new android.view.KeyEvent(now,now,1,66,0,0,0,0,android.view.KeyEvent.FLAG_CANCELED);
            activity.dispatchKeyEvent(canceled);
            if(opened[0]!=7)throw new AssertionError("Canceled Enter activated a movie");
            // Exercise the actual poster click listener, without contacting a provider.
            org.json.JSONObject movie=new org.json.JSONObject().put("title","Remote movie fixture").put("id",new org.json.JSONObject().put("provider","unsupported-test").put("value","fixture"));
            android.view.View poster=activity.poster(movie);activity.body.addView(poster);
            activity.status=new TextView(activity);activity.progress=new ProgressBar(activity);
            poster.setFocusableInTouchMode(true);poster.requestFocus();
            activity.dispatchKeyEvent(new android.view.KeyEvent(0,66));activity.dispatchKeyEvent(new android.view.KeyEvent(1,66));
            if(!activity.status.getText().toString().equals("Loading title…"))throw new AssertionError("Real poster did not request movie details");
            int request=activity.detailRequest;
            activity.loadDetail(movie);
            if(activity.detailRequest!=request)throw new AssertionError("Duplicate movie press queued another request");
            activity.onBackPressed();
            if(!activity.pendingDetail.isEmpty()||activity.detailTimeout!=null||activity.progress.getVisibility()!=android.view.View.GONE)throw new AssertionError("Back did not cancel loading");
            if(((android.view.ViewGroup)poster).getDescendantFocusability()!=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS)throw new AssertionError("Poster children can steal focus");
            android.view.View updates=activity.nav.getChildAt(4);updates.setFocusableInTouchMode(true);updates.requestFocus();
            activity.dispatchKeyEvent(new android.view.KeyEvent(0,23));activity.dispatchKeyEvent(new android.view.KeyEvent(1,23));
            if(!activity.screen.equals("updates"))throw new AssertionError("Remote did not open Updates");
            activity.loadDetail(movie);activity.detailTimeout.run();
            if(!activity.pendingDetail.isEmpty()||activity.detailTimeout!=null||activity.progress.getVisibility()!=android.view.View.GONE)throw new AssertionError("Timeout left the loading state stuck");
            activity.finish();
            button.setEnabled(false);
            if(TvSupport.activate(button,23,new android.view.KeyEvent(0,23)))throw new AssertionError("Disabled control consumed OK");
            button.setEnabled(true);
            if(!button.isFocusable()||button.getTag(R.id.tv_focus_initialized)==null)throw new AssertionError("Focus not initialized");
            button.getOnFocusChangeListener().onFocusChange(button,true);
            if(button.getForeground()==null)throw new AssertionError("Focus highlight missing");
            button.getOnFocusChangeListener().onFocusChange(button,false);
            if(button.getForeground()!=null)throw new AssertionError("Highlight not cleared");
        }catch(Throwable e){failure[0]=e;}
    });result.putString("stream",failure[0]==null?"PASS: real movie poster activation, five confirm keys, release-only Enter, held/canceled keys, duplicate suppression, cancel/timeout recovery, navigation and focus highlights":"FAIL: "+failure[0]);finish(failure[0]==null?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);}
}
