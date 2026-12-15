package io.activitytape.widget;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int PAPER=0xFFE9DFCB, INK=0xFF1B1C1D, MUTED=0xFFBEB5A6, ACCENT=0xFFEBA65F, BLUE=0xFFA9BDE8;
    private EditText login;private LinearLayout content;private TextView status;private int offset=0;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed=(prefs,key)->{
        if(key==null||"snapshot".equals(key)||"error".equals(key)||"loading_until".equals(key)||"login".equals(key))render();
    };
    private boolean registered;
    private int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    @Override public void onCreate(Bundle state){super.onCreate(state);readOffset();build();render();RefreshJob.request(this,false);}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);readOffset();render();}
    private void readOffset(){int id=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);offset=id==AppWidgetManager.INVALID_APPWIDGET_ID?0:Store.offset(this,id);}
    @Override protected void onStart(){super.onStart();Store.prefs(this).registerOnSharedPreferenceChangeListener(changed);registered=true;render();}
    @Override protected void onStop(){if(registered){Store.prefs(this).unregisterOnSharedPreferenceChangeListener(changed);registered=false;}super.onStop();}
    private TextView text(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(3),0,dp(3));return v;}
    private Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(PAPER);b.setOnClickListener(v->r.run());return b;}
    private LinearLayout col(){LinearLayout x=new LinearLayout(this);x.setOrientation(LinearLayout.VERTICAL);return x;}
    private LinearLayout row(){LinearLayout x=new LinearLayout(this);x.setOrientation(LinearLayout.HORIZONTAL);x.setGravity(Gravity.CENTER_VERTICAL);return x;}
    private void weighted(LinearLayout r,View v){r.addView(v,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));}
    private void heading(LinearLayout parent,String s){TextView t=text(s,12,ACCENT);t.setPadding(0,dp(14),0,dp(5));t.setLetterSpacing(.09f);parent.addView(t);}
    private void build(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(INK);
        LinearLayout body=col();body.setPadding(dp(20),dp(20),dp(20),dp(24));scroll.addView(body);
        if(Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});
        TextView title=text("Activity tape",30,PAPER);title.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));body.addView(title);
        body.addView(text("Public GitHub activity / Asia–Kolkata",13,MUTED));
        heading(body,"GITHUB ACCOUNT");login=new EditText(this);login.setSingleLine(true);login.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);login.setText(Store.login(this));login.setTextColor(PAPER);login.setHint("GitHub username");body.addView(login);
        LinearLayout controls=row();weighted(controls,button("Save & sync",()->{String name=login.getText().toString().trim();if(!ActivityMath.validLogin(name)){login.setError("Enter a valid GitHub username");return;}Store.setLogin(this,name);offset=0;TapeWidget.renderAll(this);render();RefreshJob.request(this,true);}));weighted(controls,button("Add widget",this::pin));body.addView(controls);
        body.addView(text("Read-only public data. No token, login, AI service, or server required.",12,MUTED));
        status=text("Not synced",12,ACCENT);body.addView(status);
        LinearLayout dates=row();weighted(dates,button("Previous day",()->{offset=ActivityMath.clampOffset(offset+1);render();}));weighted(dates,button("Next day",()->{offset=ActivityMath.clampOffset(offset-1);render();}));body.addView(dates);
        body.addView(button("Refresh activity",()->RefreshJob.request(this,true)));
        content=col();body.addView(content);setContentView(scroll);
    }
    private void pin(){AppWidgetManager m=AppWidgetManager.getInstance(this);if(m.isRequestPinAppWidgetSupported())m.requestPinAppWidget(new ComponentName(this,TapeWidget.class),null,null);else Toast.makeText(this,"Long-press your home screen, open Widgets, and add Activity Tape.",Toast.LENGTH_LONG).show();}
    private void open(String url){Intent i=TapeWidget.github(url);if(i!=null)try{startActivity(i);}catch(ActivityNotFoundException e){Toast.makeText(this,"No browser found",Toast.LENGTH_SHORT).show();}}
    private void render(){
        if(content==null)return;Snapshot s=Store.read(this);String err=Store.error(this);
        status.setText(Store.isLoading(this)?"Syncing...":(s==null?"Not synced":"Last sync: "+TapeWidget.DATE.format(Instant.ofEpochMilli(s.fetched).atZone(ActivityMath.IST))+" / "+TapeWidget.TIME.format(Instant.ofEpochMilli(s.fetched))+" IST")+(err.isEmpty()?"":"\n"+err+". Cached data is retained."));
        content.removeAllViews();if(s==null){content.addView(text("No activity cached yet. Sync to load real GitHub data.",15,MUTED));return;}
        LocalDate day=s.end.minusDays(offset);int[] a=s.counts();String prefix=s.partial?"~":"";
        heading(content,day.format(TapeWidget.DATE).toUpperCase(Locale.ENGLISH));TextView count=text(prefix+a[ActivityMath.DAYS-1-offset]+" commits",36,PAPER);count.setTypeface(android.graphics.Typeface.MONOSPACE);content.addView(count);
        ImageView graph=new ImageView(this);graph.setImageBitmap(TapeWidget.chart(a,offset));graph.setContentDescription("30-day activity graph; tap a date on the graph to select it");graph.setScaleType(ImageView.ScaleType.FIT_XY);graph.setBackgroundColor(PAPER);content.addView(graph,new LinearLayout.LayoutParams(-1,dp(76)));
        graph.setOnTouchListener((v,e)->{if(e.getAction()==MotionEvent.ACTION_UP){int i=Math.max(0,Math.min(ActivityMath.DAYS-1,(int)(e.getX()*ActivityMath.DAYS/Math.max(1,v.getWidth()))));offset=ActivityMath.DAYS-1-i;v.performClick();render();}return true;});
        content.addView(text("7 days: "+prefix+ActivityMath.sum(a,7)+"  /  30 days: "+prefix+ActivityMath.sum(a,30),14,MUTED));
        if(s.partial)content.addView(text("Partial search data; counts may be incomplete.",13,ACCENT));
        if(!s.end.equals(ActivityMath.today()))content.addView(text("Cached window ends on "+s.end+"; refresh for today's data.",13,ACCENT));
        heading(content,"COMMITS ON SELECTED DATE");List<Snapshot.Commit> dayCommits=s.on(day);
        if(dayCommits.isEmpty())content.addView(text("No indexed public commits found.",14,MUTED));
        for(Snapshot.Commit c:dayCommits){TextView t=text(c.repo+"  /  "+TapeWidget.TIME.format(Instant.parse(c.iso))+"\n"+c.message+"  ↗",14,PAPER);t.setPadding(0,dp(9),0,dp(9));t.setOnClickListener(v->open(c.url));content.addView(t);}
        heading(content,"PULL REQUESTS");content.addView(text("Open: "+num(s.openPr)+"  /  Merged in window (UTC): "+num(s.mergedPr),15,PAPER));
        content.addView(button("View pull requests ↗",()->open("https://github.com/pulls?q=is%3Apr+author%3A"+s.login)));
        heading(content,"MOST ACTIVE REPOSITORIES / 30 DAYS");List<Map.Entry<String,Integer>> repos=s.repos();
        for(int i=0;i<Math.min(8,repos.size());i++){Map.Entry<String,Integer> e=repos.get(i);TextView t=text(e.getKey()+"  /  "+prefix+e.getValue()+"  ↗",14,BLUE);t.setOnClickListener(v->open("https://github.com/"+e.getKey()));content.addView(t);}
        if(!repos.isEmpty()){String top=repos.get(0).getKey();heading(content,"TOP REPOSITORY / "+top);content.addView(text("Latest release: "+(s.release.isEmpty()?"Unavailable":s.release)+"\nLatest Actions run: "+(s.ci.isEmpty()?"Unavailable":s.ci),14,PAPER));content.addView(button("Open Actions ↗",()->open("https://github.com/"+top+"/actions")));}
        heading(content,"DATA NOTES");content.addView(text("Commit counts are indexed public default-branch commits, grouped by author date in IST; private commits, unindexed commits, and other branches may not appear. GitHub Search limits apply. Scheduled updates are approximate and may be delayed by Android battery management.",12,MUTED));
    }
    private String num(int n){return n<0?"Unavailable":Integer.toString(n);}
}
