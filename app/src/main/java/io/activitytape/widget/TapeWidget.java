package io.activitytape.widget;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class TapeWidget extends AppWidgetProvider {
    private static final String SYNC="io.activitytape.widget.SYNC";
    static final String DAY_EXTRA="io.activitytape.widget.SELECTED_DAY";
    static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd MMM, EEE",Locale.ENGLISH);
    static final DateTimeFormatter SHORT_DATE=DateTimeFormatter.ofPattern("dd MMM",Locale.ENGLISH);
    static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm",Locale.ENGLISH).withZone(ActivityMath.IST);
    static final int PAPER=0xFFF5EBDD,INK=0xFF242238,COBALT=0xFF3046C7,RUST=0xFFB13D30,MUTED=0xFF58566A;
    private static final int FLAGS=PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE;
    static int[] ids(Context c){return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c,TapeWidget.class));}
    @Override public void onEnabled(Context c){RefreshJob.periodic(c);RefreshJob.request(c,false);}
    @Override public void onDisabled(Context c){RefreshJob.stopPeriodic(c);}
    @Override public void onDeleted(Context c,int[] ids){for(int id:ids)Store.delete(c,id);}
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){for(int id:ids)render(c,id);RefreshJob.periodic(c);RefreshJob.request(c,false);}
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,android.os.Bundle options){render(c,id);}
    @Override public void onReceive(Context c,Intent intent){
        if(SYNC.equals(intent.getAction())){
            int id=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
            for(int n:ids(c))if(n==id){RefreshJob.request(c,true);break;}
            return;
        }
        super.onReceive(c,intent);
    }
    private static PendingIntent sync(Context c,int id){
        Intent i=new Intent(c,TapeWidget.class).setAction(SYNC).setData(Uri.parse("activitytape://sync/"+id)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        return PendingIntent.getBroadcast(c,id,i,FLAGS);
    }
    private static PendingIntent detail(Context c,int id,boolean collection){
        Intent i=new Intent(c,MainActivity.class).setAction("io.activitytape.widget.OPEN_DAY")
            .setData(Uri.parse("activitytape://"+(collection?"daybook/":"detail/")+id))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        // Collection rows need fill-in extras. The mutable intent is explicitly targeted at our own Activity.
        int flags=collection?PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0):FLAGS;
        return PendingIntent.getActivity(c,id,i,flags);
    }
    static Intent github(String url){
        if(url==null)return null;Uri u=Uri.parse(url);
        if(!"https".equals(u.getScheme())||!"github.com".equalsIgnoreCase(u.getHost()))return null;
        return new Intent(Intent.ACTION_VIEW,u);
    }
    static void renderAll(Context c){for(int id:ids(c))render(c,id);}
    static void render(Context c,int id){
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.widget_tape);
        Snapshot s=Store.read(c);boolean loading=Store.isLoading(c);String error=Store.error(c);
        LocalDate end=s==null?ActivityMath.today():s.end;
        boolean today=end.equals(ActivityMath.today());
        v.setTextViewText(R.id.date,today?"TODAY · "+end.format(SHORT_DATE).toUpperCase(Locale.ENGLISH):end.format(DATE).toUpperCase(Locale.ENGLISH));
        v.setTextViewText(R.id.commit_label,today?"commits today":"commits on cached day");
        String status=loading?"SYNCING…":s==null?"↻ SYNC":!error.isEmpty()?"↻ RETRY":s.partial?"↻ PARTIAL":!today?"↻ CACHED":"↻ "+TIME.format(Instant.ofEpochMilli(s.fetched));
        v.setTextViewText(R.id.status,status);
        v.setViewVisibility(R.id.loading,loading?View.VISIBLE:View.GONE);
        v.setContentDescription(R.id.status,(loading?"Sync in progress":s==null?"Refresh GitHub activity":!error.isEmpty()?"Sync failed; cached data retained. Tap to retry":s.partial?"Partial data. Tap to refresh":"Refresh GitHub activity; last sync "+TIME.format(Instant.ofEpochMilli(s.fetched))+" IST"));
        v.setOnClickPendingIntent(R.id.status,sync(c,id));
        v.setOnClickPendingIntent(R.id.hero,detail(c,id,false));v.setOnClickPendingIntent(R.id.timeline,detail(c,id,false));
        v.setTextViewText(R.id.range_start,end.minusDays(ActivityMath.DAYS-1).format(SHORT_DATE));
        v.setTextViewText(R.id.range_end,end.format(SHORT_DATE));
        int[] counts=s==null?null:s.counts();
        v.setImageViewBitmap(R.id.timeline,chart(counts,0));
        String prefix=s!=null&&s.partial?"~":"";
        v.setTextViewText(R.id.count,s==null?"—":prefix+counts[ActivityMath.DAYS-1]);
        v.setTextViewText(R.id.week,"7 days · "+(s==null?"—":prefix+ActivityMath.sum(counts,7)));
        v.setTextViewText(R.id.month,s==null?"—":prefix+ActivityMath.sum(counts,30));
        v.setTextViewText(R.id.empty,loading?"Loading activity…":!error.isEmpty()?"Sync unavailable. Tap refresh to retry.":"Tap sync to load public GitHub activity.");
        v.setOnClickPendingIntent(R.id.empty,sync(c,id));
        v.setEmptyView(R.id.daybook,R.id.empty);
        v.setPendingIntentTemplate(R.id.daybook,detail(c,id,true));
        if(Build.VERSION.SDK_INT>=31){
            RemoteViews.RemoteCollectionItems.Builder b=new RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1);
            if(s!=null)for(int pos=0;pos<ActivityMath.DAYS;pos++)b.addItem(Journal.dateAt(s.end,pos).toEpochDay(),DaybookService.row(c,s,pos));
            v.setRemoteAdapter(R.id.daybook,b.build());
        }else{
            Intent adapter=new Intent(c,DaybookService.class).setData(Uri.parse("activitytape://adapter/"+id)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
            v.setRemoteAdapter(R.id.daybook,adapter);
        }
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        manager.updateAppWidget(id,v);
        if(Build.VERSION.SDK_INT<31)manager.notifyAppWidgetViewDataChanged(id,R.id.daybook);
    }
    static int peak(int[] counts){int max=0;if(counts!=null)for(int n:counts)max=Math.max(max,n);return max;}
    // One continuous trace: symmetric activity pulses and one contrasting selected day.
    static Bitmap chart(int[] counts,int offset){
        final int w=660,h=104;Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float slot=w/(float)ActivityMath.DAYS,mid=48f;
        int max=Math.max(1,peak(counts)),sel=ActivityMath.DAYS-1-ActivityMath.clampOffset(offset);
        p.setStrokeWidth(1.5f);p.setColor(0xFFCCBEAE);canvas.drawLine(0,mid,w,mid,p);
        for(int i=0;i<ActivityMath.DAYS;i++){
            float x=(i+.5f)*slot;int n=counts==null?0:counts[i];
            // Square-root scaling makes quieter days visible while preserving relative ordering.
            float half=n==0?2.5f:(float)(5+32*Math.sqrt(n/(double)max));
            p.setColor(i==sel?RUST:n==0?0xFFB5A99A:COBALT);
            canvas.drawRoundRect(x-4,mid-half,x+4,mid+half,4,4,p);
            if(i==sel){p.setStrokeWidth(2);canvas.drawLine(x,mid+half+3,x,92,p);canvas.drawCircle(x,96,3.5f,p);}
        }
        return b;
    }
}
