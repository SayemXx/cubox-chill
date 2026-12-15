package app.moviebox.mobile;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import androidx.media3.exoplayer.offline.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class MainActivity extends Activity {
    final int BG=Color.rgb(8,8,8),CARD=Color.rgb(25,25,25),INK=Color.WHITE,MUTED=Color.rgb(184,184,194),ACCENT=Color.rgb(229,9,20);
    final String[] providerNames={"MovieBox","4KHDHub","Dramachi","CircleFTP · BDIX","DhakaFlix · BDIX"};
    final String[] providerIds={"moviebox","fourkhdhub","dramachi","bdix_circleftp","bdix_dhakaflix"};
    final ExecutorService io=Executors.newFixedThreadPool(4);
    final ExecutorService detailsIo=Executors.newSingleThreadExecutor();
    Future<?> detailFuture;Runnable detailTimeout;int detailRequest;String pendingDetail="";
    final Handler main=new Handler(Looper.getMainLooper());
    final RemoteConfirm remoteConfirm=new RemoteConfirm(); boolean tvUi; LiveTv liveTv;
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(remoteConfirm.dispatch(event,getCurrentFocus()))return true;
        return super.dispatchKeyEvent(event);
    }
    LinearLayout root,body,nav; String screen="browse",provider="moviebox",query="",filter="all"; int page=1,generation=0; JSONObject detail; JSONArray catalog=new JSONArray();
    EditText search; TextView status; LinearLayout results; ProgressBar progress; CatalogStore catalogStore;
    final Runnable refreshDownloads=new Runnable(){public void run(){if(screen.equals("downloads")){renderDownloads();main.postDelayed(this,1500);}}};
    @Override public void onCreate(Bundle state){super.onCreate(state);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        catalogStore=new CatalogStore(getFilesDir());
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},4);
        if(state!=null){provider=state.getString("provider","moviebox");query=state.getString("query","");}
        if(getIntent().getBooleanExtra("live",false))showLive();else if(getIntent().getBooleanExtra("downloads",false))showDownloads();else showBrowse();
        checkInBackground();
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putString("provider",provider);out.putString("query",query);super.onSaveInstanceState(out);}
    @Override protected void onDestroy(){cancelDetails();detailsIo.shutdownNow();generation++;main.removeCallbacks(refreshDownloads);io.shutdownNow();super.onDestroy();}
    @Override public void onBackPressed(){if(!pendingDetail.isEmpty()){cancelDetails();if(progress!=null)progress.setVisibility(View.GONE);if(status!=null)status.setText("Title loading canceled. Choose a title to try again.");return;}if(!screen.equals("browse"))showBrowse();else super.onBackPressed();}
    int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(TvSupport.enabled(this)?Math.max(16,size):size);t.setTextColor(color);t.setPadding(0,dp(5),0,dp(5));return t;}
    TextView heading(String value,int size){TextView t=text(value,size,INK);t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    Button button(String value,Runnable action){Button b=new Button(this);b.setText(value);b.setAllCaps(false);b.setTextSize(14);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setTextColor(INK);b.setBackground(GlassTheme.primary(this,24));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(48));p.setMargins(0,dp(7),0,dp(7));b.setLayoutParams(p);b.setOnClickListener(v->action.run());return b;}
    Button secondary(String value,Runnable action){Button b=button(value,action);b.setBackground(GlassTheme.action(this,12));return b;}
    int tvWidth(){return getResources().getConfiguration().screenWidthDp;}
    int tvHeight(){return getResources().getConfiguration().screenHeightDp;}
    void tvShell(String tab){cancelDetails();tvUi=true;
        screen=tab;generation++;main.removeCallbacks(refreshDownloads);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.HORIZONTAL);root.setBackground(GlassTheme.backdrop());setContentView(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(()->TvSupport.focus(root));
        int iconSize=TvLayout.icon(tvWidth(),tvHeight());int sidebar=iconSize+62;
        nav=column();nav.setGravity(Gravity.CENTER_HORIZONTAL);nav.setPadding(dp(10),dp(24),dp(10),dp(20));nav.setBackground(GlassTheme.panel(this,34));ScrollView sideScroll=new ScrollView(this);sideScroll.setFillViewport(true);sideScroll.setVerticalScrollBarEnabled(false);sideScroll.addView(nav);root.addView(sideScroll,new LinearLayout.LayoutParams(dp(sidebar),-1));
        TextView logo=heading("C",32);GlassTheme.brand(logo);logo.setGravity(Gravity.CENTER);nav.addView(logo,new LinearLayout.LayoutParams(-1,dp(60)));
        String[] labels={"Home","Live TV","Downloads","Updates","About"};String[] keys={"browse","live","downloads","updates","about"};int[] icons={R.drawable.ic_home,R.drawable.ic_live_tv,R.drawable.ic_download,R.drawable.ic_updates,R.drawable.ic_profile};
        for(int i=0;i<labels.length;i++){
            final int index=i;boolean active=tab.equals(keys[i])||(i==0&&tab.equals("detail"));TextView item=text(labels[i],12,active?INK:MUTED);item.setTextSize(12*TvLayout.scale(tvWidth(),tvHeight()));item.setGravity(Gravity.CENTER);item.setBackground(active?GlassTheme.accent(this,22):GlassTheme.panel(this,22));item.setPadding(dp(4),dp(8),dp(4),dp(8));
            android.graphics.drawable.Drawable icon=getDrawable(icons[i]).mutate();icon.setTint(active?ACCENT:INK);icon.setBounds(0,0,dp(iconSize),dp(iconSize));item.setCompoundDrawables(null,icon,null,null);item.setCompoundDrawablePadding(dp(6));item.setOnClickListener(v->{if(index==0)showBrowse();else if(index==1)showLive();else if(index==2)showDownloads();else if(index==3)showUpdates();else showAbout();});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(iconSize+48));lp.setMargins(0,dp(6),0,dp(6));nav.addView(item,lp);
        }
        LinearLayout page=column();root.addView(page,new LinearLayout.LayoutParams(0,-1,1));TextView title=heading("Cubox & Chill",22);GlassTheme.brand(title);title.setPadding(dp(28),dp(12),0,dp(12));title.setIncludeFontPadding(false);page.addView(title);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);body=column();body.setPadding(dp(28),dp(8),dp(28),dp(28));scroll.addView(body);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    }
    void shell(String tab){cancelDetails();if(TvSupport.enabled(this)){tvShell(tab);return;}screen=tab;generation++;main.removeCallbacks(refreshDownloads);root=column();root.setBackground(GlassTheme.backdrop());setContentView(root);if(TvSupport.enabled(this))root.getViewTreeObserver().addOnGlobalLayoutListener(()->TvSupport.focus(root));
        root.setOnApplyWindowInsetsListener((v,insets)->{root.setPadding(0,insets.getSystemWindowInsetTop(),0,insets.getSystemWindowInsetBottom());return insets.consumeSystemWindowInsets();});
        LinearLayout brand=new LinearLayout(this);brand.setPadding(dp(20),dp(4),dp(20),dp(4));brand.setGravity(Gravity.CENTER_VERTICAL);brand.setBackground(GlassTheme.panel(this,0));
        TextView logo=heading("Cubox & Chill",24);GlassTheme.brand(logo);logo.setLetterSpacing(-.05f);logo.setGravity(Gravity.CENTER_VERTICAL);logo.setIncludeFontPadding(false);logo.setPadding(0,0,0,0);brand.addView(logo,new LinearLayout.LayoutParams(0,dp(52),1));
        TextView badge=text("S",15,INK);badge.setTypeface(Typeface.DEFAULT,Typeface.BOLD);badge.setGravity(Gravity.CENTER);badge.setBackground(GlassTheme.action(this,12));badge.setContentDescription("About cubox & chill, developed by Sayem");badge.setOnClickListener(v->showAbout());brand.addView(badge,new LinearLayout.LayoutParams(dp(32),dp(32)));root.addView(brand);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);body=column();body.setPadding(dp(20),dp(8),dp(20),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        nav=new LinearLayout(this);nav.setPadding(dp(8),dp(8),dp(8),dp(8));nav.setBackground(GlassTheme.panel(this,34));String[] labels={"Home","Live TV","Downloads","Updates","About"};String[] keys={"browse","live","downloads","updates","about"};int[] icons={R.drawable.ic_home,R.drawable.ic_live_tv,R.drawable.ic_download,R.drawable.ic_updates,R.drawable.ic_profile};
        for(int i=0;i<labels.length;i++){final int index=i;boolean active=tab.equals(keys[i])||(tab.equals("detail")&&i==0);TextView n=text(labels[i],10,active?INK:MUTED);n.setTypeface(Typeface.DEFAULT,active?Typeface.BOLD:Typeface.NORMAL);if(active)n.setBackground(GlassTheme.accent(this,28));n.setGravity(Gravity.CENTER);n.setIncludeFontPadding(false);n.setPadding(0,dp(4),0,dp(4));android.graphics.drawable.Drawable icon=getDrawable(icons[i]).mutate();icon.setTint(active?ACCENT:0xffb8b8c2);icon.setBounds(0,0,dp(21),dp(21));n.setCompoundDrawables(null,icon,null,null);n.setCompoundDrawablePadding(dp(5));n.setOnClickListener(v->{if(index==0)showBrowse();else if(index==1)showLive();else if(index==2)showDownloads();else if(index==3)showUpdates();else showAbout();});nav.addView(n,new LinearLayout.LayoutParams(0,dp(54),1));}LinearLayout.LayoutParams navParams=new LinearLayout.LayoutParams(-1,-2);navParams.setMargins(dp(12),dp(4),dp(12),dp(8));root.addView(nav,navParams);
    }
    LinearLayout card(){LinearLayout c=column();c.setPadding(dp(16),dp(14),dp(16),dp(14));c.setBackground(GlassTheme.panel(this,18));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(6),0,dp(10));c.setLayoutParams(p);return c;}
    TextView eyebrow(String value){TextView t=text(value,10,MUTED);t.setLetterSpacing(.16f);return t;}
    TextView chip(String label,boolean selected,Runnable action){TextView t=text(label,12,selected?INK:MUTED);t.setGravity(Gravity.CENTER);t.setPadding(dp(15),dp(10),dp(15),dp(10));GradientDrawable bg=selected?GlassTheme.accent(this,20):GlassTheme.panel(this,20);bg.setStroke(dp(1),selected?0xfff24c59:0x38ffffff);t.setBackground(bg);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(40));lp.setMargins(0,0,dp(8),0);t.setLayoutParams(lp);t.setOnClickListener(v->action.run());return t;}
    ImageView artwork(JSONObject item){ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setContentDescription(item.optString("title")+" poster");Posters.load(image,Engine.str(item,"poster_url"));return image;}
    FrameLayout hero(JSONObject item,boolean detailPage){
        FrameLayout frame=new FrameLayout(this);frame.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff451016,0xff1b1116,0xff111111}));((GradientDrawable)frame.getBackground()).setCornerRadius(dp(22));frame.setClipToOutline(true);
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,dp(TvSupport.enabled(this)?TvLayout.hero(tvWidth(),tvHeight()):item==null?230:detailPage?410:350));size.setMargins(0,dp(12),0,dp(18));frame.setLayoutParams(size);
        if(item!=null)frame.addView(artwork(item),new FrameLayout.LayoutParams(-1,-1));
        View fade=new View(this);fade.setBackground(new GradientDrawable((TvSupport.enabled(this)?GradientDrawable.Orientation.RIGHT_LEFT:GradientDrawable.Orientation.TOP_BOTTOM),new int[]{0x08000000,0x5508090d,0xff08090d}));frame.addView(fade,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout content=column();content.setPadding(dp(22),dp(18),dp(22),dp(20));FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(TvSupport.enabled(this)?dp(Math.max(280,(tvWidth()-140)/2)):-1,-2,Gravity.BOTTOM|Gravity.LEFT);frame.addView(content,cp);
        TextView label=eyebrow(item==null?"MOVIES & SERIES":detailPage?"Cubox & Chill": "IN THE SPOTLIGHT");label.setTextColor(INK);if(detailPage)GlassTheme.brand(label);content.addView(label);
        TextView title=heading(item==null?"Find your\nnext watch.":item.optString("title"),item==null?34:30);title.setMaxLines(3);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setLineSpacing(0,.98f);content.addView(title);
        String metadata=item==null?"Five sources. One place to unwind.":String.join("  •  ",nonempty(Engine.str(item,"year"),item.optString("media_type").equals("series")?"Series":"Movie",detailPage?Engine.str(item,"duration"):""));content.addView(text(metadata,12,0xffdddddd));
        if(item!=null&&!detailPage){Button view=button("▶   View title",()->loadDetail(item));view.setTextColor(Color.WHITE);view.setBackground(GlassTheme.primary(this,24));content.addView(view);}
        return frame;
    }
    List<String> nonempty(String... values){List<String> out=new ArrayList<>();for(String s:values)if(s!=null&&!s.trim().isEmpty())out.add(s);return out;}
    interface Job{Object run()throws Exception;} interface Done{void accept(Object value)throws Exception;}
    void task(Job job,Done done){int token=generation;io.execute(()->{try{Object result=job.run();main.post(()->{if(isFinishing()||token!=generation)return;try{done.accept(result);}catch(Exception e){error(e.getMessage());}});}catch(Throwable e){main.post(()->{if(!isFinishing()&&token==generation)error(e.getMessage());});}});}
    void error(String message){if(progress!=null)progress.setVisibility(View.GONE);String msg=message==null?"Please try again.":message;if(screen.equals("browse")&&status!=null){status.setText(msg+"\nChoose another source or try searching again.");return;}new FrostedDialog(this).setTitle("Something interrupted that").setMessage(msg).setPositiveButton("OK",null).show();}
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    void busy(String message){if(status!=null)status.setText(message);if(progress!=null)progress.setVisibility(View.VISIBLE);}
    void showBrowse(){shell("browse");
        LinearLayout filters=new LinearLayout(this);renderFilters(filters);HorizontalScrollView tabs=new HorizontalScrollView(this);tabs.setHorizontalScrollBarEnabled(false);tabs.addView(filters);body.addView(tabs);
        LinearLayout searchRow=new LinearLayout(this);searchRow.setGravity(Gravity.CENTER_VERTICAL);searchRow.setPadding(0,dp(16),0,dp(12));
        search=new EditText(this);search.setSingleLine();search.setTextSize(14);search.setTextColor(INK);search.setHintTextColor(MUTED);search.setHint("Titles, movies, series");search.setText(query);search.setPadding(dp(14),dp(10),dp(8),dp(10));search.setBackground(GlassTheme.action(this,14));search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);searchRow.addView(search,new LinearLayout.LayoutParams(0,dp(48),1));
        Runnable runSearch=()->{query=search.getText().toString().trim();page=1;catalog=new JSONArray();((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);loadCatalog(false);};search.setOnEditorActionListener((v,a,e)->{if(e!=null){if(e.getKeyCode()!=KeyEvent.KEYCODE_ENTER&&e.getKeyCode()!=KeyEvent.KEYCODE_NUMPAD_ENTER)return false;if(e.getAction()!=KeyEvent.ACTION_DOWN||e.getRepeatCount()>0)return true;}else if(a!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH&&a!=android.view.inputmethod.EditorInfo.IME_ACTION_DONE)return false;runSearch.run();return true;});Button go=button("Search",runSearch);LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(dp(84),dp(48));gp.setMargins(dp(8),0,0,0);searchRow.addView(go,gp);body.addView(searchRow);
        body.addView(eyebrow("CHOOSE YOUR SOURCE"));HorizontalScrollView sourceScroll=new HorizontalScrollView(this);sourceScroll.setHorizontalScrollBarEnabled(false);LinearLayout sources=new LinearLayout(this);sources.setPadding(0,dp(4),0,dp(8));renderSources(sources);sourceScroll.addView(sources);body.addView(sourceScroll);
        status=text("",12,MUTED);body.addView(status);progress=new ProgressBar(this);progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ACCENT));body.addView(progress,new LinearLayout.LayoutParams(dp(24),dp(24)));results=column();body.addView(results);
        body.addView(secondary("Refresh titles",()->{page=1;loadCatalog(false,true);}));
        if(catalog.length()>0){progress.setVisibility(View.GONE);renderCatalog();}else loadCatalog(false);
    }
    void renderFilters(LinearLayout row){row.removeAllViews();String[] labels={"For you","Movies","Series"},ids={"all","movie","series"};for(int i=0;i<ids.length;i++){final String id=ids[i];row.addView(chip(labels[i],filter.equals(id),()->{filter=id;renderFilters(row);if(catalog.length()>0)renderCatalog();}));}libraryChips(row);}
    void renderSources(LinearLayout row){row.removeAllViews();for(int i=0;i<providerIds.length;i++){final String id=providerIds[i];TextView source=chip(providerNames[i],provider.equals(id),()->{if(provider.equals(id))return;provider=id;query=search.getText().toString().trim();catalog=new JSONArray();page=1;renderSources(row);loadCatalog(false);});if(provider.equals(id)){source.setBackground(GlassTheme.accent(this,20));source.setTextColor(INK);}row.addView(source);}}
    void loadCatalog(boolean append){loadCatalog(append,false);}
    void loadCatalog(boolean append,boolean force){cancelDetails();generation++;String current=provider;String q=query;int requestedPage=page;
        if(!append&&(!force||catalog.length()==0)){results.removeAllViews();results.addView(hero(null,false));}
        if(q.isEmpty()&&!current.equals("moviebox")){progress.setVisibility(View.GONE);status.setText(current.startsWith("bdix")?"BDIX access requires a supported ISP. Search a title to begin.":"Search a title to explore this source.");return;}
        if(append||force){fetchCatalog(current,q,requestedPage,append);return;}
        progress.setVisibility(View.GONE);status.setText("Opening saved titles…");
        task(()->catalogStore.load(CatalogStore.key(current,q,requestedPage),System.currentTimeMillis()),value->{
            CatalogStore.Entry saved=(CatalogStore.Entry)value;
            if(saved!=null){applyCatalog(saved.items,false);if(saved.fresh(System.currentTimeMillis()))return;}
            fetchCatalog(current,q,requestedPage,false);
        });
    }
    void fetchCatalog(String current,String q,int requestedPage,boolean append){
        busy(catalog.length()>0?"Refreshing titles…":"Searching "+providerNames[Arrays.asList(providerIds).indexOf(current)]+"…");
        task(()->{JSONArray items=(JSONArray)Engine.request(this,Engine.json("op",q.isEmpty()?"home":"search","provider",current,"query",q,"page",requestedPage));if(!append)catalogStore.save(CatalogStore.key(current,q,requestedPage),items,System.currentTimeMillis());return items;},value->applyCatalog((JSONArray)value,append));
    }
    void applyCatalog(JSONArray items,boolean append)throws JSONException{if(!append)catalog=new JSONArray();for(int i=0;i<items.length();i++)catalog.put(items.get(i));progress.setVisibility(View.GONE);renderCatalog();}
    void renderCatalog(){results.removeAllViews();List<JSONObject> movies=new ArrayList<>(),series=new ArrayList<>(),visible=new ArrayList<>();for(int i=0;i<catalog.length();i++){JSONObject item=catalog.optJSONObject(i);if(item==null)continue;String type=item.optString("media_type");if(filter.equals("all")||filter.equals(type)){visible.add(item);if(type.equals("series"))series.add(item);else movies.add(item);}}
        status.setText(visible.isEmpty()?"No matching titles. Try another search, category or source.":visible.size()+" titles · "+providerNames[Arrays.asList(providerIds).indexOf(provider)]);
        if(visible.isEmpty())results.addView(hero(null,false));else{results.addView(hero(visible.get(0),false));addRail("Movies to explore",movies);addRail("Find your next series",series);}
        if(catalog.length()>0&&(provider.equals("moviebox")||provider.equals("dramachi")))results.addView(secondary("Discover more",()->{page++;loadCatalog(true);}));
    }
    void addRail(String title,List<JSONObject> items){if(items.isEmpty())return;TextView h=heading(title,20);h.setPadding(0,dp(8),0,dp(12));results.addView(h);HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);scroll.setClipToPadding(false);LinearLayout rail=new LinearLayout(this);for(JSONObject item:items)rail.addView(poster(item));scroll.addView(rail);results.addView(scroll);}
    View poster(JSONObject item){LinearLayout tile=column();LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(dp(TvSupport.enabled(this)?TvLayout.poster(tvWidth(),tvHeight()):126),-2);tp.setMargins(0,0,dp(10),dp(18));tile.setLayoutParams(tp);FrameLayout cover=new FrameLayout(this);cover.setBackground(GlassTheme.panel(this,12));cover.setClipToOutline(true);tile.addView(cover,new LinearLayout.LayoutParams(-1,dp(TvSupport.enabled(this)?Math.round(TvLayout.poster(tvWidth(),tvHeight())*1.48f):184)));
        TextView fallback=heading(item.optString("title"),17);fallback.setGravity(Gravity.CENTER);fallback.setTextColor(0xff777777);fallback.setPadding(dp(12),dp(12),dp(12),dp(12));fallback.setMaxLines(5);fallback.setEllipsize(android.text.TextUtils.TruncateAt.END);cover.addView(fallback,new FrameLayout.LayoutParams(-1,-1));cover.addView(artwork(item),new FrameLayout.LayoutParams(-1,-1));
        TextView mark=heading("C",17);mark.setTextColor(ACCENT);mark.setShadowLayer(dp(3),0,0,Color.BLACK);FrameLayout.LayoutParams mp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START);mp.setMargins(dp(8),dp(2),0,0);cover.addView(mark,mp);
        TextView title=heading(item.optString("title"),12);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setPadding(dp(2),dp(8),dp(2),0);tile.addView(title);tile.addView(text(Engine.str(item,"year"),10,MUTED));tile.setContentDescription(item.optString("title")+", "+Engine.str(item,"year")+". Open details");tile.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);tile.setFocusable(true);tile.setOnClickListener(v->loadDetail(item));return tile;
    }
    void cancelDetails(){detailRequest++;pendingDetail="";if(detailTimeout!=null)main.removeCallbacks(detailTimeout);detailTimeout=null;if(detailFuture!=null)detailFuture.cancel(true);detailFuture=null;}
    boolean detailCurrent(int request,int screenToken){return request==detailRequest&&generation==screenToken&&!isFinishing()&&!isDestroyed();}
    void detailFailure(JSONObject item,String message){cancelDetails();if(progress!=null)progress.setVisibility(View.GONE);if(status!=null)status.setText("Could not load this title. Retry or choose another source.");new FrostedDialog(this).setTitle("Title could not load").setMessage(message).setPositiveButton("Retry",(d,w)->loadDetail(item)).setNegativeButton("Back to browse",null).show();}
    void loadDetail(JSONObject item){
        JSONObject id=item.optJSONObject("id");if(id==null){error("This title has no provider ID. Refresh the list and try again.");return;}
        String requestKey=id.optString("provider")+":"+id.optString("value");if(requestKey.equals(pendingDetail))return;
        cancelDetails();pendingDetail=requestKey;final int request=detailRequest,screenToken=generation;
        busy("Loading title…");
        detailTimeout=()->{if(detailCurrent(request,screenToken))detailFailure(item,"The provider did not respond in time. Check the TV's internet connection or choose another source.");};
        main.postDelayed(detailTimeout,35000);
        // Keep title selection independent of slow homepage/playlist work.
        detailFuture=detailsIo.submit(()->{try{
            JSONObject loaded=(JSONObject)Engine.request(this,Engine.json("op","details","provider",id.optString("provider"),"id",id.optString("value")));
            main.post(()->{if(detailCurrent(request,screenToken)){cancelDetails();detail=loaded;showDetail();}});
        }catch(Exception e){main.post(()->{if(detailCurrent(request,screenToken))detailFailure(item,e.getMessage()==null?"Provider unavailable. Try another source.":e.getMessage());});}});
    }
    void showDetail(){shell("detail");body.addView(text("‹  Back to browse",13,INK));body.getChildAt(0).setOnClickListener(v->showBrowse());body.addView(hero(detail,true));JSONArray genres=detail.optJSONArray("genres");if(genres!=null){List<String> labels=new ArrayList<>();for(int i=0;i<genres.length();i++)labels.add(genres.optString(i));body.addView(text(String.join("  ·  ",labels),12,MUTED));}body.addView(text(Engine.str(detail,"description"),14,0xffdddddd));
        Button save=secondary("",()->{});
        String savedKey=WatchLibrary.id(detail);
        var saved=WatchLibrary.prefs(this,false);
        Runnable refresh=()->save.setText(saved.contains(savedKey)?"✓  Saved · Remove":"+  Save for later");
        refresh.run();
        save.setOnClickListener(v->{
            if(saved.contains(savedKey))saved.edit().remove(savedKey).apply();
            else WatchLibrary.store(this,detail,false,0,0);
            refresh.run();
        });
        body.addView(save);
        status=text("",13,MUTED);progress=new ProgressBar(this);progress.setVisibility(View.GONE);
        body.addView(status);body.addView(progress,new LinearLayout.LayoutParams(dp(28),dp(28)));
        JSONArray seasons=detail.optJSONArray("seasons");
        if(seasons==null||seasons.length()==0)actionRow(0,0,"Play");
        else {
            body.addView(heading("Episodes",21));
            for(int i=0;i<seasons.length();i++){
                JSONObject season=seasons.optJSONObject(i);
                int number=season.optInt("number");
                body.addView(eyebrow("SEASON "+number));
                JSONArray episodes=season.optJSONArray("episodes");
                if(episodes==null)continue;
                for(int j=0;j<episodes.length();j++){
                    JSONObject ep=episodes.optJSONObject(j);if(ep==null)continue;
                    int en=ep.optInt("number");
                    String name=Engine.str(ep,"title");
                    actionRow(number,en,name.isEmpty()?"Episode "+en:en+". "+name);
                }
            }
        }
    }
    void libraryChips(LinearLayout row){
        row.addView(chip("Saved",false,()->showLibrary(false)));
        row.addView(chip("History",false,()->showLibrary(true)));
    }
    void showLibrary(boolean history){
        shell(history?"history":"saved");
        body.addView(heading(history?"Watch history":"Saved",28));
        body.addView(text(history?"Last 30 days · Watched for over a minute":"Your list · Watch online",14,MUTED));
        status=text("",13,MUTED);body.addView(status);progress=new ProgressBar(this);
        progress.setVisibility(View.GONE);body.addView(progress,new LinearLayout.LayoutParams(dp(28),dp(28)));
        var entries=WatchLibrary.list(this,history);
        if(entries.isEmpty())body.addView(text(history?"No recent titles yet.":"Save a title from its details page.",16,INK));
        for(JSONObject entry:entries){
            JSONObject item=entry.optJSONObject("item");
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8),dp(8),dp(8),dp(8));row.setBackground(GlassTheme.panel(this,16));
            row.addView(artwork(item),new LinearLayout.LayoutParams(dp(58),dp(82)));
            LinearLayout copy=column();copy.setPadding(dp(12),0,dp(4),0);
            copy.addView(heading(item.optString("title"),16));
            String sub=item.optJSONObject("id").optString("provider");
            if(history && entry.optInt("episode")>0)sub+=" · S"+entry.optInt("season")+" E"+entry.optInt("episode");
            copy.addView(text(sub,12,MUTED));row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
            row.setFocusable(true);row.setOnClickListener(v->loadDetail(item));
            Button remove=secondary("×",()->{WatchLibrary.prefs(this,history).edit().remove(WatchLibrary.id(item)).apply();showLibrary(history);});
            remove.setContentDescription("Remove "+item.optString("title"));
            row.addView(remove,new LinearLayout.LayoutParams(dp(48),dp(48)));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(10);
            body.addView(row,lp);
        }
    }
    void actionRow(int season,int episode,String label){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        Button play=button("▶  "+label,()->startChoice(row,season,episode,false));
        play.setMaxLines(2);play.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Button download=secondary("↓ Download",()->startChoice(row,season,episode,true));
        download.setTextSize(13);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(56),1);lp.setMargins(0,dp(5),dp(8),dp(5));
        row.addView(play,lp);row.addView(download,new LinearLayout.LayoutParams(dp(118),dp(56)));
        body.addView(row);
    }
    int choiceToken;
    void startChoice(LinearLayout row,int season,int episode,boolean download){
        JSONObject plan=StreamPicker.plan(detail,season,episode);
        int pageToken=generation;
        Button target=(Button)row.getChildAt(download?1:0);
        CharSequence old=target.getText();
        if(Boolean.TRUE.equals(target.getTag()))return;
        int token=download?choiceToken:++choiceToken;
        target.setTag(true);target.setText("Checking…");
        String title=detail.optString("title")+(episode>0?" · S"+season+" E"+episode:"");
        String key=plan.optString("provider")+":"+plan.optString("base")+":"+season+":"+episode;
        io.execute(()->{
            try {
                JSONObject source=StreamPicker.pick(this,plan,null,0,download);
                source.put("plan",plan);
                main.post(()->{
                    if(pageToken!=generation||isFinishing())return;
                    target.setTag(null);target.setText(old);
                    if(token!=choiceToken&&!download)return;
                    launchOrDownload(source,title,key,download);
                });
            }catch(Exception e){main.post(()->{
                if(pageToken!=generation||isFinishing())return;
                target.setTag(null);target.setText(old);if(download||token==choiceToken)error(e.getMessage());
            });}
        });
    }
    void launchOrDownload(JSONObject source,String title,String key,boolean download){if(download){Offline.enqueue(this,source,title,key,error->{if(error!=null)error(error);else{toast("Added to your offline library");showDownloads();}});}else{startActivity(new Intent(this,PlayerActivity.class).putExtra("source",source.toString()).putExtra("title",title).putExtra("key",key));}}
    void showLive(){if(liveTv==null)liveTv=new LiveTv(this);liveTv.show();}
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){super.onActivityResult(requestCode,resultCode,data);if(requestCode==LiveTv.PICK_FILE&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){if(liveTv==null)liveTv=new LiveTv(this);liveTv.importFile(data.getData());}}
    void showDownloads(){shell("downloads");renderDownloads();main.postDelayed(refreshDownloads,1500);}
    void renderDownloads(){body.removeAllViews();body.addView(eyebrow("WATCH ANYWHERE"));body.addView(heading("Downloads",30));body.addView(text("Fast downloads use up to 4 connections when the server supports them. Two titles download at a time; the rest stay queued. Keep the app installed to keep your library.",14,MUTED));
        List<Download> list=Offline.downloads();if(list.isEmpty()){LinearLayout empty=card();empty.addView(heading("Your next download awaits",21));empty.addView(text("Find a movie or episode, pick a server, then choose Download for offline.",15,MUTED));body.addView(empty);return;}
        for(Download d:list){JSONObject meta=Offline.metadata(d);LinearLayout c=card();c.addView(heading(meta.optString("title"),18));String label=switch(d.state){case Download.STATE_COMPLETED->"Ready to watch offline";case Download.STATE_DOWNLOADING->"Downloading";case Download.STATE_STOPPED->"Paused";case Download.STATE_FAILED->"Failed · retry or resolve a fresh server link";case Download.STATE_REMOVING->"Removing";default->"Queued";};float percent=d.getPercentDownloaded();c.addView(text(label+(percent>=0?" · "+(int)percent+"%":"")+" · "+String.format(Locale.ROOT,"%.1f MB",d.getBytesDownloaded()/1048576.0)+Offline.transferStatus(d),12,ACCENT));
            if(d.state==Download.STATE_COMPLETED)c.addView(button("Play offline",()->{JSONObject source=meta.optJSONObject("source");if(source!=null)startActivity(new Intent(this,PlayerActivity.class).putExtra("source",source.toString()).putExtra("title",meta.optString("title")).putExtra("key",d.request.id).putExtra("downloadId",d.request.id).putExtra("offline",true));}));
            else if(d.state!=Download.STATE_REMOVING)c.addView(secondary(d.state==Download.STATE_STOPPED||d.state==Download.STATE_FAILED?"Resume / retry":"Pause",()->{if(d.state==Download.STATE_FAILED)DownloadService.sendAddDownload(this,OfflineService.class,d.request,false);else DownloadService.sendSetStopReason(this,OfflineService.class,d.request.id,d.state==Download.STATE_STOPPED?0:1,false);renderDownloads();}));
            TextView remove=text("Remove download",13,MUTED);remove.setPadding(0,dp(12),0,dp(12));remove.setOnClickListener(v->new FrostedDialog(this).setTitle("Remove this download?").setMessage(meta.optString("title")).setPositiveButton("Remove",(di,w)->DownloadService.sendRemoveDownload(this,OfflineService.class,d.request.id,false)).setNegativeButton("Keep",null).show());c.addView(remove);body.addView(c);
        }
    }
    String updateRepo(){return getSharedPreferences("settings",0).getString("repo",BuildConfig.UPDATE_REPOSITORY);}
    void showUpdates(){shell("updates");body.addView(eyebrow("ALWAYS UP TO DATE"));body.addView(heading("Updates",30));LinearLayout c=card();c.addView(heading("cubox & chill  "+BuildConfig.VERSION_NAME,20));c.addView(text("Developer: Sayem\nMovieBox engine: "+BuildConfig.ENGINE_VERSION+"\nBundled revision: "+BuildConfig.ENGINE_COMMIT.substring(0,8),14,MUTED));body.addView(c);
        body.addView(text("To update: tap Check and download update, download the APK, then open it and approve Android's installation prompt. Your library stays in place when updating without uninstalling. MovieBox engine fixes arrive inside a cubox & chill APK.",14,MUTED));
        body.addView(button("Check MovieBox engine updates",()->task(()->Updates.latest("mesamirh/MovieBox-Tui"),r->showRelease((JSONObject)r,true))));
        body.addView(button("Check and download update",this::checkAppUpdate));
        body.addView(heading("App update source",19));body.addView(text("GitHub owner/repository for APK releases published by Sayem.",13,MUTED));EditText repo=new EditText(this);repo.setTextColor(INK);repo.setHintTextColor(MUTED);repo.setSingleLine();repo.setHint("owner/cubox-chill");repo.setText(updateRepo());body.addView(repo);body.addView(button("Save update source",()->{String value=repo.getText().toString().trim();if(!value.isEmpty()&&!Versions.validRepository(value)){error("Enter owner/repository, without a URL.");return;}getSharedPreferences("settings",0).edit().putString("repo",value).apply();toast("Update source saved");}));body.addView(text("Release checks run at most once per day when you open the app. Installation uses Android’s normal APK confirmation and requires the same signing key.",12,MUTED));
    }
    void checkAppUpdate(){String repo=updateRepo();if(repo.isEmpty()){toast("Set the cubox & chill GitHub release repository below first.");return;}task(()->Updates.latest(repo),r->showRelease((JSONObject)r,false));}
    AlertDialog showRelease(JSONObject r,boolean engine){String tag=r.optString("tag_name");boolean newer=Versions.newer(tag,engine?BuildConfig.ENGINE_VERSION:BuildConfig.VERSION_NAME);String message=newer?(engine?"MovieBox has a newer engine. Tap Check app update to look for a cubox & chill APK containing the fix. If no newer APK is published yet, the engine update is awaiting integration by Sayem.":"A newer cubox & chill version is available. Tap Download APK, open the downloaded file, then confirm Update in Android. Do not uninstall the app first."):"You are up to date with the latest published stable release.";String apk=Updates.apk(r);if(!engine&&!newer&&!apk.isEmpty())message+="\nYou can download the published APK again below to reinstall it without uninstalling.";if(!engine&&apk.isEmpty())message+="\nThis release has no APK attached yet. Please check again later.";String notes=Engine.str(r,"body");if(notes.length()>1800)notes=notes.substring(0,1800)+"…";AlertDialog.Builder dialog=new FrostedDialog(this).setTitle((engine?"MovieBox-TUI ":"cubox & chill ")+tag).setMessage(message+"\n\n"+notes).setNegativeButton("Close",null);if(engine){String url=r.optString("html_url");if(url.startsWith("https://github.com/"))dialog.setNeutralButton("Release notes",(d,w)->openUrl(url));if(newer)dialog.setPositiveButton("Check app update",(d,w)->checkAppUpdate());}else{if(!apk.isEmpty())dialog.setPositiveButton(newer?"Download update":"Download APK again",(d,w)->openUrl(apk));String url=r.optString("html_url");if(url.startsWith("https://github.com/"))dialog.setNeutralButton("Release page",(d,w)->openUrl(url));}return dialog.show();}
    void checkInBackground(){long last=getSharedPreferences("settings",0).getLong("checked",0);if(System.currentTimeMillis()-last<86400000L)return;io.execute(()->{try{JSONObject engine=Updates.latest("mesamirh/MovieBox-Tui");boolean newer=Versions.newer(engine.optString("tag_name"),BuildConfig.ENGINE_VERSION);String repo=updateRepo();if(!repo.isEmpty()){JSONObject app=Updates.latest(repo);newer|=Versions.newer(app.optString("tag_name"),BuildConfig.VERSION_NAME);}getSharedPreferences("settings",0).edit().putLong("checked",System.currentTimeMillis()).apply();if(newer)main.post(()->{if(!isFinishing())toast("An update is available. Open the Updates tab.");});}catch(Exception ignored){}});}
    void showAbout(){shell("about");body.addView(eyebrow("YOUR SPACE TO UNWIND"));body.addView(heading("About",34));body.addView(text("Developed by Sayem",19,ACCENT));body.addView(text("An independent Android client powered by the MovieBox-TUI provider engine and Android Media3.",16,MUTED));LinearLayout c=card();c.addView(heading("Five sources. One place.",20));c.addView(text("MovieBox · 4KHDHub · Dramachi\nCircleFTP (BDIX) · DhakaFlix (BDIX)\n\nBDIX sources require a compatible network. Source availability is controlled by the providers.",15,MUTED));body.addView(c);body.addView(button("MovieBox-TUI source & licenses",()->openUrl("https://github.com/mesamirh/MovieBox-Tui")));body.addView(button("Android Media3 source & license",()->openUrl("https://github.com/androidx/media")));body.addView(text("MovieBox-TUI: MIT / Apache-2.0\nMedia3: Apache-2.0\n\nUse content you are entitled to access. cubox & chill does not host media and is not affiliated with the upstream developers.",13,MUTED));}
    void openUrl(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(ActivityNotFoundException e){error("No browser is installed.");}}
}
