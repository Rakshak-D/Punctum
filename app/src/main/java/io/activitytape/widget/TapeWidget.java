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
    static void render(Context c,int id){
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.widget_tape);
        Snapshot s=Store.read(c);int offset=Store.offset(c,id);boolean loading=Store.isLoading(c);
        LocalDate end=s==null?ActivityMath.today():s.end;
        LocalDate selected=end.minusDays(offset);
        String label=(selected.equals(ActivityMath.today())?"TODAY / ":"")+selected.format(DATE).toUpperCase(Locale.ENGLISH);
        v.setTextViewText(R.id.date,label);
        v.setTextViewText(R.id.range_start,end.minusDays(ActivityMath.DAYS-1).format(SHORT_DATE).toUpperCase(Locale.ENGLISH));
        v.setTextViewText(R.id.range_end,end.format(SHORT_DATE).toUpperCase(Locale.ENGLISH));
        String error=Store.error(c);
        String status=loading?"SYNCING":s==null?(error.isEmpty()?"NOT SYNCED":"SYNC FAILED"):
            !error.isEmpty()?"CACHED / ERROR":s.partial?"PARTIAL DATA":!s.end.equals(ActivityMath.today())?"CACHED / "+s.end.format(SHORT_DATE).toUpperCase(Locale.ENGLISH):"SYNC "+TIME.format(Instant.ofEpochMilli(s.fetched));
        v.setTextViewText(R.id.status,status);v.setViewVisibility(R.id.loading,loading?View.VISIBLE:View.GONE);
        v.setOnClickPendingIntent(R.id.prev,control(c,id,PREV));v.setOnClickPendingIntent(R.id.next,control(c,id,NEXT));
        v.setOnClickPendingIntent(R.id.refresh,control(c,id,SYNC));v.setOnClickPendingIntent(R.id.detail,detail(c,id));
        v.setOnClickPendingIntent(R.id.timeline,detail(c,id));v.setOnClickPendingIntent(R.id.pr,detail(c,id));v.setOnClickPendingIntent(R.id.latest,detail(c,id));
        int[] counts=s==null?null:s.counts();
        v.setImageViewBitmap(R.id.timeline,chart(counts,offset));
        if(s!=null){
            String prefix=s.partial?"~":"";
            v.setTextViewText(R.id.count,prefix+String.format(Locale.ENGLISH,"%02d",counts[ActivityMath.DAYS-1-offset]));
            v.setTextViewText(R.id.week,"7D  "+prefix+ActivityMath.sum(counts,7));v.setTextViewText(R.id.month,"30D "+prefix+ActivityMath.sum(counts,30));
            v.setTextViewText(R.id.pr,"PR "+(s.openPr<0?"--":s.openPr));
            List<Snapshot.Commit> day=s.on(selected);
            if(day.isEmpty())v.setTextViewText(R.id.latest,s.partial?"No indexed commits found":"No indexed commits on this date");
            else {Snapshot.Commit a=day.get(0);v.setTextViewText(R.id.latest,a.repo.substring(a.repo.lastIndexOf('/')+1)+"  /  "+TIME.format(Instant.parse(a.iso))+"\n"+a.message);v.setOnClickPendingIntent(R.id.latest,openCommit(c,id,a.url));}
            v.setContentDescription(R.id.timeline,"30-day indexed public commit history; selected "+selected+", "+counts[ActivityMath.DAYS-1-offset]+" commits. Tap for details.");
        }else{
            v.setTextViewText(R.id.count,"--");v.setTextViewText(R.id.week,"7D  --");v.setTextViewText(R.id.month,"30D --");v.setTextViewText(R.id.latest,loading?"Fetching public GitHub activity...":error.isEmpty()?"Tap SYNC to load activity":"Sync unavailable. Tap arrow for details.");
        }
        AppWidgetManager.getInstance(c).updateAppWidget(id,v);
    }
    static Bitmap chart(int[] counts,int offset){
        final int w=690,h=116;Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        int ink=Color.rgb(50,46,43),rust=Color.rgb(173,61,44),faint=Color.rgb(193,180,155);
        final float slot=(w-20f)/ActivityMath.DAYS, base=h-11f;int max=1;
        if(counts!=null)for(int v:counts)max=Math.max(max,v);
        p.setColor(faint);p.setStrokeWidth(1);for(int k=1;k<=3;k++){float y=base-k*26;canvas.drawLine(7,y,w-7,y,p);}
        int sel=ActivityMath.DAYS-1-ActivityMath.clampOffset(offset);
        for(int i=0;i<ActivityMath.DAYS;i++){
            float x=10f+(i+.5f)*slot;
            if(i==sel){p.setColor(Color.argb(32,173,61,44));canvas.drawRoundRect(x-slot/2+1,3,x+slot/2-1,h-2,4,4,p);}
            int value=counts==null?0:counts[i];float bar=value==0?3f:Math.max(7f,(base-7)*value/max);
            p.setColor(counts==null?faint:i==sel?rust:value==0?faint:ink);canvas.drawRoundRect(x-4.8f,base-bar,x+4.8f,base,3,3,p);
            if(i==sel){p.setColor(rust);canvas.drawCircle(x,h-5,3,p);}
        }
        return b;
    }
}
