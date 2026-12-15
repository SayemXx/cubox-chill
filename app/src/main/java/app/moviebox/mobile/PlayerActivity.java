package app.moviebox.mobile;

import android.app.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.Rational;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import org.json.*;
import java.util.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class PlayerActivity extends Activity {
    volatile ExoPlayer player; PlayerView view; JSONObject source; String key; long position;
    final RemoteConfirm remoteConfirm=new RemoteConfirm();int transportKey=-1;
    boolean live=false; int liveRetries=0;
    final Runnable reconnectLive=()->{if(player!=null&&live&&!isFinishing()){player.seekToDefaultPosition();player.prepare();player.play();}};
    boolean playWhenReady=true,locked=false; float speed=1f,subtitleSize=.0533f;
    int fit=AspectRatioFrameLayout.RESIZE_MODE_FIT,repeat=Player.REPEAT_MODE_OFF;
    int orientation=ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR;
    TrackSelectionParameters selection; FrameLayout root; LinearLayout toolbar; TextView unlock;
    final android.os.Handler gestures=new android.os.Handler(android.os.Looper.getMainLooper());
    final TapSeek tapSeek=new TapSeek(); TextView gestureHud; android.media.AudioManager audio;
    float downX,downY,startingBrightness;int startingVolume;boolean moved,swiping;long startingSeekPosition,seekTarget;boolean canSwipeSeek;
    final Runnable singleTap=()->{if(view!=null&&!locked)view.performClick();};
    final Runnable hideGesture=()->{if(gestureHud!=null)gestureHud.animate().alpha(0f).setDuration(220).withEndAction(()->gestureHud.setVisibility(View.GONE)).start();};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);orientation=getSharedPreferences("player",0).getInt("orientation",ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);if(TvSupport.enabled(this))orientation=ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;setRequestedOrientation(orientation);getWindow().setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);immersive();
        try{source=new JSONObject(getIntent().getStringExtra("source"));}catch(Exception e){finish();return;}
        live=getIntent().getBooleanExtra("live",false);
        key=getIntent().getStringExtra("key");if(key==null)key=source.optString("url");
        position=state==null?getSharedPreferences("resume",0).getLong(key,0):state.getLong("position");
        speed=getSharedPreferences("player",0).getFloat("speed",1f);fit=getSharedPreferences("player",0).getInt("fit",AspectRatioFrameLayout.RESIZE_MODE_FIT);subtitleSize=getSharedPreferences("player",0).getFloat("subtitleSize",.0533f);
        if(live){position=0;speed=1f;repeat=Player.REPEAT_MODE_OFF;}
        if(state!=null){playWhenReady=state.getBoolean("playing",true);locked=state.getBoolean("locked",false);}
        root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
        view=new PlayerView(this);view.setBackgroundColor(Color.BLACK);view.setShutterBackgroundColor(Color.BLACK);
        view.setUseArtwork(false);view.setKeepContentOnPlayerReset(false);view.setResizeMode(fit);
        view.setShowSubtitleButton(true);view.setShowNextButton(false);view.setShowPreviousButton(false);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);view.setControllerShowTimeoutMs(4000);
        // All unused video space and the loading/reset shutter are explicitly pure black.
        View content=view.findViewById(androidx.media3.ui.R.id.exo_content_frame);if(content!=null)content.setBackgroundColor(Color.BLACK);
        if(view.getSubtitleView()!=null)view.getSubtitleView().setFractionalTextSize(subtitleSize);
        root.addView(view,new FrameLayout.LayoutParams(-1,-1));
        // Keep the classic player layout; use the app's themed, blur-capable dialogs for menus.
        View settingsButton=view.findViewById(androidx.media3.ui.R.id.exo_settings);
        if(settingsButton!=null)settingsButton.setOnClickListener(v->settings());
        View subtitleButton=view.findViewById(androidx.media3.ui.R.id.exo_subtitle);
        if(subtitleButton!=null)subtitleButton.setOnClickListener(v->subtitleOptions());

        toolbar=new LinearLayout(this);toolbar.setGravity(Gravity.CENTER_VERTICAL);toolbar.setPadding(dp(8),dp(6),dp(8),dp(6));toolbar.setBackgroundColor(0xb8000000);
        toolbar.addView(control("‹","Back to title",this::finish),new LinearLayout.LayoutParams(dp(44),dp(44)));
        installEpisodeButtons();
        TextView title=playerTitle=new TextView(this);title.setText(getIntent().getStringExtra("title"));title.setTextSize(14);title.setTextColor(Color.WHITE);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);toolbar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        if(onlineChoice())toolbar.addView(control("HD","Video quality",this::qualities),new LinearLayout.LayoutParams(dp(44),dp(44)));
        if(live)toolbar.addView(control("LIVE","Return to live edge",()->{if(player!=null)player.seekToDefaultPosition();}),new LinearLayout.LayoutParams(dp(48),dp(44)));
        toolbar.addView(control("Fit","Change video size",this::chooseFit),new LinearLayout.LayoutParams(dp(48),dp(44)));
        toolbar.addView(control("⋮","Player settings",this::settings),new LinearLayout.LayoutParams(dp(44),dp(44)));
        root.addView(toolbar,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        unlock=control("Unlock","Unlock player controls",()->setLocked(false));unlock.setBackgroundColor(0xcc202020);FrameLayout.LayoutParams up=new FrameLayout.LayoutParams(dp(82),dp(44),Gravity.TOP|Gravity.END);up.setMargins(0,dp(8),dp(12),0);root.addView(unlock,up);
        view.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener)visibility->{if(!locked&&!isInPictureInPictureMode())toolbar.setVisibility(visibility);if(TvSupport.enabled(this)){if(visibility==View.VISIBLE)focusPlaybackControl();else {root.clearFocus();root.requestFocus();}}});
        gestureHud=new TextView(this);gestureHud.setGravity(Gravity.CENTER);gestureHud.setTextColor(Color.WHITE);gestureHud.setTextSize(21);gestureHud.setTypeface(Typeface.DEFAULT,Typeface.BOLD);gestureHud.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);android.graphics.drawable.GradientDrawable bubble=new android.graphics.drawable.GradientDrawable();bubble.setColor(0xb8202020);bubble.setCornerRadius(dp(80));gestureHud.setBackground(bubble);gestureHud.setVisibility(View.GONE);root.addView(gestureHud,new FrameLayout.LayoutParams(dp(150),dp(150),Gravity.CENTER));
        audio=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);installGestures();setContentView(root);setLocked(locked);if(TvSupport.enabled(this)){root.setFocusable(true);root.setFocusableInTouchMode(true);root.getViewTreeObserver().addOnGlobalLayoutListener(()->{TvSupport.focus(toolbar);TvSupport.focus(unlock);});focusPlaybackControl();}
        root.setOnApplyWindowInsetsListener((v,insets)->{toolbar.setPadding(Math.max(dp(8),insets.getSystemWindowInsetLeft()),Math.max(dp(6),insets.getSystemWindowInsetTop()),Math.max(dp(8),insets.getSystemWindowInsetRight()),dp(6));return insets;});
    }
    ImageButton previousEpisode, nextEpisode;
    boolean loadingEpisode;
    int episodeToken;

    ImageButton episodeButton(boolean next) {
        ImageButton button=new ImageButton(this);
        button.setImageResource(next?android.R.drawable.ic_media_next:android.R.drawable.ic_media_previous);
        button.setColorFilter(Color.WHITE);
        button.setContentDescription(next?"Next episode":"Previous episode");
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setOnClickListener(v->openEpisode(next?1:-1,false));
        if(TvSupport.enabled(this))TvSupport.focus(button);
        return button;
    }
    void installEpisodeButtons(){
        JSONObject plan=source.optJSONObject("plan");
        if(live||plan==null||plan.optJSONArray("order")==null||plan.optInt("episode")<=0)return;
        ViewGroup controls=view.findViewById(androidx.media3.ui.R.id.exo_center_controls);
        if(controls==null)return;
        previousEpisode=episodeButton(false);
        nextEpisode=episodeButton(true);
        controls.addView(previousEpisode,0,new ViewGroup.LayoutParams(dp(46),dp(48)));
        controls.addView(nextEpisode,new ViewGroup.LayoutParams(dp(46),dp(48)));
        updateEpisodeButtons();
    }
    void updateEpisodeButtons(){
        if(previousEpisode==null)return;
        for(int direction:new int[]{-1,1}){
            ImageButton button=direction<0?previousEpisode:nextEpisode;
            boolean available=!loadingEpisode&&EpisodeOrder.neighbor(source.optJSONObject("plan"),direction)>=0;
            button.setEnabled(available);
            button.setFocusable(available);
            button.setAlpha(available?1f:.3f);
        }
    }
    JSONObject resolveEpisode(JSONObject plan,String preferred,int height,String nextKey,boolean offline)throws Exception {
        if(offline){
            var d=Offline.manager.getDownloadIndex().getDownload(nextKey);
            if(d==null||d.state!=androidx.media3.exoplayer.offline.Download.STATE_COMPLETED)
                throw new Exception("This episode is not downloaded.");
            return new JSONObject(new String(d.request.data,java.nio.charset.StandardCharsets.UTF_8)).getJSONObject("source");
        }
        try{return StreamPicker.pick(this,plan,preferred,height,false);}
        catch(Exception missing){
            if(height>0)try{return StreamPicker.pick(this,plan,preferred,0,false);}catch(Exception ignored){}
            return StreamPicker.pick(this,plan,null,0,false);
        }
    }
    void openEpisode(int direction,boolean automatic){
        if(loadingEpisode||player==null||isFinishing()||live)return;
        JSONObject plan=source.optJSONObject("plan");
        long target=EpisodeOrder.neighbor(plan,direction);
        if(target<0)return;
        int season=EpisodeOrder.season(target), episode=EpisodeOrder.episode(target);
        String nextKey=plan.optString("provider")+":"+plan.optString("base")+":"+season+":"+episode;
        String label="S"+season+" E"+episode;
        String preferred=source.optString("editionId",null);
        int quality=source.optBoolean("autoQuality",true)?0:source.optInt("pickedHeight");
        boolean offline=getIntent().getBooleanExtra("offline",false);
        int token=++episodeToken;
        ++changeToken;changing=false;loadingEpisode=true;
        gestures.removeCallbacks(lowerOnStall);
        updateEpisodeButtons();
        message("Loading "+label+"…");
        new Thread(()->{
            try {
                JSONObject nextPlan=new JSONObject(plan.toString()).put("season",season).put("episode",episode);
                JSONObject next=resolveEpisode(nextPlan,preferred,quality,nextKey,offline);
                next.put("plan",nextPlan);
                gestures.post(()->{
                    if(token!=episodeToken||player==null||isFinishing())return;
                    loadingEpisode=false;
                    if(automatic&&player.getPlaybackState()!=Player.STATE_ENDED){updateEpisodeButtons();return;}
                    watchClock(true);
                    var resume=getSharedPreferences("resume",0);
                    if(player.getPlaybackState()!=Player.STATE_ENDED)
                        resume.edit().putLong(key,player.getCurrentPosition()).apply();
                    gestures.removeCallbacks(startupTimeout);
                    gestures.removeCallbacks(lowerOnStall);
                    view.setPlayer(null);player.release();player=null;
                    source=next;key=nextKey;position=automatic?0:resume.getLong(key,0);
                    recorded=false;watchedMs=0;watchStart=-1;durationNotice=false;
                    selection=null;playWhenReady=true;
                    String name=nextPlan.optJSONObject("item").optString("title")+" · "+label;
                    getIntent().putExtra("key",key).putExtra("title",name).putExtra("source",next.toString());
                    if(offline)getIntent().putExtra("downloadId",key);
                    playerTitle.setText(name);
                    updateEpisodeButtons();
                    startFreshLink(false);
                });
            }catch(Exception failure){
                gestures.post(()->{
                    if(token!=episodeToken||player==null||isFinishing())return;
                    loadingEpisode=false;updateEpisodeButtons();
                    if(automatic&&player.getPlaybackState()!=Player.STATE_ENDED)return;
                    new FrostedDialog(this).setTitle("Could not open "+label)
                        .setMessage(offline?"Download this episode first.":"Try again or choose an episode from the series page.")
                        .setPositiveButton("Retry",(d,w)->openEpisode(direction,automatic))
                        .setNegativeButton("Close",null).show();
                });
            }
        },"episode-navigation").start();
    }
    TextView playerTitle;

    void focusPlaybackControl(){
        view.post(()->{if(!locked&&view.isControllerFullyVisible()){
            View play=view.findViewById(androidx.media3.ui.R.id.exo_play_pause);
            if(play!=null)play.requestFocus();
        }});
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    TextView control(String label,String description,Runnable action){TextView b=new TextView(this);b.setText(label);b.setTextSize(16);b.setTextColor(Color.WHITE);b.setGravity(Gravity.CENTER);b.setContentDescription(description);b.setOnClickListener(v->action.run());return b;}
    void immersive(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)immersive();}
    boolean hubStream, sequential, refreshed, compatibleDecoder; volatile boolean waitingForFrame;
    long originalResume;
    final Runnable startupTimeout = () -> {
        if (!waitingForFrame || player == null || !player.getPlayWhenReady() || isFinishing()) return;
        if (!sequential) {
            // Some MKV hosts ignore byte ranges, making a seek to the end index
            // read the entire movie before the first frame can be displayed.
            view.setPlayer(null);
            player.release();
            player = null;
            retryWithCompatibility();
        } else {
            refreshed = true;
            refreshHubLink();
        }
    };
    // Decoder choice and MKV index handling are independent. Always give
    // a fresh mirror a chance to expose its seek map before streaming linearly.
    void retryWithCompatibility() {
        if (!compatibleDecoder) {
            compatibleDecoder = true;
            Toast.makeText(this, "Trying a compatible video decoder…", Toast.LENGTH_SHORT).show();
            startPlayback(false);
        } else {
            Toast.makeText(this, "Retrying from the beginning…", Toast.LENGTH_SHORT).show();
            startPlayback(true);
        }
    }
    void startFreshLink(boolean alternate) {
        refreshed = alternate;
        compatibleDecoder = alternate;
        originalResume = position;
        startPlayback(false);
    }
    // Keep buffering while looking for another URL for this exact release.
    void refreshHubLink() {
        String releaseJson = source.optString("hubRelease",getIntent().getStringExtra("hubRelease"));
        if (releaseJson == null) return;
        int selected = source.optInt("hubMirror",getIntent().getIntExtra("hubMirror", 0));
        ExoPlayer session = player;
        String current = source.optString("url");
        new Thread(() -> {
            try {
                JSONObject release = new JSONObject(releaseJson);
                int count = release.getJSONArray("mirrors").length();
                for (int step=1; step<=count && step<=4; step++) {
                    if (session != player || !waitingForFrame) return;
                    try {
                        JSONObject next = (JSONObject)Engine.request(getApplicationContext(),
                            Engine.json("op","resolve","provider","fourkhdhub","release",release,
                                "mirror",(selected+step)%count,"download",false));
                        String url = next.optString("url");
                        if (url.isEmpty() || url.equals(current)) continue;
                        next.put("rangeVerified", HubPlayback.probe(next, false));
                        gestures.post(() -> {
                            if (session != player || !waitingForFrame || isFinishing() || session.isPlaying()) return;
                            view.setPlayer(null);
                            player.release();
                            player = null;
                            try{
                                for(String field:new String[]{"plan","heights","editionId","editionLabel","pickedHeight","autoQuality","hubRelease","subtitle"})
                                    if(source.has(field))next.put(field,source.opt(field));
                            }catch(JSONException ignored){}
                            source = next;
                            Toast.makeText(this,"Trying another 4KHDHub link…",Toast.LENGTH_SHORT).show();
                            startFreshLink(true);
                        });
                        return;
                    } catch (Exception unavailable) { /* Try the next mirror. */ }
                }
            } catch (JSONException ignored) { /* Keep playing the current source. */ }
        }, "hub-link-refresh").start();
    }
    void stopHubStartup(String message) {
        gestures.removeCallbacks(startupTimeout);
        waitingForFrame = false;
        player.stop();
        new FrostedDialog(this).setTitle("4KHDHub playback stopped")
            .setMessage(message).setPositiveButton("Retry", (dialog, which) -> {
                if (player == null) return;
                view.setPlayer(null);
                player.release();
                player = null;
                startFreshLink(false);
            }).setNegativeButton("Back", (dialog, which) -> finish())
            .setCancelable(false).show();
    }
    @Override protected void onStart(){
        super.onStart();
        if(pendingCaption!=null){
            try{source.put("subtitle",pendingCaption);}catch(JSONException ignored){}
            pendingCaption=null;
            if(selection!=null)selection=selection.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).build();
        }
        startFreshLink(false);
    }
    void startPlayback(boolean fallback){
        boolean offline=getIntent().getBooleanExtra("offline",false);
        hubStream = !offline && !live && key.startsWith("fourkhdhub:");

        sequential = fallback;
        waitingForFrame = hubStream;

        androidx.media3.extractor.ExtractorsFactory extractors = hubStream
            ? new HubExtractors(fallback) : new androidx.media3.extractor.DefaultExtractorsFactory();
        var renderers = new androidx.media3.exoplayer.DefaultRenderersFactory(this)
            .setEnableDecoderFallback(hubStream);
        if (hubStream && compatibleDecoder) {
            // Try an independent video decoder when no first frame arrived.
            renderers.setMediaCodecSelector((mime, secure, tunneling) -> {
                var codecs = new ArrayList<>(androidx.media3.exoplayer.mediacodec.MediaCodecSelector.DEFAULT
                    .getDecoderInfos(mime, secure, tunneling));
                if (MimeTypes.isVideo(mime)) codecs.sort(Comparator.comparing(codec -> !codec.softwareOnly));
                return codecs;
            });
        }
        player = new ExoPlayer.Builder(this, renderers)
            .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000)
            .setHandleAudioBecomingNoisy(true)
            .setMediaSourceFactory(new DefaultMediaSourceFactory(
                Offline.playbackFactory(source, offline), extractors)).build();
        ExoPlayer session = player;
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);
        view.setPlayer(player);player.setPlaybackSpeed(speed);player.setRepeatMode(repeat);
        if(selection==null)player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .setPreferredAudioLanguages("hi","en").setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build());
        int height=source.optInt("max_height",0);if(selection!=null)player.setTrackSelectionParameters(selection);else if(height>0)player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setMaxVideoSize(Integer.MAX_VALUE,height).build());
        MediaItem item=Offline.item(source,getIntent().getStringExtra("title"));String downloadId=getIntent().getStringExtra("downloadId");
        if(downloadId!=null && Engine.str(source,"subtitle").isEmpty())try{androidx.media3.exoplayer.offline.Download d=Offline.manager.getDownloadIndex().getDownload(downloadId);if(d!=null)item=d.request.toMediaItem();}catch(Exception ignored){}
        player.addListener(new Player.Listener(){
            @Override public void onIsPlayingChanged(boolean playing){if(session==player)watchClock(!playing);}
            @Override public void onRenderedFirstFrame() {
                if (session != player) return;
                waitingForFrame = false;
                gestures.removeCallbacks(startupTimeout);
            }
            @Override public void onTracksChanged(Tracks tracks) {
                if (session != player || !waitingForFrame || !tracks.containsType(C.TRACK_TYPE_VIDEO)
                        || tracks.isTypeSupported(C.TRACK_TYPE_VIDEO, true)) return;
                stopHubStartup("This device cannot decode the video track. Choose an H.264 / AVC version or a lower resolution.");
            }
            @Override public void onPlaybackStateChanged(int state){
                if(player!=session)return;
                gestures.removeCallbacks(lowerOnStall);
                if(state==Player.STATE_READY)checkEpisodeLength();
                if(state==Player.STATE_BUFFERING && onlineChoice() && source.optBoolean("autoQuality"))
                    gestures.postDelayed(lowerOnStall,9000);
                if(live&&state==Player.STATE_READY)liveRetries=0;if(state==Player.STATE_ENDED){position=0;getSharedPreferences("resume",0).edit().remove(key).apply();if(repeat!=Player.REPEAT_MODE_ONE)openEpisode(1,true);}}
            @Override public void onPlayerError(PlaybackException e){if(isFinishing()||session!=player)return;gestures.removeCallbacks(startupTimeout);if(waitingForFrame){stopHubStartup(e.getErrorCodeName()+"\nTry another server or an H.264 / AVC version.");return;}if(live&&liveRetries<3){gestures.removeCallbacks(reconnectLive);gestures.postDelayed(reconnectLive,2000L<<liveRetries++);Toast.makeText(PlayerActivity.this,"Live connection interrupted · reconnecting…",Toast.LENGTH_SHORT).show();return;}new FrostedDialog(PlayerActivity.this).setTitle(live?"Channel unavailable":"Playback unavailable").setMessage(live?"This feed may be offline, restricted to another region, or require its provider app. Refresh the playlist or choose another channel.":e.getErrorCodeName()+"\nTry another server or quality from the title page.").setPositiveButton("Retry",(d,w)->{if(player!=null){liveRetries=0;if(live)player.seekToDefaultPosition();player.prepare();player.play();}}).setNegativeButton("Back",(d,w)->finish()).show();}
        });player.setMediaItem(item);if(live)player.seekToDefaultPosition();else if(!fallback && position>0)player.seekTo(position);
        player.prepare();
        player.setPlayWhenReady(playWhenReady);
        if (hubStream && (!fallback || !refreshed)) gestures.postDelayed(startupTimeout, fallback ? 20000 : 12000);
    }
    long watchedMs, watchStart=-1;
    boolean recorded;
    int changeToken;
    final Runnable recordWatch=()->watchClock(false);
    void watchClock(boolean stop){
        gestures.removeCallbacks(recordWatch);
        long now=android.os.SystemClock.elapsedRealtime();
        if(watchStart>=0)watchedMs+=now-watchStart;
        watchStart=-1;
        JSONObject plan=source.optJSONObject("plan");
        if(plan==null||recorded||live)return;
        if(watchedMs>60000){
            WatchLibrary.store(this,plan.optJSONObject("item"),true,plan.optInt("season"),plan.optInt("episode"));
            recorded=true;
        } else if(!stop&&player!=null&&player.isPlaying()){
            watchStart=now;gestures.postDelayed(recordWatch,60001-watchedMs);
        }
    }
    void message(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    void switchSource(JSONObject next,boolean subtitle){
        if(player==null)return;
        watchClock(true);
        position=player.getCurrentPosition();playWhenReady=player.getPlayWhenReady();
        selection=player.getTrackSelectionParameters().buildUpon().clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,!subtitle).build();
        gestures.removeCallbacks(startupTimeout);
        view.setPlayer(null);player.release();player=null;
        source=next;getIntent().putExtra("source",next.toString());startFreshLink(false);
    }
    boolean changing, durationNotice;
    void checkEpisodeLength(){
        if(durationNotice||!onlineChoice()||player==null||player.getDuration()!=900000L)return;
        JSONObject plan=source.optJSONObject("plan");
        if(plan.optInt("episode")>0 && "moviebox".equals(plan.optString("provider"))){
            durationNotice=true;
            message("This file is 15 minutes long. Other audio or quality options may be longer.");
        }
    }
    final Runnable lowerOnStall=()->{
        if(player==null||!onlineChoice()||loadingEpisode||changing||!source.optBoolean("autoQuality")
            ||!player.getPlayWhenReady()||player.getPlaybackState()!=Player.STATE_BUFFERING)return;
        JSONArray choices=source.optJSONArray("heights");
        if(choices==null)return;
        for(int i=0;i<choices.length();i++){
            int h=choices.optInt(i);
            if(h>0&&h<source.optInt("pickedHeight")){
                changeStream(source.optString("editionId"),h,true);
                break;
            }
        }
    };
    void changeStream(String edition,int height){changeStream(edition,height,false);}
    void changeStream(String edition,int height,boolean adaptive){
        JSONObject plan=source.optJSONObject("plan");
        if(plan==null||player==null||loadingEpisode)return;
        changing=true;
        int token=++changeToken;
        message("Checking servers…");
        new Thread(()->{
            try{
                JSONObject next=StreamPicker.pick(this,plan,edition,height,false);
                next.put("plan",plan);if(adaptive)next.put("autoQuality",true);
                gestures.post(()->{
                    if(token!=changeToken||player==null||isFinishing())return;
                    changing=false;
                    if(adaptive&&player.getPlaybackState()!=Player.STATE_BUFFERING)return;
                    String sub=Engine.str(source,"subtitle");
                    boolean enabled=!player.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT);
                    try{if(!sub.isEmpty())next.put("subtitle",sub);}catch(JSONException ignored){}
                    switchSource(next,enabled);
                    message(next.optString("editionLabel")+" · "+qualityLabel());
                });
            }catch(Exception e){gestures.post(()->{if(token==changeToken){changing=false;message("This option is unavailable. Keeping current stream.");}});}
        },"select-stream").start();
    }
    String qualityLabel(){
        int h=source.optInt("pickedHeight");
        String value=h>0?h+"p":"Source";
        return source.optBoolean("autoQuality")?"Auto · "+value:value;
    }
    boolean onlineChoice(){return !getIntent().getBooleanExtra("offline",false)&&source.optJSONObject("plan")!=null;}
    void qualities(){
        if(!onlineChoice()){message("This video uses the available file quality.");return;}
        JSONArray heights=source.optJSONArray("heights");
        List<String> labels=new ArrayList<>();labels.add("Auto · Based on connection");
        if(heights!=null)for(int i=0;i<heights.length();i++)labels.add(heights.optInt(i)+"p");
        new FrostedDialog(this).setTitle("Quality · "+qualityLabel()).setItems(labels.toArray(new String[0]),
            (d,n)->changeStream(source.optString("editionId"),n==0?0:heights.optInt(n-1))).show();
    }
    void audioOptions(){
        if(!onlineChoice()){chooseTrack(C.TRACK_TYPE_AUDIO);return;}
        var choices=StreamPicker.editions(source.optJSONObject("plan"));
        if(choices.size()<2){chooseTrack(C.TRACK_TYPE_AUDIO);return;}
        List<String> labels=new ArrayList<>();
        for(JSONObject d:choices)labels.add((d.optString("subject_id").equals(source.optString("editionId"))?"✓  ":"")+d.optString("label"));
        labels.add("Audio tracks in this file");
        new FrostedDialog(this).setTitle("Audio").setItems(labels.toArray(new String[0]),(d,n)->{
            if(n==choices.size())chooseTrack(C.TRACK_TYPE_AUDIO);
            else if(!source.optString("editionId").equals(choices.get(n).optString("subject_id")))changeStream(choices.get(n).optString("subject_id"),0);
        }).show();
    }
    void subtitleOptions(){
        if(player==null)return;
        boolean moviebox=onlineChoice()&&"moviebox".equals(source.optJSONObject("plan").optString("provider"));
        List<String> options=new ArrayList<>(Arrays.asList("Off","Tracks in this video"));
        if(moviebox)options.add("Find subtitles online");
        if(!live)options.add("Open subtitle file");
        new FrostedDialog(this).setTitle("Subtitles").setItems(options.toArray(new String[0]),(d,n)->{
            if(player==null)return;
            if(n==0)player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build());
            else if(n==1)chooseTrack(C.TRACK_TYPE_TEXT);
            else if(n==2&&moviebox)onlineCaptions();
            else try{
                startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                    .setType("*/*").addCategory(android.content.Intent.CATEGORY_OPENABLE),801);
            }catch(android.content.ActivityNotFoundException e){message("No file picker available.");}
        }).show();
    }
    void onlineCaptions(){
        JSONObject current=source, plan=current.optJSONObject("plan");
        message("Looking for subtitles…");
        new Thread(()->{
            try{
                JSONArray subs=(JSONArray)Engine.request(this,Engine.json("op","captions","provider","moviebox",
                    "id",current.optString("editionId"),"resource_id",current.optString("resource_id"),
                    "season",plan.optInt("season"),"episode",plan.optInt("episode")));
                String[] names=new String[subs.length()];
                for(int i=0;i<names.length;i++)names[i]=subs.getJSONObject(i).getString("name");
                gestures.post(()->{
                    if(current!=source||player==null||isFinishing())return;
                    if(names.length==0){message("No online subtitles found.");return;}
                    new FrostedDialog(this).setTitle("Choose subtitles").setItems(names,(d,n)->
                        addCaption(subs.optJSONObject(n).optString("url"))).show();
                });
            }catch(Exception e){gestures.post(()->message("No online subtitles found."));}
        },"load-captions").start();
    }
    String pendingCaption;
    @Override protected void onActivityResult(int request,int result,android.content.Intent data){
        super.onActivityResult(request,result,data);
        if(request==801&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            String uri=data.getData().toString();
            if(player==null)pendingCaption=uri;else addCaption(uri);
        }
    }
    void addCaption(String uri){
        if(uri.isEmpty())return;
        try {switchSource(new JSONObject(source.toString()).put("subtitle",uri),true);}
        catch(JSONException e){message("Cannot open this subtitle.");}
    }
    void openVlc(){
        try {startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(android.net.Uri.parse(source.optString("url")),"video/*")
            .setPackage("org.videolan.vlc").putExtra("title",getIntent().getStringExtra("title")));}
        catch(android.content.ActivityNotFoundException missing){message("Install VLC for Android to use this option.");}
    }
    void settings(){if(player==null)return;String[] options={"Playback speed · "+speed+"×","Audio track","Subtitles","Subtitle size","Video size / aspect ratio","Screen rotation","Lock controls","Picture-in-picture",repeat==Player.REPEAT_MODE_ONE?"Repeat · On":"Repeat · Off","Gesture guide","Quality · "+qualityLabel(),"Play in VLC"};new FrostedDialog(this).setTitle("Player controls").setItems(Arrays.copyOf(options,onlineChoice()?12:10),(d,n)->{switch(n){case 0->chooseSpeed();case 1->audioOptions();case 2->subtitleOptions();case 10->qualities();case 11->openVlc();case 3->chooseSubtitleSize();case 4->chooseFit();case 5->chooseOrientation();case 6->setLocked(true);case 7->miniPlayer();case 8->{repeat=repeat==Player.REPEAT_MODE_ONE?Player.REPEAT_MODE_OFF:Player.REPEAT_MODE_ONE;player.setRepeatMode(repeat);}case 9->new FrostedDialog(this).setTitle("Playback gestures").setMessage("Slide horizontally to preview a position; release to seek. Slide right to go forward or left to go back.\n\nTap the left/right side twice for 10 seconds, three times for 20, four times for 30, and keep tapping for more.\n\nSwipe up/down in the leftmost quarter for brightness or the rightmost quarter for volume. The middle half ignores vertical swipes.\n\nTap once to show controls. Lock also freezes rotation; tap Unlock or press Back to unlock.").setPositiveButton("Got it",null).show();}}).show();}
    void chooseSpeed(){if(player==null)return;float[] speeds={.25f,.5f,.75f,1f,1.25f,1.5f,1.75f,2f};String[] labels=new String[speeds.length];int selected=3;for(int i=0;i<speeds.length;i++){labels[i]=speeds[i]+"×";if(speeds[i]==speed)selected=i;}new FrostedDialog(this).setTitle("Playback speed").setSingleChoiceItems(labels,selected,(d,n)->{speed=speeds[n];if(player!=null)player.setPlaybackSpeed(speed);getSharedPreferences("player",0).edit().putFloat("speed",speed).apply();d.dismiss();}).show();}
    void chooseFit(){String[] labels={"Fit · black bars, no cropping","Fill · stretch to screen","Zoom · crop to fill"};int[] modes={AspectRatioFrameLayout.RESIZE_MODE_FIT,AspectRatioFrameLayout.RESIZE_MODE_FILL,AspectRatioFrameLayout.RESIZE_MODE_ZOOM};int selected=fit==modes[1]?1:fit==modes[2]?2:0;new FrostedDialog(this).setTitle("Video size").setSingleChoiceItems(labels,selected,(d,n)->{fit=modes[n];view.setResizeMode(fit);getSharedPreferences("player",0).edit().putInt("fit",fit).apply();d.dismiss();}).show();}
    void chooseSubtitleSize(){String[] labels={"Small","Medium","Large"};float[] sizes={.04f,.0533f,.07f};int selected=subtitleSize==sizes[0]?0:subtitleSize==sizes[2]?2:1;new FrostedDialog(this).setTitle("Subtitle size").setSingleChoiceItems(labels,selected,(d,n)->{subtitleSize=sizes[n];if(view.getSubtitleView()!=null)view.getSubtitleView().setFractionalTextSize(subtitleSize);getSharedPreferences("player",0).edit().putFloat("subtitleSize",subtitleSize).apply();d.dismiss();}).show();}
    void chooseTrack(int type){if(player==null)return;List<String> labels=new ArrayList<>();List<TrackSelectionOverride> overrides=new ArrayList<>();labels.add(type==C.TRACK_TYPE_TEXT?"Off":"Automatic");overrides.add(null);int selected=0;
        for(Tracks.Group group:player.getCurrentTracks().getGroups()){if(group.getType()!=type)continue;for(int i=0;i<group.length;i++){if(!group.isTrackSupported(i))continue;Format format=group.getTrackFormat(i);String language=format.language==null?"":Locale.forLanguageTag(format.language).getDisplayLanguage();String label=format.label!=null?format.label:!language.isEmpty()?language:(type==C.TRACK_TYPE_AUDIO?"Audio":"Subtitle")+" "+labels.size();if(type==C.TRACK_TYPE_AUDIO&&format.channelCount>0)label+=" · "+format.channelCount+" ch";labels.add(label);overrides.add(new TrackSelectionOverride(group.getMediaTrackGroup(),i));if(group.isTrackSelected(i))selected=labels.size()-1;}}
        if(labels.size()==1){Toast.makeText(this,type==C.TRACK_TYPE_AUDIO?"No selectable audio tracks yet":"This stream has no available subtitle tracks",Toast.LENGTH_LONG).show();return;}
        new FrostedDialog(this).setTitle(type==C.TRACK_TYPE_AUDIO?"Audio track":"Subtitles").setSingleChoiceItems(labels.toArray(new String[0]),selected,(d,n)->{if(player!=null){TrackSelectionParameters.Builder b=player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,type==C.TRACK_TYPE_TEXT&&n==0);if(overrides.get(n)!=null)b.setOverrideForType(overrides.get(n));player.setTrackSelectionParameters(b.build());}d.dismiss();}).show();
    }
    void chooseOrientation(){if(TvSupport.enabled(this)){Toast.makeText(this,"TV playback stays in landscape",Toast.LENGTH_SHORT).show();return;}String[] labels={"Auto · follow phone rotation","Portrait","Landscape"};int[] modes={ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR,ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE};int selected=orientation==modes[1]?1:orientation==modes[2]?2:0;new FrostedDialog(this).setTitle("Screen rotation").setSingleChoiceItems(labels,selected,(d,n)->{setOrientationMode(modes[n]);d.dismiss();}).show();}
    void setOrientationMode(int mode){orientation=mode;getSharedPreferences("player",0).edit().putInt("orientation",mode).apply();if(!locked)setRequestedOrientation(mode);}
    void setLocked(boolean value){gestures.removeCallbacks(singleTap);tapSeek.reset();locked=value;setRequestedOrientation(value?ActivityInfo.SCREEN_ORIENTATION_LOCKED:orientation);unlock.setVisibility(value?View.VISIBLE:View.GONE);view.setUseController(!value);toolbar.setVisibility(value?View.GONE:View.VISIBLE);if(!value)view.showController();}
    void miniPlayer(){if(!getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)){Toast.makeText(this,"Picture-in-picture is not supported on this device",Toast.LENGTH_LONG).show();return;}VideoSize video=player==null?VideoSize.UNKNOWN:player.getVideoSize();int w=video.width>0?video.width:16,h=video.height>0?video.height:9;double ratio=(double)w/h;if(ratio<.42||ratio>2.39){w=16;h=9;}try{if(!enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(new Rational(w,h)).build()))Toast.makeText(this,"Enable picture-in-picture for cubox & chill in Android settings",Toast.LENGTH_LONG).show();}catch(IllegalStateException|IllegalArgumentException e){Toast.makeText(this,"Picture-in-picture is unavailable right now",Toast.LENGTH_LONG).show();}}
    @Override public void onPictureInPictureModeChanged(boolean pip,Configuration config){super.onPictureInPictureModeChanged(pip,config);view.setUseController(!pip&&!locked);toolbar.setVisibility(pip||locked?View.GONE:View.VISIBLE);unlock.setVisibility(!pip&&locked?View.VISIBLE:View.GONE);}
    float brightness(){float b=getWindow().getAttributes().screenBrightness;if(b>=0)return b;try{return android.provider.Settings.System.getInt(getContentResolver(),android.provider.Settings.System.SCREEN_BRIGHTNESS)/255f;}catch(Exception e){return .5f;}}
    void setBrightness(float value){WindowManager.LayoutParams p=getWindow().getAttributes();float previous=p.screenBrightness;p.screenBrightness=Math.max(.02f,Math.min(1f,value));if(Math.abs(previous-p.screenBrightness)>=.005f)getWindow().setAttributes(p);showGesture("☀\n"+Math.round(p.screenBrightness*100)+"%",0);}
    void setVolume(int value){int max=audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);value=Math.max(0,Math.min(max,value));try{if(audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)!=value)audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC,value,0);}catch(SecurityException ignored){}showGesture("Volume\n"+Math.round(100f*audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)/Math.max(1,max))+"%",0);}
    void showGesture(String label,int side){gestures.removeCallbacks(hideGesture);gestureHud.animate().cancel();FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)gestureHud.getLayoutParams();int gravity=Gravity.CENTER_VERTICAL|(side<0?Gravity.LEFT:side>0?Gravity.RIGHT:Gravity.CENTER_HORIZONTAL);if(p.gravity!=gravity||p.leftMargin!=dp(24)){p.gravity=gravity;p.setMargins(dp(24),0,dp(24),0);gestureHud.setLayoutParams(p);}if(!label.contentEquals(gestureHud.getText()))gestureHud.setText(label);gestureHud.setVisibility(View.VISIBLE);gestureHud.setAlpha(1f);if(!moved){gestureHud.setScaleX(.88f);gestureHud.setScaleY(.88f);gestureHud.animate().scaleX(1f).scaleY(1f).setDuration(160).start();}else{gestureHud.setScaleX(1f);gestureHud.setScaleY(1f);}gestures.postDelayed(hideGesture,750);}
    void tapVideo(boolean forward,long time){gestures.removeCallbacks(singleTap);int seconds=tapSeek.tap(forward,time);if(seconds==0){gestures.postDelayed(singleTap,TapSeek.WINDOW_MS);return;}if(player!=null&&player.isCurrentMediaItemSeekable()){if(forward)player.seekForward();else player.seekBack();view.hideController();showGesture((forward?"❯❯":"❮❮")+"\n"+(forward?"+":"−")+seconds+" seconds",forward?1:-1);}else if(hubStream)showGesture("Seeking unavailable",0);}
    void installGestures(){view.setClickable(true);view.setOnTouchListener((v,e)->{
        if(locked)return true;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN->{downX=e.getX();downY=e.getY();startingBrightness=brightness();startingVolume=audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);moved=false;swiping=false;startingSeekPosition=player==null?0:player.getCurrentPosition();seekTarget=startingSeekPosition;canSwipeSeek=player!=null&&player.isCurrentMediaItemSeekable();return true;}
            case MotionEvent.ACTION_MOVE->{float dx=e.getX()-downX,dy=downY-e.getY();if(!moved&&Math.max(Math.abs(dx),Math.abs(dy))>dp(12)){moved=true;swiping=Math.abs(dy)>Math.abs(dx);gestures.removeCallbacks(singleTap);tapSeek.reset();}if(swiping){float change=dy/Math.max(1,view.getHeight()*.65f);int zone=VerticalGestureZone.at(downX,view.getWidth());if(zone<0)setBrightness(startingBrightness+change);else if(zone>0)setVolume(startingVolume+Math.round(change*audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)));}else if(moved){if(canSwipeSeek&&player!=null){seekTarget=SwipeSeek.target(startingSeekPosition,player.getDuration(),dx,view.getWidth());long delta=(seekTarget-startingSeekPosition)/1000;showGesture((delta>=0?"+":"")+delta+" seconds\n"+String.format(java.util.Locale.ROOT,"%d:%02d",seekTarget/60000,(seekTarget/1000)%60),0);gestureHud.animate().cancel();gestureHud.setScaleX(1f);gestureHud.setScaleY(1f);}else showGesture("Seeking unavailable",0);}return true;}
            case MotionEvent.ACTION_UP->{if(moved&&!swiping&&canSwipeSeek&&player!=null&&seekTarget!=startingSeekPosition){player.seekTo(seekTarget);view.hideController();}if(!moved&&e.getEventTime()-e.getDownTime()<500)tapVideo(e.getX()>view.getWidth()/2f,e.getEventTime());return true;}
            case MotionEvent.ACTION_CANCEL->{gestures.removeCallbacks(singleTap);tapSeek.reset();return true;}
            default->{return true;}
        }
    });}
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(event.getAction()==KeyEvent.ACTION_UP&&event.getKeyCode()==transportKey){transportKey=-1;return true;}
        if(TvSupport.enabled(this)&&remoteConfirm.dispatch(event,getCurrentFocus()))return true;
        if(TvSupport.enabled(this)&&player!=null&&!locked&&event.getAction()==KeyEvent.ACTION_DOWN){
            int key=event.getKeyCode();
            if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||(TvSupport.confirmKey(key)&&!view.isControllerFullyVisible())){transportKey=key;if(event.getRepeatCount()==0){if(player.isPlaying())player.pause();else player.play();}return true;}
            if(key==KeyEvent.KEYCODE_MEDIA_PLAY){player.play();return true;}
            if(key==KeyEvent.KEYCODE_MEDIA_PAUSE){player.pause();return true;}
            if(key==KeyEvent.KEYCODE_MENU){settings();return true;}
            if(!view.isControllerFullyVisible()){
                if(hubStream && (key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT) && !player.isCurrentMediaItemSeekable()){showGesture("Seeking unavailable",0);return true;}
                if(key==KeyEvent.KEYCODE_DPAD_LEFT){player.seekBack();showGesture("−10 seconds",-1);return true;}
                if(key==KeyEvent.KEYCODE_DPAD_RIGHT){player.seekForward();showGesture("+10 seconds",1);return true;}
                if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){view.showController();focusPlaybackControl();return true;}
            }
        }
        return super.dispatchKeyEvent(event);
    }
    @Override protected void onDestroy(){gestures.removeCallbacksAndMessages(null);super.onDestroy();}
    @Override public void onBackPressed(){if(locked)setLocked(false);else if(TvSupport.enabled(this)&&view.isControllerFullyVisible())view.hideController();else super.onBackPressed();}
    @Override protected void onStop(){episodeToken++;loadingEpisode=false;updateEpisodeButtons();changeToken++;changing=false;gestures.removeCallbacks(lowerOnStall);watchClock(true);gestures.removeCallbacks(startupTimeout);gestures.removeCallbacks(reconnectLive);if(player!=null){position=(waitingForFrame || player.getPlaybackState()==Player.STATE_IDLE)?originalResume:player.getPlaybackState()==Player.STATE_ENDED?0:player.getCurrentPosition();playWhenReady=player.getPlayWhenReady();selection=player.getTrackSelectionParameters();if(!live)getSharedPreferences("resume",0).edit().putLong(key,position).apply();view.setPlayer(null);player.release();player=null;}super.onStop();}
    @Override protected void onSaveInstanceState(Bundle b){b.putLong("position",waitingForFrame?originalResume:player==null?position:player.getCurrentPosition());b.putBoolean("playing",player==null?playWhenReady:player.getPlayWhenReady());b.putBoolean("locked",locked);super.onSaveInstanceState(b);}
}
