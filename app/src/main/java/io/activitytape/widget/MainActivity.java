package io.activitytape.widget;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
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
    private OrbitPalette palette;
    private int PAPER,INK,BLUE,RUST,MUTED,LINE,SOFT,ON_SOFT;
    private Typeface displayFace,bodyFace;
    private LinearLayout content;
    private TextView status;
    private int offset=0;
    private boolean registered;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed=(prefs,key)->{
        if(key==null||"snapshot".equals(key)||"error".equals(key)||"loading_until".equals(key)||"login".equals(key))render(0);
    };
    private int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    @Override public void onCreate(Bundle state){super.onCreate(state);loadAppearance();readOffset();if(state!=null)offset=ActivityMath.clampOffset(state.getInt("offset",offset));build();render(0);RefreshJob.request(this,false);}
    private void loadAppearance(){
        palette=OrbitPalette.read(this);PAPER=palette.surface;INK=palette.ink;BLUE=palette.accent;RUST=palette.focus;MUTED=palette.muted;LINE=palette.quiet;SOFT=palette.soft;ON_SOFT=palette.onSoft;
        displayFace=getResources().getFont(R.font.orbit_display);bodyFace=getResources().getFont(R.font.orbit_body);
        getWindow().setStatusBarColor(PAPER);getWindow().setNavigationBarColor(PAPER);
        View decor=getWindow().getDecorView();
        int flags=decor.getSystemUiVisibility()&~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if(palette.light())flags|=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        decor.setSystemUiVisibility(flags);
    }
    @Override protected void onResume(){super.onResume();OrbitPalette next=OrbitPalette.read(this);if(!next.same(palette)){loadAppearance();build();render(0);}TapeWidget.renderAll(this);}
    @Override protected void onSaveInstanceState(Bundle state){state.putInt("offset",offset);super.onSaveInstanceState(state);}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);readOffset();render(0);}
    private void readOffset(){
        offset=0;Snapshot s=Store.read(this);if(s==null)return;
        String date=getIntent().getStringExtra(TapeWidget.DAY_EXTRA);
        if(date!=null)try{offset=Journal.offset(s.end,LocalDate.parse(date));}catch(DateTimeException ignored){}
    }
    @Override protected void onStart(){super.onStart();Store.prefs(this).registerOnSharedPreferenceChangeListener(changed);registered=true;render(0);}
    @Override protected void onStop(){if(registered){Store.prefs(this).unregisterOnSharedPreferenceChangeListener(changed);registered=false;}super.onStop();}
    private void select(int next,View source){
        next=ActivityMath.clampOffset(next);if(next==offset)return;int direction=next>offset?1:-1;offset=next;
        if(source!=null)source.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        render(direction);
    }
    private TextView text(String s,int size,int color){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setTypeface(bodyFace);v.setFontVariationSettings("'wght' 500");v.setIncludeFontPadding(true);v.setLineSpacing(dp(2),1f);return v;
    }
    private TextView medium(String s,int size,int color){TextView v=text(s,size,color);v.setFontVariationSettings("'wght' 650");return v;}
    private TextView number(String s,int size,int color){TextView v=text(s,size,color);v.setTypeface(displayFace);v.setFontVariationSettings("'wght' 740, 'opsz' "+Math.min(96,Math.max(12,size))+", 'wdth' 92");v.setLetterSpacing(-.035f);return v;}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private RippleDrawable ripple(){return new RippleDrawable(ColorStateList.valueOf(OrbitPalette.alpha(BLUE,32)),null,shape(0xFFFFFFFF,12));}
    private LinearLayout col(){LinearLayout x=new LinearLayout(this);x.setOrientation(LinearLayout.VERTICAL);return x;}
    private LinearLayout row(){LinearLayout x=new LinearLayout(this);x.setOrientation(LinearLayout.HORIZONTAL);x.setGravity(Gravity.CENTER_VERTICAL);return x;}
    private void add(LinearLayout parent,View child,int top){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(top);parent.addView(child,lp);}
    private void weighted(LinearLayout parent,View v,float weight,int left){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,weight);lp.leftMargin=dp(left);parent.addView(v,lp);}
    private TextView action(String label,String description,Runnable click){
        TextView t=medium(label,14,BLUE);t.setGravity(Gravity.CENTER_VERTICAL|Gravity.CENTER_HORIZONTAL);
        t.setPadding(dp(12),dp(6),dp(12),dp(6));t.setMinHeight(dp(48));t.setMinWidth(dp(48));t.setContentDescription(description);t.setBackground(ripple());t.setOnClickListener(v->click.run());return t;
    }
    private void section(LinearLayout parent,String title){
        TextView t=number(title,24,INK);if(Build.VERSION.SDK_INT>=28)t.setAccessibilityHeading(true);add(parent,t,28);
    }
    private void build(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(PAPER);scroll.setClipToPadding(false);
        LinearLayout body=col();body.setPadding(dp(22),dp(12),dp(22),dp(36));scroll.addView(body);
        if(Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});
        LinearLayout header=row();TextView label=number("Activity",30,INK);weighted(header,label,1,0);
        TextView menu=action("•••","More options",()->{});menu.setTextSize(21);menu.setOnClickListener(v->options(menu));header.addView(menu,new LinearLayout.LayoutParams(dp(48),dp(48)));body.addView(header);
        status=action("↻  Sync","Refresh GitHub activity",()->RefreshJob.request(this,true));status.setTextSize(12);status.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);status.setPadding(0,dp(4),dp(4),dp(4));add(body,status,0);
        content=col();add(body,content,8);setContentView(scroll);
    }
    private void options(View anchor){
        PopupMenu menu=new PopupMenu(this,anchor);
        menu.getMenu().add("Change GitHub account").setOnMenuItemClickListener(i->{account();return true;});
        menu.getMenu().add("Add home-screen widget").setOnMenuItemClickListener(i->{pin();return true;});
        menu.getMenu().add("Latest day").setOnMenuItemClickListener(i->{select(0,anchor);return true;});
        menu.getMenu().add("Choose date").setOnMenuItemClickListener(i->{chooseDate();return true;});
        menu.getMenu().add("Refresh activity").setOnMenuItemClickListener(i->{RefreshJob.request(this,true);return true;});
        menu.getMenu().add("Appearance & font credits").setOnMenuItemClickListener(i->{new AlertDialog.Builder(this).setTitle("Wallpaper-aware appearance").setMessage("On Android 12 and newer, Orbit uses your system color palette and light/dark setting. It never reads your wallpaper image. Typography: Bricolage Grotesque by Mathieu Triay and Manrope by Mikhail Sharanda, both SIL Open Font License. License notices are included in the app assets.").setPositiveButton("Done",null).show();return true;});
        menu.show();
    }
    private void account(){
        EditText login=new EditText(this);login.setSingleLine(true);login.setText(Store.login(this));login.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);login.setSelectAllOnFocus(true);
        LinearLayout wrap=col();wrap.setPadding(dp(24),dp(10),dp(24),dp(4));wrap.addView(login,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Public GitHub account").setMessage("Read-only activity. No token or sign-in required.").setView(wrap).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{String name=login.getText().toString().trim();if(!ActivityMath.validLogin(name)){login.setError("Enter a valid GitHub username");return;}offset=0;Store.setLogin(this,name);TapeWidget.renderAll(this);dialog.dismiss();render(0);RefreshJob.request(this,true);}));
        dialog.show();
    }
    private void pin(){AppWidgetManager m=AppWidgetManager.getInstance(this);if(m.isRequestPinAppWidgetSupported())m.requestPinAppWidget(new ComponentName(this,TapeWidget.class),null,null);else Toast.makeText(this,"Long-press the home screen, open Widgets, and add Activity Tape.",Toast.LENGTH_LONG).show();}
    private void open(String url){Intent i=TapeWidget.github(url);if(i!=null)try{startActivity(i);}catch(ActivityNotFoundException e){Toast.makeText(this,"No browser found",Toast.LENGTH_SHORT).show();}}
    private String num(int n){return n<0?"—":Integer.toString(n);}
    private void chooseDate(){
        Snapshot s=Store.read(this);if(s==null)return;LocalDate d=Journal.dateAt(s.end,offset);
        DatePickerDialog dialog=new DatePickerDialog(this,(picker,y,m,day)->select(Journal.offset(s.end,LocalDate.of(y,m+1,day)),picker),d.getYear(),d.getMonthValue()-1,d.getDayOfMonth());
        ZoneId zone=ZoneId.systemDefault();dialog.getDatePicker().setMinDate(s.end.minusDays(ActivityMath.DAYS-1).atStartOfDay(zone).toInstant().toEpochMilli());
        dialog.getDatePicker().setMaxDate(s.end.atStartOfDay(zone).toInstant().toEpochMilli());dialog.show();
    }
    private void swipeDate(View hero){
        final float[] start=new float[2];final boolean[] horizontal={false};final int slop=ViewConfiguration.get(this).getScaledTouchSlop();
        hero.setOnClickListener(v->chooseDate());
        hero.setOnTouchListener((v,e)->{
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:start[0]=e.getX();start[1]=e.getY();horizontal[0]=false;return true;
                case MotionEvent.ACTION_MOVE:
                    float dx=e.getX()-start[0],dy=e.getY()-start[1];
                    if(!horizontal[0]&&Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.25f){horizontal[0]=true;v.getParent().requestDisallowInterceptTouchEvent(true);}
                    return true;
                case MotionEvent.ACTION_UP:
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                    float delta=e.getX()-start[0];
                    if(horizontal[0]&&Math.abs(delta)>=dp(36))select(Journal.swipe(offset,delta),v);
                    else if(!horizontal[0]&&Math.abs(e.getY()-start[1])<=slop)v.performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:v.getParent().requestDisallowInterceptTouchEvent(false);return true;
                default:return true;
            }
        });
    }
    private void scrub(ImageView graph,int[] counts){
        final float[] down=new float[2];final boolean[] dragging={false};final int[] preview={offset},tapOffset={-1};final int slop=ViewConfiguration.get(this).getScaledTouchSlop();
        graph.setOnClickListener(v->{if(tapOffset[0]>=0){int at=tapOffset[0];tapOffset[0]=-1;if(at!=offset)select(at,v);}else chooseDate();});
        graph.setOnTouchListener((v,e)->{
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:down[0]=e.getX();down[1]=e.getY();dragging[0]=false;preview[0]=offset;return true;
                case MotionEvent.ACTION_MOVE:
                    float dx=e.getX()-down[0],dy=e.getY()-down[1];
                    if(!dragging[0]&&Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.25f){dragging[0]=true;v.getParent().requestDisallowInterceptTouchEvent(true);}
                    if(dragging[0]){int at=Journal.offsetAt(e.getX(),v.getWidth());if(at!=preview[0]){preview[0]=at;graph.setImageBitmap(TapeWidget.chart(this,counts,at));}}
                    return true;
                case MotionEvent.ACTION_UP:
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                    if(dragging[0]){int at=Journal.offsetAt(e.getX(),v.getWidth());if(at!=offset)select(at,v);else graph.setImageBitmap(TapeWidget.chart(this,counts,offset));}
                    else if(Math.abs(e.getY()-down[1])<=slop){tapOffset[0]=Journal.offsetAt(e.getX(),v.getWidth());v.performClick();}
                    return true;
                case MotionEvent.ACTION_CANCEL:v.getParent().requestDisallowInterceptTouchEvent(false);graph.setImageBitmap(TapeWidget.chart(this,counts,offset));return true;
                default:return true;
            }
        });
    }
    private LinearLayout metric(String n,String label,int color){
        LinearLayout x=col();x.addView(number(n,33,color));add(x,text(label,13,MUTED),5);return x;
    }
    private void render(int direction){
        if(content==null)return;Snapshot s=Store.read(this);String err=Store.error(this);
        status.setText(Store.isLoading(this)?"Syncing…":(s==null?"↻  Sync public activity":"↻  Synced "+TapeWidget.TIME.format(Instant.ofEpochMilli(s.fetched))+" IST")+(err.isEmpty()?"":" · Retry"));
        status.setContentDescription((err.isEmpty()?"":err+". Cached data retained. ")+status.getText()+". Tap to refresh.");
        status.setTextColor(err.isEmpty()?BLUE:RUST);content.removeAllViews();
        if(s==null){add(content,number("—",82,INK),12);add(content,medium("No activity loaded",24,INK),8);add(content,text("Tap sync to load real public GitHub data.",15,MUTED),12);add(content,action("Add home-screen widget ↗","Add home-screen widget",this::pin),20);return;}
        LocalDate day=Journal.dateAt(s.end,offset);int[] counts=s.counts();String prefix=s.partial?"~":"";
        LinearLayout dateRow=row();TextView date=number(day.equals(ActivityMath.today())?"Today, "+day.format(TapeWidget.SHORT_DATE):day.format(java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM",Locale.ENGLISH)),23,INK);
        date.setMinHeight(dp(48));date.setGravity(Gravity.CENTER_VERTICAL);date.setContentDescription("Selected date "+day+". Tap to choose date.");date.setOnClickListener(v->chooseDate());weighted(dateRow,date,1,0);dateRow.addView(text("↓",16,BLUE));content.addView(dateRow);
        LinearLayout hero=row();hero.setPadding(0,dp(4),0,dp(7));
        LinearLayout daily=col();TextView dailyNumber=number(prefix+counts[ActivityMath.DAYS-1-offset],94,INK);dailyNumber.setSingleLine(true);
        dailyNumber.setAutoSizeTextTypeUniformWithConfiguration(34,94,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        daily.addView(dailyNumber,new LinearLayout.LayoutParams(-1,dp(108)));add(daily,medium("commits",19,INK),0);
        add(daily,text("7 days · "+prefix+ActivityMath.sum(counts,7),14,MUTED),8);weighted(hero,daily,1,0);
        FrameLayout orbit=new FrameLayout(this);ImageView art=new ImageView(this);art.setImageBitmap(OrbitArt.ring(counts,offset,palette));art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setContentDescription("Activity orbit: "+Journal.activeDays(counts)+" active days in the past 30 days.");orbit.addView(art,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout stamp=col();stamp.setGravity(Gravity.CENTER);TextView month=number(prefix+ActivityMath.sum(counts,30),34,ON_SOFT);month.setGravity(Gravity.CENTER);month.setSingleLine(true);month.setAutoSizeTextTypeUniformWithConfiguration(16,34,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        stamp.addView(month,new LinearLayout.LayoutParams(-1,dp(43)));stamp.addView(medium("30 days",12,ON_SOFT));
        orbit.addView(stamp,new FrameLayout.LayoutParams(dp(88),-2,Gravity.CENTER));
        LinearLayout.LayoutParams stampLp=new LinearLayout.LayoutParams(dp(136),dp(136));stampLp.leftMargin=dp(10);hero.addView(orbit,stampLp);content.addView(hero);swipeDate(hero);
        ImageView graph=new ImageView(this);graph.setImageBitmap(TapeWidget.chart(this,counts,offset));graph.setContentDescription("30-day activity trace. Drag to scrub dates, or activate to open the date picker. Selected day "+day+".");graph.setScaleType(ImageView.ScaleType.FIT_XY);
        LinearLayout.LayoutParams graphLp=new LinearLayout.LayoutParams(-1,dp(74));graphLp.topMargin=dp(14);content.addView(graph,graphLp);scrub(graph,counts);
        LinearLayout range=row();weighted(range,text(s.end.minusDays(ActivityMath.DAYS-1).format(TapeWidget.SHORT_DATE),11,MUTED),1,0);range.addView(text(s.end.format(TapeWidget.SHORT_DATE),11,MUTED));add(content,range,0);
        LinearLayout hint=row();weighted(hint,text("Drag to explore dates",12,MUTED),1,0);hint.addView(medium(prefix+Journal.activeDays(counts)+" active days",12,BLUE));add(content,hint,6);
        if(s.partial)add(content,text("Partial search results; counts may be incomplete.",13,RUST),9);
        if(!s.end.equals(ActivityMath.today()))add(content,text("Cached window ends "+s.end+". Sync for today.",13,RUST),8);
        if(!err.isEmpty())add(content,text(err+". Cached data retained.",13,RUST),8);
        if(direction!=0&&ValueAnimator.areAnimatorsEnabled()){daily.setTranslationX(dp(22)*direction);daily.setAlpha(.5f);daily.animate().translationX(0).alpha(1f).setDuration(230).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();graph.setAlpha(.55f);graph.animate().alpha(1f).setDuration(180).start();}
        List<Snapshot.Commit> commits=s.on(day);
        section(content,"Daybook");
        add(content,text(prefix+commits.size()+(commits.size()==1?" commit on this day":" commits on this day"),13,MUTED),3);
        if(commits.isEmpty())add(content,text(s.partial?"No indexed public activity found.":"A quiet day. No indexed public commits.",15,MUTED),18);
        for(Snapshot.Commit c:commits){
            LinearLayout item=row();item.setMinimumHeight(dp(72));item.setPadding(0,dp(10),0,dp(10));item.setBackground(ripple());
            String name=c.repo.substring(c.repo.lastIndexOf('/')+1);
            TextView glyph=number(name.isEmpty()?"?":name.substring(0,1).toUpperCase(Locale.ENGLISH),24,ON_SOFT);glyph.setGravity(Gravity.CENTER);
            GradientDrawable mark=shape(SOFT,20);float r=dp(21),small=dp(7);mark.setCornerRadii(new float[]{r,r,r,r,small,small,r,r});glyph.setBackground(mark);glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            item.addView(glyph,new LinearLayout.LayoutParams(dp(44),dp(48)));
            LinearLayout copy=col();LinearLayout meta=row();TextView repoName=medium(name,13,BLUE);repoName.setSingleLine(true);repoName.setEllipsize(android.text.TextUtils.TruncateAt.END);weighted(meta,repoName,1,0);
            meta.addView(text(TapeWidget.TIME.format(Instant.parse(c.iso)),12,MUTED));copy.addView(meta);add(copy,medium(c.message,15,INK),4);weighted(item,copy,1,12);
            TextView arrow=text("↗",16,BLUE);arrow.setGravity(Gravity.END);item.addView(arrow,new LinearLayout.LayoutParams(dp(20),-2));item.setOnClickListener(v->open(c.url));add(content,item,5);
        }
        section(content,"Pull requests");
        LinearLayout prs=row();weighted(prs,metric(num(s.openPr),"open now",BLUE),1,0);weighted(prs,metric(num(s.mergedPr),"merged in 30d (UTC)",INK),1,10);add(content,prs,14);
        TextView pr=action("View pull requests ↗","View pull requests on GitHub",()->open("https://github.com/pulls?q=is%3Apr+author%3A"+s.login));pr.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);add(content,pr,0);
        section(content,"Most active repositories");
        List<Map.Entry<String,Integer>> repos=s.repos();
        if(repos.isEmpty())add(content,text("No indexed repositories.",14,MUTED),15);
        else{
            int max=repos.get(0).getValue();
            for(int i=0;i<Math.min(8,repos.size());i++){
                Map.Entry<String,Integer> e=repos.get(i);String full=e.getKey();LinearLayout entry=col();entry.setMinimumHeight(dp(58));entry.setPadding(0,dp(10),0,dp(10));entry.setBackground(ripple());
                LinearLayout labels=row();weighted(labels,medium(full.substring(full.lastIndexOf('/')+1),15,INK),1,0);labels.addView(medium(prefix+e.getValue()+"  ↗",14,BLUE));entry.addView(labels);
                LinearLayout track=row();track.setBackground(shape(LINE,4));View fill=new View(this);fill.setBackground(shape(i==0?RUST:BLUE,4));track.addView(fill,new LinearLayout.LayoutParams(0,dp(5),e.getValue()));
                if(max>e.getValue())track.addView(new View(this),new LinearLayout.LayoutParams(0,dp(5),max-e.getValue()));add(entry,track,8);entry.setOnClickListener(v->open("https://github.com/"+full));add(content,entry,1);
            }
            String top=repos.get(0).getKey();section(content,"Top project · "+top.substring(top.lastIndexOf('/')+1));add(content,medium("Latest Actions run",13,MUTED),14);add(content,medium(s.ci.isEmpty()?"Unavailable":s.ci,21,"failure".equalsIgnoreCase(s.ci)?RUST:INK),6);add(content,medium("Latest release",13,MUTED),14);add(content,text(s.release.isEmpty()?"Unavailable":s.release,17,INK),6);
            TextView ci=action("Open Actions ↗","Open GitHub Actions",()->open("https://github.com/"+top+"/actions"));ci.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);add(content,ci,0);
        }
        section(content,"About the data");add(content,text("Indexed public default-branch commits grouped by author date in IST. Private, unindexed and other-branch commits may not appear. GitHub search limits and Android battery management apply.",13,MUTED),12);
    }
}
