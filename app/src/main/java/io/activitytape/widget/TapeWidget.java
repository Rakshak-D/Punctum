package io.activitytape.widget;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class TapeWidget extends AppWidgetProvider {
    private static final String PREV="io.activitytape.widget.PREV", NEXT="io.activitytape.widget.NEXT", SYNC="io.activitytape.widget.SYNC";
    static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd MMM, EEE",Locale.ENGLISH);
    static final DateTimeFormatter SHORT_DATE=DateTimeFormatter.ofPattern("dd MMM",Locale.ENGLISH);
    static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm",Locale.ENGLISH).withZone(ActivityMath.IST);
    static final int MUTABILITY=PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE;
    static int[] ids(Context c){return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c,TapeWidget.class));}
    @Override public void onEnabled(Context c){RefreshJob.periodic(c);RefreshJob.request(c,false);}
    @Override public void onDisabled(Context c){RefreshJob.stopPeriodic(c);}
    @Override public void onDeleted(Context c,int[] ids){for(int id:ids)Store.delete(c,id);}
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){for(int id:ids)render(c,id);RefreshJob.periodic(c);RefreshJob.request(c,false);}
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,android.os.Bundle options){render(c,id);}
    @Override public void onReceive(Context c,Intent intent){
        String action=intent.getAction();
        if(PREV.equals(action)||NEXT.equals(action)||SYNC.equals(action)){
            int id=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
            boolean found=false;for(int n:ids(c))if(n==id)found=true;if(!found)return;
            if(SYNC.equals(action)){RefreshJob.request(c,true);return;}
            int off=Store.offset(c,id)+(PREV.equals(action)?1:-1);Store.offset(c,id,off);render(c,id);return;
        }
        super.onReceive(c,intent);
    }
    private static PendingIntent control(Context c,int id,String action){
        Intent i=new Intent(c,TapeWidget.class).setAction(action).setData(Uri.parse("activitytape://control/"+id+"/"+action)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        return PendingIntent.getBroadcast(c,id,i,MUTABILITY);
    }
    private static PendingIntent detail(Context c,int id){
        Intent i=new Intent(c,MainActivity.class).setData(Uri.parse("activitytape://details/"+id)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        return PendingIntent.getActivity(c,id,i,MUTABILITY);
    }
    static Intent github(String url){
        Uri u=Uri.parse(url);
        if(!"https".equals(u.getScheme())||!"github.com".equalsIgnoreCase(u.getHost()))return null;
        return new Intent(Intent.ACTION_VIEW,u);
    }
    private static PendingIntent openCommit(Context c,int id,String url){
        Intent i=github(url);if(i==null)return detail(c,id);return PendingIntent.getActivity(c,id+100000,i,MUTABILITY);
    }
    static void renderAll(Context c){for(int id:ids(c))render(c,id);}
    private static String repoTime(Snapshot.Commit a){return a.repo.substring(a.repo.lastIndexOf('/')+1)+"  /  "+TIME.format(Instant.parse(a.iso));}
    private static String labelCount(int value){return value<0?"--":Integer.toString(value);}
    static void render(Context c,int id){
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.widget_tape);
        Snapshot s=Store.read(c);int offset=Store.offset(c,id);boolean loading=Store.isLoading(c);
        LocalDate end=s==null?ActivityMath.today():s.end;
        LocalDate selected=end.minusDays(offset);
        String label=(selected.equals(ActivityMath.today())?"Today / ":"")+selected.format(DATE);
        v.setTextViewText(R.id.date,label);
        v.setTextViewText(R.id.range_start,end.minusDays(ActivityMath.DAYS-1).format(SHORT_DATE).toUpperCase(Locale.ENGLISH));
        v.setTextViewText(R.id.range_end,end.format(SHORT_DATE).toUpperCase(Locale.ENGLISH));
        String error=Store.error(c);
        String status=loading?"SYNCING":s==null?(error.isEmpty()?"NOT SYNCED":"SYNC FAILED"):
            !error.isEmpty()?"CACHED / ERROR":s.partial?"PARTIAL DATA":!s.end.equals(ActivityMath.today())?"CACHED "+s.end.format(SHORT_DATE).toUpperCase(Locale.ENGLISH):"SYNC "+TIME.format(Instant.ofEpochMilli(s.fetched));
        v.setTextViewText(R.id.status,status);v.setViewVisibility(R.id.loading,loading?View.VISIBLE:View.GONE);
        v.setTextViewText(R.id.refresh,loading?"SYNCING":"↻ SYNC");
        v.setTextColor(R.id.prev,offset==ActivityMath.DAYS-1?0xFF777589:0xFFF7F1E8);
        v.setTextColor(R.id.next,offset==0?0xFF777589:0xFFF7F1E8);
        v.setOnClickPendingIntent(R.id.prev,control(c,id,PREV));v.setOnClickPendingIntent(R.id.next,control(c,id,NEXT));
        v.setOnClickPendingIntent(R.id.refresh,control(c,id,SYNC));v.setOnClickPendingIntent(R.id.detail,detail(c,id));
        v.setOnClickPendingIntent(R.id.timeline,detail(c,id));v.setOnClickPendingIntent(R.id.pr,detail(c,id));v.setOnClickPendingIntent(R.id.latest_item,detail(c,id));
        v.setViewVisibility(R.id.second_item,View.GONE);
        int[] counts=s==null?null:s.counts();
        v.setImageViewBitmap(R.id.timeline,chart(counts,offset));
        if(s!=null){
            String prefix=s.partial?"~":"";
            v.setTextViewText(R.id.count,prefix+String.format(Locale.ENGLISH,"%02d",counts[ActivityMath.DAYS-1-offset]));
            v.setTextViewText(R.id.week,prefix+ActivityMath.sum(counts,7));
            v.setTextViewText(R.id.month,prefix+ActivityMath.sum(counts,30));
            v.setTextViewText(R.id.signal_peak,"PEAK "+prefix+peak(counts));
            v.setTextViewText(R.id.pr,"PR "+labelCount(s.openPr));
            v.setContentDescription(R.id.pr,s.openPr<0?"Pull requests unavailable":s.openPr+" open pull requests. Tap for details.");
            List<Snapshot.Commit> day=s.on(selected);
            if(day.isEmpty()){v.setTextViewText(R.id.latest_repo,"SELECTED DAY");v.setTextViewText(R.id.latest,s.partial?"No indexed commits found":"No indexed commits");}
            else {
                Snapshot.Commit a=day.get(0);v.setTextViewText(R.id.latest_repo,repoTime(a));v.setTextViewText(R.id.latest,a.message);
                v.setOnClickPendingIntent(R.id.latest_item,openCommit(c,id,a.url));
                android.os.Bundle options=AppWidgetManager.getInstance(c).getAppWidgetOptions(id);
                int height=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,0);
                if(height>=342&&day.size()>1){
                    Snapshot.Commit b=day.get(1);v.setViewVisibility(R.id.second_item,View.VISIBLE);
                    v.setTextViewText(R.id.second_repo,repoTime(b));v.setTextViewText(R.id.second_message,b.message);
                    Intent link=github(b.url);
                    v.setOnClickPendingIntent(R.id.second_item,link==null?detail(c,id):PendingIntent.getActivity(c,id+200000,link,MUTABILITY));
                }
            }
            v.setContentDescription(R.id.timeline,"30-day indexed public commit history; selected "+selected+", "+counts[ActivityMath.DAYS-1-offset]+" commits; peak "+peak(counts)+". Tap for details.");
        }else{
            v.setTextViewText(R.id.count,"--");v.setTextViewText(R.id.week,"--");v.setTextViewText(R.id.month,"--");
            v.setTextViewText(R.id.latest_repo,loading?"CONNECTING TO GITHUB":"PUBLIC GITHUB ACTIVITY");
            v.setTextViewText(R.id.latest,loading?"Fetching activity…":error.isEmpty()?"Tap sync to load commits":"Sync unavailable. Open details.");
            v.setTextViewText(R.id.signal_peak,"PEAK --");v.setTextViewText(R.id.pr,"PR --");
        }
        AppWidgetManager.getInstance(c).updateAppWidget(id,v);
    }
    static int peak(int[] counts){int max=0;if(counts!=null)for(int n:counts)max=Math.max(max,n);return max;}
    // LED-style signal strip; each lit segment represents a sixth of the window peak.
    static Bitmap chart(int[] counts,int offset){
        final int w=690,h=138,levels=6;Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final int on=0xFFBDB7FF,selected=0xFFFFC19A,off=0xFF38374A;
        final float slot=(w-24f)/ActivityMath.DAYS,step=17f;
        int max=Math.max(1,peak(counts)),sel=ActivityMath.DAYS-1-ActivityMath.clampOffset(offset);
        for(int i=0;i<ActivityMath.DAYS;i++){
            float x=12f+(i+.5f)*slot;
            int value=counts==null?0:counts[i];
            int lit=value==0?0:Math.min(levels,Math.max(1,(int)Math.ceil(levels*(double)value/max)));
            if(i==sel){p.setColor(0x345F527B);canvas.drawRoundRect(x-slot/2+1,1,x+slot/2-1,124,5,5,p);}
            for(int j=0;j<levels;j++){
                float y=113f-j*step;
                p.setColor(j<lit?(i==sel?selected:on):off);
                canvas.drawRoundRect(x-6.5f,y-12,x+6.5f,y,3,3,p);
            }
            if(i==sel){p.setColor(selected);canvas.drawCircle(x,130,4,p);}
        }
        return b;
    }
}
