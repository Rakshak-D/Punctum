package io.activitytape.widget;

import android.content.*;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class DaybookService extends RemoteViewsService {
    private static final DateTimeFormatter MONTH=DateTimeFormatter.ofPattern("MMM",Locale.ENGLISH);
    static RemoteViews row(Context context,Snapshot snapshot,int position){
        RemoteViews v=new RemoteViews(context.getPackageName(),R.layout.widget_day);
        LocalDate day=Journal.dateAt(snapshot.end,position);
        List<Snapshot.Commit> commits=snapshot.on(day);
        String prefix=snapshot.partial?"~":"";
        v.setTextViewText(R.id.day_number,String.format(Locale.ENGLISH,"%02d",day.getDayOfMonth()));
        v.setTextViewText(R.id.day_month,day.format(MONTH));
        String weekday=day.equals(ActivityMath.today())?"Today":day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT,Locale.ENGLISH);
        if(commits.isEmpty()){
            v.setTextViewText(R.id.day_summary,weekday);
            v.setTextViewText(R.id.day_commit,snapshot.partial?"No indexed activity found":"No commits yet");
            v.setTextViewText(R.id.day_more,prefix+"0 commits");
        }else{
            Snapshot.Commit latest=commits.get(0);
            String repo=latest.repo.substring(latest.repo.lastIndexOf('/')+1);
            v.setTextViewText(R.id.day_summary,repo+" · "+weekday);
            v.setTextViewText(R.id.day_commit,latest.message);
            v.setTextViewText(R.id.day_more,prefix+commits.size()+(commits.size()==1?" commit":" commits")+" · "+TapeWidget.TIME.format(Instant.parse(latest.iso)));
        }
        v.setContentDescription(R.id.day_row,day.format(TapeWidget.DATE)+", "+prefix+commits.size()+" commits. "+(commits.isEmpty()?"No indexed activity.":"Latest: "+commits.get(0).message+". " )+"Tap to read the day.");
        v.setOnClickFillInIntent(R.id.day_row,new Intent().putExtra(TapeWidget.DAY_EXTRA,day.toString()));
        return v;
    }
    @Override public RemoteViewsFactory onGetViewFactory(Intent intent){
        return new RemoteViewsFactory(){
            private Snapshot snapshot;
            private int[] offsets=new int[0];
            @Override public void onCreate(){}
            @Override public void onDataSetChanged(){snapshot=Store.read(getApplicationContext());offsets=Journal.visibleOffsets(snapshot==null?null:snapshot.counts());}
            @Override public void onDestroy(){snapshot=null;offsets=new int[0];}
            @Override public int getCount(){return offsets.length;}
            @Override public RemoteViews getViewAt(int position){Snapshot s=snapshot;int[] current=offsets;return s==null||position<0||position>=current.length?null:row(getApplicationContext(),s,current[position]);}
            @Override public RemoteViews getLoadingView(){return null;}
            @Override public int getViewTypeCount(){return 1;}
            @Override public long getItemId(int position){Snapshot s=snapshot;int[] current=offsets;return s==null||position<0||position>=current.length?position:Journal.dateAt(s.end,current[position]).toEpochDay();}
            @Override public boolean hasStableIds(){return true;}
        };
    }
}
