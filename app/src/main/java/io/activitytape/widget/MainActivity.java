package io.activitytape.widget;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private OrbitPalette palette;
    private Typeface displayFace,bodyFace;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private int generation,offset,previewOffset,visibleLimit=15;
    private ActivityData data;
    private LocalDate requestedDate;
    private boolean registered,closed;
    private LinearLayout dataGroup,emptyGroup,commitList,repoSection;
    private TextView status,dayTitle,dailyNumber,dailyLabel,weekTotal,monthTotal,rangeStart,rangeEnd,activeDays,commitSubtitle,warning;
    private ActivityGraph graph;
    private ActivityOrbit orbit;
    Dialog activeSheet;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed=(p,key)->{
        if(key==null||"snapshot".equals(key)||"login".equals(key))reload();
        else if("error".equals(key)||"loading_until".equals(key))updateStatus();
    };

    private int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);loadAppearance();requestedDate=readDay(getIntent().getStringExtra(TapeWidget.DAY_EXTRA));
        if(state!=null&&state.containsKey("day"))requestedDate=readDay(state.getString("day"));
        build();
    }
    private LocalDate readDay(String raw){if(raw==null)return null;try{return LocalDate.parse(raw);}catch(DateTimeException e){return null;}}
    @Override protected void onStart(){
        super.onStart();Store.prefs(this).registerOnSharedPreferenceChangeListener(changed);registered=true;reload();worker.execute(()->TapeWidget.renderAll(getApplicationContext()));requestSync(false);
    }
    @Override protected void onResume(){
        super.onResume();OrbitPalette next=OrbitPalette.read(this);
        if(!next.same(palette)){loadAppearance();build();bindData();worker.execute(()->TapeWidget.renderAll(getApplicationContext()));}
    }
    @Override protected void onStop(){
        if(registered){Store.prefs(this).unregisterOnSharedPreferenceChangeListener(changed);registered=false;}super.onStop();
    }
    @Override protected void onDestroy(){closed=true;generation++;if(activeSheet!=null)activeSheet.dismiss();worker.shutdownNow();super.onDestroy();}
    @Override protected void onSaveInstanceState(Bundle state){
        if(data!=null)state.putString("day",data.day(offset).toString());super.onSaveInstanceState(state);
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);setIntent(i);requestedDate=readDay(i.getStringExtra(TapeWidget.DAY_EXTRA));
        if(data!=null){int at=requestedDate==null?0:Journal.offset(data.snapshot.end,requestedDate);requestedDate=null;finishSelection(at);}
    }
    private void loadAppearance(){
        palette=OrbitPalette.read(this);displayFace=getResources().getFont(R.font.orbit_display);bodyFace=getResources().getFont(R.font.orbit_body);
        getWindow().setStatusBarColor(palette.surface);getWindow().setNavigationBarColor(palette.surface);
        View decor=getWindow().getDecorView();int flags=decor.getSystemUiVisibility()&~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if(palette.light())flags|=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        decor.setSystemUiVisibility(flags);
    }
    private void reload(){
        if(closed)return;final int token=++generation;
        worker.execute(()->{
            Snapshot s=Store.read(getApplicationContext());ActivityData next=s==null?null:new ActivityData(s);
            runOnUiThread(()->{
                if(closed||token!=generation)return;
                LocalDate keep=requestedDate!=null?requestedDate:data!=null&&offset!=0?data.day(offset):null;
                if(data!=null&&next!=null&&!data.snapshot.login.equalsIgnoreCase(next.snapshot.login)&&requestedDate==null)keep=null;
                requestedDate=null;data=next;offset=next==null||keep==null?0:Journal.offset(next.snapshot.end,keep);previewOffset=offset;bindData();
            });
        });
    }
    private void requestSync(boolean force){
        if(!closed)worker.execute(()->RefreshJob.request(getApplicationContext(),force));
    }

    private TextView text(String value,int size,int color,int weight){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(bodyFace);
        t.setFontVariationSettings("'wght' "+weight);t.setIncludeFontPadding(true);t.setLineSpacing(dp(1),1f);return t;
    }
    private TextView body(String s,int size,int color){return text(s,size,color,500);}
    private TextView medium(String s,int size,int color){return text(s,size,color,650);}
    private TextView display(String s,int size,int color){
        TextView t=text(s,size,color,650);t.setTypeface(displayFace);
        t.setFontVariationSettings("'wght' 720, 'opsz' "+Math.min(96,Math.max(12,size))+", 'wdth' 94");t.setLetterSpacing(-.025f);return t;
    }
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private RippleDrawable ripple(int background,int radius){return new RippleDrawable(ColorStateList.valueOf(OrbitPalette.alpha(palette.accent,36)),shape(background,radius),shape(Color.WHITE,radius));}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private void add(LinearLayout parent,View child,int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);parent.addView(child,p);}
    private void weighted(LinearLayout parent,View child,float weight,int left){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,weight);p.leftMargin=dp(left);parent.addView(child,p);}
    private TextView link(String label,Runnable click){
        TextView t=medium(label,14,palette.accent);t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);t.setMinHeight(dp(48));t.setPadding(dp(4),dp(5),dp(4),dp(5));t.setBackground(ripple(Color.TRANSPARENT,14));t.setOnClickListener(v->click.run());return t;
    }
    private void section(LinearLayout parent,String label,int top){
        TextView t=display(label,23,palette.ink);if(Build.VERSION.SDK_INT>=28)t.setAccessibilityHeading(true);add(parent,t,top);
    }
    private TextView glyph(String value,int size,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setGravity(Gravity.CENTER);return t;
    }
    private void build(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setBackgroundColor(palette.surface);
        LinearLayout root=col();root.setPadding(dp(20),dp(10),dp(20),dp(32));scroll.addView(root);
        if(Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});

        LinearLayout top=row();LinearLayout identity=col();identity.addView(display("Activity",30,palette.ink));
        status=medium("Syncing",12,palette.accent);status.setMinHeight(dp(34));status.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        status.setOnClickListener(v->requestSync(true));identity.addView(status);weighted(top,identity,1,0);
        ImageButton settings=new ImageButton(this);settings.setId(R.id.app_settings);settings.setImageResource(R.drawable.ic_orbit_settings);
        settings.setImageTintList(ColorStateList.valueOf(palette.onSoft));settings.setContentDescription("Settings");settings.setBackground(ripple(palette.soft,24));settings.setPadding(dp(12),dp(12),dp(12),dp(12));
        settings.setScaleType(ImageView.ScaleType.FIT_CENTER);settings.setOnClickListener(v->showSettings());top.addView(settings,new LinearLayout.LayoutParams(dp(48),dp(48)));root.addView(top);

        emptyGroup=col();add(emptyGroup,display("No activity yet",32,palette.ink),18);add(emptyGroup,body("Connect to GitHub to see your public commit history.",15,palette.muted),8);
        add(emptyGroup,link("Sync activity",()->requestSync(true)),10);add(emptyGroup,link("Add home-screen widget",this::pin),0);add(root,emptyGroup,10);

        dataGroup=col();add(root,dataGroup,12);
        dayTitle=display("Today",22,palette.ink);dayTitle.setId(R.id.app_day);dayTitle.setMinHeight(dp(44));dayTitle.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout dateRow=row();weighted(dateRow,dayTitle,1,0);TextView calendar=glyph("⌄",21,palette.accent);dateRow.addView(calendar,new LinearLayout.LayoutParams(dp(44),dp(44)));
        dateRow.setContentDescription("Choose a date");dateRow.setOnClickListener(v->chooseDate());dateRow.setBackground(ripple(Color.TRANSPARENT,12));dataGroup.addView(dateRow);

        LinearLayout hero=row();
        LinearLayout daily=col();daily.setGravity(Gravity.CENTER_VERTICAL);
        dailyNumber=display("—",80,palette.ink);dailyNumber.setId(R.id.app_commit_count);dailyNumber.setSingleLine(true);
        dailyNumber.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);dailyNumber.setAutoSizeTextTypeUniformWithConfiguration(30,80,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        daily.addView(dailyNumber,new LinearLayout.LayoutParams(-1,dp(89)));
        dailyLabel=medium("commits",18,palette.ink);daily.addView(dailyLabel);
        weekTotal=body("— commits / 7 days",13,palette.muted);add(daily,weekTotal,4);weighted(hero,daily,1,0);
        FrameLayout dial=new FrameLayout(this);orbit=new ActivityOrbit(this);orbit.setId(R.id.app_orbit);dial.addView(orbit,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout dialText=col();dialText.setGravity(Gravity.CENTER);
        monthTotal=display("—",31,palette.onSoft);monthTotal.setId(R.id.app_month_total);monthTotal.setGravity(Gravity.CENTER);monthTotal.setSingleLine(true);monthTotal.setAutoSizeTextTypeUniformWithConfiguration(15,31,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        dialText.addView(monthTotal,new LinearLayout.LayoutParams(-1,dp(35)));
        TextView monthLabel=medium("commits\nlast 30 days",10,palette.onSoft);monthLabel.setId(R.id.app_month_label);monthLabel.setGravity(Gravity.CENTER);monthLabel.setMaxLines(2);monthLabel.setIncludeFontPadding(false);
        dialText.addView(monthLabel,new LinearLayout.LayoutParams(-1,-2));
        dial.addView(dialText,new FrameLayout.LayoutParams(dp(88),-2,Gravity.CENTER));
        LinearLayout.LayoutParams dialParams=new LinearLayout.LayoutParams(dp(134),dp(134));dialParams.leftMargin=dp(6);hero.addView(dial,dialParams);
        add(dataGroup,hero,1);installHeroSwipe(hero);

        graph=new ActivityGraph(this);graph.setId(R.id.app_graph);graph.setContentDescription("Commit history. Drag to select a day, or activate to choose a date.");
        LinearLayout.LayoutParams graphParams=new LinearLayout.LayoutParams(-1,dp(73));graphParams.topMargin=dp(9);dataGroup.addView(graph,graphParams);
        graph.listen(new ActivityGraph.Listener(){
            @Override public void preview(int at){previewSelection(at,graph);}
            @Override public void finish(int at){finishSelection(at);}
            @Override public void cancel(){cancelPreview();}
            @Override public void chooseDate(){MainActivity.this.chooseDate();}
        });
        LinearLayout range=row();rangeStart=body("",11,palette.muted);rangeEnd=body("",11,palette.muted);weighted(range,rangeStart,1,0);range.addView(rangeEnd);dataGroup.addView(range);
        LinearLayout hints=row();weighted(hints,body("Slide to explore",12,palette.muted),1,0);activeDays=medium("",12,palette.accent);hints.addView(activeDays);add(dataGroup,hints,2);
        warning=body("",12,palette.focus);add(dataGroup,warning,6);
        section(dataGroup,"Daybook",20);commitSubtitle=body("",13,palette.muted);add(dataGroup,commitSubtitle,1);
        commitList=col();commitList.setId(R.id.app_commit_list);add(dataGroup,commitList,7);
        repoSection=col();repoSection.setId(R.id.app_repo_section);add(dataGroup,repoSection,0);
        setContentView(scroll);bindData();
    }

    private void updateStatus(){
        if(status==null)return;
        String err=Store.error(this);
        String message=Store.isLoading(this)?"Syncing…":!err.isEmpty()?"Sync failed · retry":data==null?"Sync GitHub":"Synced "+TapeWidget.TIME.format(Instant.ofEpochMilli(data.snapshot.fetched))+" IST";
        status.setText("↻  "+message);status.setTextColor(err.isEmpty()?palette.accent:palette.focus);
        status.setContentDescription(message+". Tap to refresh.");
        if(warning!=null&&data!=null){
            String info=data.snapshot.partial?"Partial search results. Counts may be incomplete.":!data.snapshot.end.equals(ActivityMath.today())?"Cached through "+data.snapshot.end+".":"";
            if(!err.isEmpty())info+=(info.isEmpty()?"":"\n")+err+". Cached activity retained.";
            warning.setText(info);warning.setVisibility(info.isEmpty()?View.GONE:View.VISIBLE);
        }
    }
    private void bindData(){
        if(dataGroup==null)return;boolean has=data!=null;
        emptyGroup.setVisibility(has?View.GONE:View.VISIBLE);dataGroup.setVisibility(has?View.VISIBLE:View.GONE);
        updateStatus();if(!has)return;
        previewOffset=offset;visibleLimit=15;
        graph.bind(data.counts,palette);orbit.bind(data.counts,palette);
        weekTotal.setText(data.number(data.week)+" commits / 7 days");monthTotal.setText(data.number(data.month));
        monthTotal.setContentDescription(data.number(data.month)+" commits in the last 30 days");
        rangeStart.setText(data.snapshot.end.minusDays(29).format(TapeWidget.SHORT_DATE));rangeEnd.setText(data.snapshot.end.format(TapeWidget.SHORT_DATE));activeDays.setText(data.number(data.active)+" active days");
        updateDay(offset);renderCommits();renderRepositories();
    }
    private void updateDay(int at){
        if(data==null)return;
        LocalDate day=data.day(at);int n=data.count(at);
        dayTitle.setText(day.equals(ActivityMath.today())?"Today, "+day.format(TapeWidget.SHORT_DATE):day.format(DateTimeFormatter.ofPattern("EEE, d MMM",Locale.ENGLISH)));
        dailyNumber.setText(data.number(n));dailyLabel.setText(n==1?"commit":"commits");
        graph.select(at);orbit.select(at);
        graph.setContentDescription("Selected "+dayTitle.getText()+": "+data.number(n)+" commits. Slide to explore dates or activate to choose.");
    }
    private void previewSelection(int at,View source){
        if(data==null)return;at=ActivityMath.clampOffset(at);if(at==previewOffset)return;
        previewOffset=at;updateDay(at);
        commitSubtitle.setText(at==offset?data.number(data.count(offset))+" commits on this day":"Release to view "+data.number(data.count(at))+" commits");
        commitList.setAlpha(at==offset?1f:.58f);
        if(source!=null)source.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }
    private void finishSelection(int at){
        if(data==null)return;at=ActivityMath.clampOffset(at);boolean changed=at!=offset;offset=at;previewOffset=at;
        updateDay(at);commitList.setAlpha(1f);
        if(changed){visibleLimit=15;renderCommits();}
        else commitSubtitle.setText(data.number(data.count(at))+(data.count(at)==1?" commit on this day":" commits on this day"));
    }
    private void cancelPreview(){if(data!=null)finishSelection(offset);}
    private void installHeroSwipe(View hero){
        final float[] start=new float[2];final int[] initial={0};final boolean[] dragging={false};
        int slop=ViewConfiguration.get(this).getScaledTouchSlop();hero.setOnClickListener(v->chooseDate());
        hero.setOnTouchListener((v,e)->{
            if(data==null)return false;
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:start[0]=e.getX();start[1]=e.getY();initial[0]=offset;dragging[0]=false;return true;
                case MotionEvent.ACTION_MOVE:
                    float dx=e.getX()-start[0],dy=e.getY()-start[1];
                    if(!dragging[0]&&Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.15f){dragging[0]=true;v.getParent().requestDisallowInterceptTouchEvent(true);}
                    if(dragging[0])previewSelection(initial[0]+Math.round(dx/dp(30)),v);return true;
                case MotionEvent.ACTION_UP:
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                    if(dragging[0])finishSelection(initial[0]+Math.round((e.getX()-start[0])/dp(30)));
                    else if(Math.abs(e.getY()-start[1])<=slop)v.performClick();else cancelPreview();
                    dragging[0]=false;return true;
                case MotionEvent.ACTION_CANCEL:v.getParent().requestDisallowInterceptTouchEvent(false);dragging[0]=false;cancelPreview();return true;
                default:return true;
            }
        });
    }
    private void renderCommits(){
        if(data==null)return;List<Snapshot.Commit> commits=data.commits(offset);
        commitSubtitle.setText(data.number(commits.size())+(commits.size()==1?" commit on this day":" commits on this day"));
        commitList.removeAllViews();commitList.setAlpha(1f);
        if(commits.isEmpty()){add(commitList,body("No indexed public commits for this date.",15,palette.muted),9);return;}
        for(int i=0;i<Math.min(visibleLimit,commits.size());i++){
            Snapshot.Commit c=commits.get(i);String repo=c.repo.substring(c.repo.lastIndexOf('/')+1);
            LinearLayout item=row();item.setMinimumHeight(dp(65));item.setPadding(0,dp(8),0,dp(8));item.setBackground(ripple(Color.TRANSPARENT,13));
            TextView symbol=display(repo.isEmpty()?"?":repo.substring(0,1).toUpperCase(Locale.ENGLISH),23,palette.onSoft);symbol.setGravity(Gravity.CENTER);symbol.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            GradientDrawable mark=shape(palette.soft,18);float r=dp(20),small=dp(7);mark.setCornerRadii(new float[]{r,r,r,r,small,small,r,r});symbol.setBackground(mark);item.addView(symbol,new LinearLayout.LayoutParams(dp(42),dp(44)));
            LinearLayout copy=col();LinearLayout meta=row();TextView name=medium(repo,13,palette.accent);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);weighted(meta,name,1,0);
            meta.addView(body(TapeWidget.TIME.format(Instant.parse(c.iso)),11,palette.muted));copy.addView(meta);
            TextView message=medium(c.message,14,palette.ink);add(copy,message,2);weighted(item,copy,1,11);
            TextView arrow=glyph("↗",16,palette.accent);item.addView(arrow,new LinearLayout.LayoutParams(dp(24),-2));
            item.setOnClickListener(v->open(c.url));add(commitList,item,3);
        }
        if(commits.size()>visibleLimit)add(commitList,link("Show "+(commits.size()-visibleLimit)+" more commits",()->{visibleLimit+=15;renderCommits();}),4);
    }
    private String count(int n){return n<0?"—":Integer.toString(n);}
    private LinearLayout metric(String n,String label,int color){LinearLayout l=col();l.addView(display(n,33,color));add(l,body(label,12,palette.muted),0);return l;}
    private void renderRepositories(){
        repoSection.removeAllViews();Snapshot s=data.snapshot;
        section(repoSection,"Pull requests",26);LinearLayout prs=row();weighted(prs,metric(count(s.openPr),"Open now",palette.accent),1,0);weighted(prs,metric(count(s.mergedPr),"Merged / 30 days (UTC)",palette.ink),1,8);add(repoSection,prs,8);
        add(repoSection,link("View pull requests ↗",()->open("https://github.com/pulls?q=is%3Apr+author%3A"+s.login)),0);
        section(repoSection,"Active repositories",20);add(repoSection,body("Commits in the last 30 days",12,palette.muted),1);
        List<Map.Entry<String,Integer>> repos=data.repositories;
        if(repos.isEmpty())add(repoSection,body("No indexed repositories.",14,palette.muted),10);
        else{
            int max=Math.max(1,repos.get(0).getValue());
            for(int i=0;i<Math.min(8,repos.size());i++){
                Map.Entry<String,Integer> e=repos.get(i);String full=e.getKey();LinearLayout item=col();item.setMinimumHeight(dp(56));item.setPadding(0,dp(7),0,dp(7));item.setBackground(ripple(Color.TRANSPARENT,12));
                LinearLayout labels=row();weighted(labels,medium(full.substring(full.lastIndexOf('/')+1),14,palette.ink),1,0);labels.addView(medium(data.number(e.getValue())+"  ↗",13,palette.accent));item.addView(labels);
                LinearLayout track=row();track.setBackground(shape(palette.quiet,4));View bar=new View(this);bar.setBackground(shape(i==0?palette.focus:palette.accent,4));track.addView(bar,new LinearLayout.LayoutParams(0,dp(5),e.getValue()));
                if(max>e.getValue())track.addView(new View(this),new LinearLayout.LayoutParams(0,dp(5),max-e.getValue()));add(item,track,6);item.setOnClickListener(v->open("https://github.com/"+full));add(repoSection,item,0);
            }
            String top=repos.get(0).getKey();section(repoSection,"Top project",22);add(repoSection,medium(top.substring(top.lastIndexOf('/')+1),17,palette.accent),3);
            add(repoSection,body("Latest Actions run",12,palette.muted),10);add(repoSection,medium(s.ci.isEmpty()?"Unavailable":s.ci,17,"failure".equalsIgnoreCase(s.ci)?palette.focus:palette.ink),0);
            add(repoSection,body("Latest release",12,palette.muted),10);add(repoSection,medium(s.release.isEmpty()?"Unavailable":s.release,15,palette.ink),0);
            add(repoSection,link("Open Actions ↗",()->open("https://github.com/"+top+"/actions")),0);
        }
        add(repoSection,link("Data coverage & privacy",this::showAbout),12);
    }

    private void chooseDate(){
        if(data==null)return;LocalDate selected=data.day(offset);LocalDate end=data.snapshot.end;
        DatePickerDialog dialog=new DatePickerDialog(this,(picker,y,m,d)->finishSelection(Journal.offset(end,LocalDate.of(y,m+1,d))),selected.getYear(),selected.getMonthValue()-1,selected.getDayOfMonth());
        ZoneId zone=ZoneId.systemDefault();dialog.getDatePicker().setMinDate(end.minusDays(29).atStartOfDay(zone).toInstant().toEpochMilli());dialog.getDatePicker().setMaxDate(end.atStartOfDay(zone).toInstant().toEpochMilli());dialog.show();
    }
    private void open(String url){Intent i=TapeWidget.github(url);if(i!=null)try{startActivity(i);}catch(ActivityNotFoundException e){Toast.makeText(this,"No browser found",Toast.LENGTH_SHORT).show();}}
    private void pin(){AppWidgetManager m=AppWidgetManager.getInstance(this);if(m.isRequestPinAppWidgetSupported())m.requestPinAppWidget(new ComponentName(this,TapeWidget.class),null,null);else Toast.makeText(this,"Long-press the home screen, open Widgets, and add Activity Tape.",Toast.LENGTH_LONG).show();}

    private LinearLayout beginSheet(String title,String subtitle){
        if(activeSheet!=null)activeSheet.dismiss();
        Dialog dialog=new Dialog(this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);activeSheet=dialog;
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);LinearLayout sheet=col();sheet.setId(R.id.app_settings_sheet);
        sheet.setPadding(dp(22),dp(10),dp(22),dp(22));GradientDrawable bg=shape(palette.surface,30);float r=dp(30);bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});sheet.setBackground(bg);scroll.addView(sheet);
        View handle=new View(this);handle.setBackground(shape(palette.quiet,3));LinearLayout.LayoutParams handleParams=new LinearLayout.LayoutParams(dp(34),dp(4));handleParams.gravity=Gravity.CENTER_HORIZONTAL;handleParams.bottomMargin=dp(12);sheet.addView(handle,handleParams);
        LinearLayout heading=row();weighted(heading,display(title,28,palette.ink),1,0);
        TextView close=glyph("×",25,palette.onSoft);close.setContentDescription("Close");close.setBackground(ripple(palette.soft,24));close.setOnClickListener(v->dialog.dismiss());heading.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));sheet.addView(heading);
        if(!subtitle.isEmpty())add(sheet,body(subtitle,13,palette.muted),2);
        dialog.setContentView(scroll);dialog.setOnDismissListener(d->{if(activeSheet==dialog)activeSheet=null;});dialog.setCanceledOnTouchOutside(true);dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setDimAmount(.48f);w.setGravity(Gravity.BOTTOM);w.setLayout(-1,-2);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);w.setNavigationBarColor(palette.surface);}
        return sheet;
    }
    private void setting(LinearLayout sheet,String icon,String title,String detail,Runnable action){
        LinearLayout item=row();item.setMinimumHeight(dp(62));item.setPadding(0,dp(6),0,dp(6));item.setBackground(ripple(Color.TRANSPARENT,15));
        TextView symbol=glyph(icon,21,palette.onSoft);symbol.setBackground(shape(palette.soft,18));item.addView(symbol,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout copy=col();copy.addView(medium(title,15,palette.ink));add(copy,body(detail,12,palette.muted),1);weighted(item,copy,1,12);item.addView(glyph("›",23,palette.accent),new LinearLayout.LayoutParams(dp(22),-2));item.setOnClickListener(v->action.run());add(sheet,item,2);
    }
    private void dismissSheet(){if(activeSheet!=null)activeSheet.dismiss();}
    private void showSettings(){
        LinearLayout sheet=beginSheet("Settings","Activity Tape · Public GitHub");
        setting(sheet,"@","GitHub account",Store.login(this),this::showAccount);
        setting(sheet,"+","Home-screen widget","Add or restore Orbit",()->{dismissSheet();pin();});
        setting(sheet,"↻","Refresh activity","Fetch the latest indexed commits",()->{dismissSheet();requestSync(true);});
        setting(sheet,"◷","Browse dates","Choose any day in the current window",()->{dismissSheet();chooseDate();});
        setting(sheet,"●","Latest day","Return to the latest synced date",()->{dismissSheet();finishSelection(0);});
        setting(sheet,"◉","Appearance & about","System colours · font credits · privacy",this::showAbout);
    }
    private void showAccount(){
        LinearLayout sheet=beginSheet("GitHub account","Read-only public activity. No token required.");
        EditText input=new EditText(this);input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);input.setText(Store.login(this));input.setSelectAllOnFocus(true);input.setTextColor(palette.ink);input.setHintTextColor(palette.muted);input.setTypeface(bodyFace);input.setFontVariationSettings("'wght' 600");input.setBackground(shape(palette.soft,16));input.setPadding(dp(15),dp(13),dp(15),dp(13));add(sheet,input,14);
        TextView save=medium("Save & sync",15,palette.surface);save.setGravity(Gravity.CENTER);save.setMinHeight(dp(50));save.setBackground(ripple(palette.accent,25));save.setOnClickListener(v->{
            String name=input.getText().toString().trim();if(!ActivityMath.validLogin(name)){input.setError("Enter a valid GitHub username");return;}
            requestedDate=null;offset=0;Store.setLogin(this,name);dismissSheet();reload();requestSync(true);
        });add(sheet,save,14);
    }
    private void showAbout(){
        LinearLayout sheet=beginSheet("Appearance & data","Designed to follow your phone.");
        section(sheet,"Wallpaper colours",10);add(sheet,body("Android 12 and newer use the system colour palette and light/dark setting. Activity Tape never reads your wallpaper image.",14,palette.muted),4);
        section(sheet,"What the counts mean",16);add(sheet,body("Daily counts show indexed public default-branch commits by author date in IST. Weekly and monthly totals always cover the last 7 and 30 days of the synced window, regardless of the selected date. Private or unindexed commits may not appear.",14,palette.muted),4);
        section(sheet,"Typography",16);add(sheet,body("Bricolage Grotesque · Mathieu Triay\nManrope · Mikhail Sharanda\nBoth are SIL Open Font License fonts. License notices are packaged in the app.",13,palette.muted),4);
    }
}
