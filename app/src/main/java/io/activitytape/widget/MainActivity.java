package io.activitytape.widget;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int INK=0xFF171722,SURFACE=0xFF242434,CONTROL=0xFF2B2A3A,LINE=0xFF3B394D;
    private static final int PAPER=0xFFF7F1E8,MUTED=0xFFB8B6C8,LAVENDER=0xFFBDB7FF,PEACH=0xFFFFC19A;
    private EditText login;
    private LinearLayout content,settingsPanel;
    private TextView status;
    private int offset=0;
    private boolean registered;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed=(prefs,key)->{
        if(key==null||"snapshot".equals(key)||"error".equals(key)||"loading_until".equals(key)||"login".equals(key))render(false);
    };
    private int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    @Override public void onCreate(Bundle state){super.onCreate(state);readOffset();build();render(false);RefreshJob.request(this,false);}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);readOffset();render(false);}
    private void readOffset(){int id=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);offset=id==AppWidgetManager.INVALID_APPWIDGET_ID?0:Store.offset(this,id);}
    @Override protected void onStart(){super.onStart();Store.prefs(this).registerOnSharedPreferenceChangeListener(changed);registered=true;render(false);}
    @Override protected void onStop(){if(registered){Store.prefs(this).unregisterOnSharedPreferenceChangeListener(changed);registered=false;}super.onStop();}
    private void select(int day){int next=ActivityMath.clampOffset(day);if(next!=offset){offset=next;render(true);}}
    private TextView text(String s,int size,int color){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);v.setLineSpacing(dp(3),1f);return v;
    }
    private TextView medium(String s,int size,int color){TextView v=text(s,size,color);v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;}
    private TextView numeral(String s,int size,int color){TextView v=text(s,size,color);v.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));return v;}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private RippleDrawable ripple(int color,int radius){return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),shape(color,radius),shape(0xFFFFFFFF,radius));}
    private Button button(String s,boolean primary,Runnable action){
        Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(primary?INK:PAPER);b.setTextSize(14);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setBackgroundTintList(null);
        b.setBackground(ripple(primary?LAVENDER:CONTROL,14));b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(10),dp(9),dp(10),dp(9));b.setOnClickListener(v->action.run());return b;
    }
    private LinearLayout col(){LinearLayout x=new LinearLayout(this);x.setOrientation(LinearLayout.VERTICAL);return x;}
    private LinearLayout row(){LinearLayout x=new LinearLayout(this);x.setOrientation(LinearLayout.HORIZONTAL);x.setGravity(Gravity.CENTER_VERTICAL);return x;}
    private void add(LinearLayout parent,View child,int top){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(top);parent.addView(child,lp);}
    private void weighted(LinearLayout parent,View v,float weight,int left){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,weight);lp.leftMargin=dp(left);parent.addView(v,lp);}
    private void separator(LinearLayout parent,int top){View line=new View(this);line.setBackgroundColor(LINE);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.topMargin=dp(top);parent.addView(line,lp);}
    private void section(LinearLayout parent,String s){TextView t=medium(s,14,MUTED);t.setLetterSpacing(.065f);if(Build.VERSION.SDK_INT>=28)t.setAccessibilityHeading(true);add(parent,t,24);}
    private LinearLayout panel(){LinearLayout x=col();x.setBackground(shape(SURFACE,22));x.setPadding(dp(16),dp(16),dp(16),dp(16));return x;}
    private void build(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(INK);scroll.setClipToPadding(false);
        LinearLayout body=col();body.setPadding(dp(20),dp(20),dp(20),dp(32));scroll.addView(body);
        if(Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});
        LinearLayout header=row();LinearLayout wordmark=col();wordmark.addView(medium("Activity",30,PAPER));add(wordmark,text("Public GitHub / IST",13,MUTED),5);weighted(header,wordmark,1,0);
        Button settings=button("Account",false,()->settingsPanel.setVisibility(settingsPanel.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));header.addView(settings,new LinearLayout.LayoutParams(dp(96),dp(48)));body.addView(header);
        settingsPanel=panel();settingsPanel.addView(medium("GitHub username",14,PAPER));login=new EditText(this);login.setSingleLine(true);login.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);login.setText(Store.login(this));login.setTextColor(PAPER);login.setHintTextColor(MUTED);login.setHint("GitHub username");login.setTextSize(17);add(settingsPanel,login,8);
        add(settingsPanel,button("Save & sync",true,()->{String name=login.getText().toString().trim();if(!ActivityMath.validLogin(name)){login.setError("Enter a valid GitHub username");return;}Store.setLogin(this,name);offset=0;TapeWidget.renderAll(this);settingsPanel.setVisibility(View.GONE);render(false);RefreshJob.request(this,true);}),10);
        add(settingsPanel,text("Public data only. No token or sign-in required.",12,MUTED),10);
        add(body,settingsPanel,14);settingsPanel.setVisibility(View.GONE);
        status=text("Not synced",12,MUTED);add(body,status,12);
        LinearLayout tools=row();weighted(tools,button("↻  Sync now",true,()->RefreshJob.request(this,true)),1,0);weighted(tools,button("+  Add widget",false,this::pin),1,8);add(body,tools,12);
        content=col();add(body,content,18);setContentView(scroll);
    }
    private void pin(){AppWidgetManager m=AppWidgetManager.getInstance(this);if(m.isRequestPinAppWidgetSupported())m.requestPinAppWidget(new ComponentName(this,TapeWidget.class),null,null);else Toast.makeText(this,"Long-press your home screen, open Widgets, and add Activity Tape.",Toast.LENGTH_LONG).show();}
    private void open(String url){Intent i=TapeWidget.github(url);if(i!=null)try{startActivity(i);}catch(ActivityNotFoundException e){Toast.makeText(this,"No browser found",Toast.LENGTH_SHORT).show();}}
    private String num(int n){return n<0?"—":Integer.toString(n);}
    private LinearLayout metric(String number,String label,int color){
        LinearLayout col=col();col.addView(numeral(number,28,color));add(col,text(label,12,MUTED),5);return col;
    }
    private void render(boolean animate){
        if(content==null)return;Snapshot s=Store.read(this);String err=Store.error(this);
        status.setText(Store.isLoading(this)?"Syncing public GitHub activity…":(s==null?"Not synced":"Last sync  "+TapeWidget.DATE.format(Instant.ofEpochMilli(s.fetched).atZone(ActivityMath.IST))+" · "+TapeWidget.TIME.format(Instant.ofEpochMilli(s.fetched))+" IST")+(err.isEmpty()?"":"\n"+err+". Cached data is retained."));
        status.setTextColor(!err.isEmpty()?PEACH:MUTED);content.removeAllViews();
        if(s==null){LinearLayout empty=panel();empty.addView(numeral("—",54,PAPER));add(empty,medium("Your activity starts here",21,PAPER),10);add(empty,text("Sync to load real public GitHub commits. Your data stays on this device.",14,MUTED),8);content.addView(empty);return;}
        LocalDate day=s.end.minusDays(offset);int[] a=s.counts();String prefix=s.partial?"~":"";
        LinearLayout hero=panel();
        LinearLayout dateRow=row();TextView date=medium(day.equals(ActivityMath.today())?"Today · "+day.format(TapeWidget.SHORT_DATE):day.format(TapeWidget.DATE),15,PAPER);weighted(dateRow,date,1,0);
        TextView indexed=text(s.partial?"PARTIAL":"PUBLIC",10,s.partial?PEACH:MUTED);dateRow.addView(indexed);hero.addView(dateRow);
        LinearLayout numbers=row();LinearLayout daily=col();daily.addView(numeral(prefix+a[ActivityMath.DAYS-1-offset],62,PAPER));add(daily,medium("COMMITS",11,MUTED),3);weighted(numbers,daily,1.25f,0);
        LinearLayout totals=col();totals.addView(metric(prefix+ActivityMath.sum(a,7),"7 days",LAVENDER));add(totals,metric(prefix+ActivityMath.sum(a,30),"30 days",PEACH),8);weighted(numbers,totals,1,12);add(hero,numbers,15);
        separator(hero,16);
        LinearLayout sig=row();weighted(sig,medium("30-DAY SIGNAL",11,MUTED),1,0);sig.addView(text("Peak "+prefix+TapeWidget.peak(a),11,MUTED));add(hero,sig,14);
        ImageView graph=new ImageView(this);graph.setImageBitmap(TapeWidget.chart(a,offset));graph.setContentDescription("30-day activity signal. Select a date with the buttons or tap its column.");graph.setScaleType(ImageView.ScaleType.FIT_XY);LinearLayout.LayoutParams glp=new LinearLayout.LayoutParams(-1,dp(76));glp.topMargin=dp(8);hero.addView(graph,glp);
        graph.setOnTouchListener((v,e)->{if(e.getAction()==MotionEvent.ACTION_UP){double x=e.getX()*690.0/Math.max(1,v.getWidth());int i=Math.max(0,Math.min(ActivityMath.DAYS-1,(int)((x-12)/((690.0-24)/ActivityMath.DAYS))));v.performClick();select(ActivityMath.DAYS-1-i);}return true;});
        LinearLayout range=row();weighted(range,text(s.end.minusDays(ActivityMath.DAYS-1).format(TapeWidget.SHORT_DATE),11,MUTED),1,0);range.addView(text(s.end.format(TapeWidget.SHORT_DATE),11,MUTED));add(hero,range,5);
        LinearLayout nav=row();Button previous=button("‹",false,()->select(offset+1));previous.setContentDescription("Previous day");previous.setEnabled(offset<ActivityMath.DAYS-1);previous.setAlpha(previous.isEnabled()?1f:.45f);
        Button latest=button("Latest day",false,()->select(0));Button next=button("›",false,()->select(offset-1));next.setContentDescription("Next day");next.setEnabled(offset>0);next.setAlpha(next.isEnabled()?1f:.45f);
        weighted(nav,previous,1,0);weighted(nav,latest,2.4f,6);weighted(nav,next,1,6);add(hero,nav,14);
        if(s.partial)add(hero,text("Search results are partial; counts may be incomplete.",12,PEACH),10);
        if(!s.end.equals(ActivityMath.today()))add(hero,text("Cached window ends "+s.end+". Sync for today's activity.",12,PEACH),10);
        content.addView(hero);
        if(animate&&ValueAnimator.areAnimatorsEnabled()){graph.setAlpha(.3f);graph.animate().alpha(1f).setDuration(180).start();daily.setAlpha(.55f);daily.animate().alpha(1f).setDuration(160).start();}
        List<Snapshot.Commit> dayCommits=s.on(day);
        section(content,"COMMITS ON SELECTED DAY");
        if(dayCommits.isEmpty())add(content,text("No indexed public commits found.",15,MUTED),13);
        for(Snapshot.Commit c:dayCommits){
            LinearLayout item=col();item.setPadding(dp(4),dp(13),dp(4),dp(13));item.setMinimumHeight(dp(56));item.setBackground(ripple(INK,12));
            LinearLayout meta=row();String name=c.repo.substring(c.repo.lastIndexOf('/')+1);
            TextView repoName=medium(name,13,PEACH);weighted(meta,repoName,1,0);meta.addView(text(TapeWidget.TIME.format(Instant.parse(c.iso))+"  ↗",12,MUTED));item.addView(meta);add(item,text(c.message,15,PAPER),7);item.setOnClickListener(v->open(c.url));add(content,item,2);separator(content,0);
        }
        section(content,"PULL REQUESTS");
        LinearLayout prs=panel();LinearLayout prNumbers=row();weighted(prNumbers,metric(num(s.openPr),"Open now",LAVENDER),1,0);weighted(prNumbers,metric(num(s.mergedPr),"Merged in 30d (UTC)",PEACH),1,8);prs.addView(prNumbers);
        add(prs,button("View pull requests ↗",false,()->open("https://github.com/pulls?q=is%3Apr+author%3A"+s.login)),15);add(content,prs,12);
        section(content,"ACTIVE REPOSITORIES · 30 DAYS");
        List<Map.Entry<String,Integer>> repos=s.repos();
        if(repos.isEmpty())add(content,text("No indexed repositories in this window.",14,MUTED),12);
        else{
            int max=repos.get(0).getValue();
            for(int i=0;i<Math.min(8,repos.size());i++){
                Map.Entry<String,Integer> e=repos.get(i);String full=e.getKey();LinearLayout entry=col();entry.setMinimumHeight(dp(56));entry.setPadding(dp(4),dp(11),dp(4),dp(10));entry.setBackground(ripple(INK,12));
                LinearLayout labels=row();weighted(labels,medium(full.substring(full.lastIndexOf('/')+1),15,PAPER),1,0);labels.addView(medium(prefix+e.getValue()+"  ↗",14,LAVENDER));entry.addView(labels);
                LinearLayout track=row();track.setBackground(shape(LINE,5));View fill=new View(this);fill.setBackground(shape(i==0?PEACH:LAVENDER,5));track.addView(fill,new LinearLayout.LayoutParams(0,dp(5),e.getValue()));
                if(max>e.getValue())track.addView(new View(this),new LinearLayout.LayoutParams(0,dp(5),max-e.getValue()));
                add(entry,track,9);entry.setOnClickListener(v->open("https://github.com/"+full));add(content,entry,2);
            }
            String top=repos.get(0).getKey();section(content,"TOP REPOSITORY / "+top.substring(top.lastIndexOf('/')+1));LinearLayout state=panel();
            state.addView(medium("Latest Actions run",13,MUTED));add(state,text(s.ci.isEmpty()?"Unavailable":s.ci,19,"failure".equalsIgnoreCase(s.ci)?PEACH:PAPER),7);separator(state,14);
            add(state,medium("Latest release",13,MUTED),14);add(state,text(s.release.isEmpty()?"Unavailable":s.release,17,PAPER),6);add(state,button("Open Actions ↗",false,()->open("https://github.com/"+top+"/actions")),15);add(content,state,12);
        }
        section(content,"DATA COVERAGE");
        add(content,text("Counts cover indexed public default-branch commits, grouped by author date in IST. Private, unindexed and other-branch commits may not appear. Search limits apply. Automatic sync is approximate and subject to Android battery management.",13,MUTED),12);
    }
}
