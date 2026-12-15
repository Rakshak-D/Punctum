package io.activitytape.widget;

import android.app.Activity;
import android.app.Instrumentation;
import android.appwidget.AppWidgetHostView;
import android.content.*;
import android.content.res.Configuration;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public final class SmokeRunner extends Instrumentation {
    private int checks;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    private void check(boolean yes,String description){checks++;if(!yes)throw new AssertionError(description);}
    private void main(Runnable action)throws Throwable{
        AtomicReference<Throwable> error=new AtomicReference<>();
        runOnMainSync(()->{try{action.run();}catch(Throwable t){error.set(t);}});
        if(error.get()!=null)throw error.get();
    }
    private Snapshot fixture(){
        LocalDate end=ActivityMath.today();List<Snapshot.Commit> commits=new ArrayList<>();
        int[] offsets={0,0,1,3,3,3,3};
        for(int i=0;i<offsets.length;i++){
            String iso=end.minusDays(offsets[i]).atStartOfDay(ActivityMath.IST).plusHours(1).plusMinutes(i).toInstant().toString();
            commits.add(new Snapshot.Commit("fixture"+i,"orbit-test/repo"+(i%2),"Fixture commit "+i,"https://github.com/orbit-test/repo"+(i%2)+"/commit/fixture"+i,iso));
        }
        return new Snapshot("orbit-test",System.currentTimeMillis(),end,false,3,5,"v1.0","success",commits);
    }
    private String value(View root,int id){return ((TextView)root.findViewById(id)).getText().toString();}
    private View inflate(Context source,Context host,Snapshot s){
        RemoteViews built=TapeWidget.buildViews(source,42,s,false,"");
        Parcel parcel=Parcel.obtain();
        try{
            built.writeToParcel(parcel,0);parcel.setDataPosition(0);
            RemoteViews restored=RemoteViews.CREATOR.createFromParcel(parcel);
            return restored.apply(host,new AppWidgetHostView(host));
        }finally{parcel.recycle();}
    }
    private void testWidget(Context target,Snapshot s){
        for(int mode:new int[]{Configuration.UI_MODE_NIGHT_NO,Configuration.UI_MODE_NIGHT_YES}){
            Configuration config=new Configuration(target.getResources().getConfiguration());
            config.uiMode=(config.uiMode&~Configuration.UI_MODE_NIGHT_MASK)|mode;
            Context source=target.createConfigurationContext(config),host=getContext().createConfigurationContext(config);
            View root=inflate(source,host,s);
            check(root.findViewById(R.id.root)!=null,"Widget root inflates");
            check("2".equals(value(root,R.id.count)),"Daily count from fixture");
            check("7".equals(value(root,R.id.month)),"Monthly count from fixture, not a constant");
            ListView list=root.findViewById(R.id.daybook);
            check(list!=null&&list.getAdapter()!=null&&list.getAdapter().getCount()==3,"Widget collection includes the three active dates");
            View row=list.getAdapter().getView(0,null,list);
            check(row!=null&&row.findViewById(R.id.day_number)!=null,"Collection row inflates");
            check(value(row,R.id.day_more).contains("2 commits"),"Collection row count");
            root.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(660,View.MeasureSpec.EXACTLY));
            root.layout(0,0,600,660);
            check(list.getHeight()>0,"History has visible layout space");
            View empty=inflate(source,host,null);
            check("—".equals(value(empty,R.id.count)),"No-data widget uses placeholder");
        }
    }
    private void touch(View view,int action,float x,float y,long start){
        MotionEvent event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x,y,0);
        try{view.dispatchTouchEvent(event);}finally{event.recycle();}
    }
    @Override public void onStart(){
        Bundle results=new Bundle();
        try{
            Context target=getTargetContext();
            Snapshot s=fixture();Store.setLogin(target,s.login);Store.save(target,s);
            main(()->testWidget(target,s));
            Activity activity=startActivitySync(new Intent(target,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            MainActivity app=(MainActivity)activity;
            View root=activity.getWindow().getDecorView();
            // The snapshot is loaded and indexed asynchronously.
            boolean ready=false;
            for(int i=0;i<100;i++){
                AtomicReference<Boolean> loaded=new AtomicReference<>(false);
                main(()->{View n=root.findViewById(R.id.app_commit_count);loaded.set(n instanceof TextView&&"2".contentEquals(((TextView)n).getText()));});
                if(loaded.get()){ready=true;break;}SystemClock.sleep(100);
            }
            check(ready,"Activity loads fixture");
            waitForIdleSync();
            main(()->{
                ActivityGraph graph=root.findViewById(R.id.app_graph);
                LinearLayout repos=root.findViewById(R.id.app_repo_section);
                LinearLayout list=root.findViewById(R.id.app_commit_list);
                check(graph!=null&&graph.getWidth()>0&&graph.getHeight()>0,"Graph has measured size");
                check("7".equals(value(root,R.id.app_month_total)),"App monthly total from fixture");
                check(value(root,R.id.app_month_label).contains("commits")&&value(root,R.id.app_month_label).contains("30 days"),"Monthly unit explicitly labeled");
                check(list.getChildCount()==2,"Initial day list has two commits");
                View firstRepo=repos.getChildAt(0);
                float y=graph.getHeight()/2f,w=graph.getWidth();long start=SystemClock.uptimeMillis();
                touch(graph,MotionEvent.ACTION_DOWN,w*29.5f/30f,y,start);
                touch(graph,MotionEvent.ACTION_MOVE,w*26.5f/30f,y,start);
                check("4".equals(value(root,R.id.app_commit_count)),"Live count updates before release");
                check(graph==root.findViewById(R.id.app_graph),"Graph instance retained while dragging");
                check(firstRepo==repos.getChildAt(0),"Repository section not rebuilt during drag");
                touch(graph,MotionEvent.ACTION_UP,w*26.5f/30f,y,start);
                check(list.getChildCount()==4,"Selected day's four commit rows displayed on release");
                check(firstRepo==repos.getChildAt(0),"Repository section retained after date change");
                check("7".equals(value(root,R.id.app_month_total)),"Monthly total stays constant for rolling window");
                root.findViewById(R.id.app_settings).performClick();
                check(app.activeSheet!=null&&app.activeSheet.isShowing(),"Settings opens");
                check(app.activeSheet.findViewById(R.id.app_settings_sheet)!=null,"Custom settings sheet rendered");
                app.activeSheet.dismiss();activity.finish();
            });
            results.putString("status","PASS");results.putString("stream","Runtime smoke: "+checks+" checks passed.\n");
            finish(Activity.RESULT_OK,results);
        }catch(Throwable error){
            results.putString("status","FAIL");results.putString("stream",android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED,results);
        }
    }
}
