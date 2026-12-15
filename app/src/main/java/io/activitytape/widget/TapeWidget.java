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
        RemoteViews v=buildViews(c,id,Store.read(c),Store.isLoading(c),Store.error(c));
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        manager.updateAppWidget(id,v);
        if(Build.VERSION.SDK_INT<31)manager.notifyAppWidgetViewDataChanged(id,R.id.daybook);
    }
    static RemoteViews buildViews(Context c,int id,Snapshot s,boolean loading,String error){
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.widget_tape);
        LocalDate end=s==null?ActivityMath.today():s.end;
        boolean today=end.equals(ActivityMath.today());
        v.setTextViewText(R.id.date,today?"Today, "+end.format(SHORT_DATE):end.format(DateTimeFormatter.ofPattern("EEE, d MMM",Locale.ENGLISH)));
        v.setTextViewText(R.id.commit_label,today?"commits today":"commits on cached day");
        String status=loading?"Syncing…":s==null?"↻ Sync":!error.isEmpty()?"↻ Retry":s.partial?"↻ Partial":!today?"↻ Cached":"↻ "+TIME.format(Instant.ofEpochMilli(s.fetched));
        v.setTextViewText(R.id.status,status);
        v.setViewVisibility(R.id.loading,loading?View.VISIBLE:View.GONE);
        v.setContentDescription(R.id.status,(loading?"Sync in progress":s==null?"Refresh GitHub activity":!error.isEmpty()?"Sync failed; cached data retained. Tap to retry":s.partial?"Partial data. Tap to refresh":"Refresh GitHub activity; last sync "+TIME.format(Instant.ofEpochMilli(s.fetched))+" IST"));
        v.setOnClickPendingIntent(R.id.status,sync(c,id));
        v.setOnClickPendingIntent(R.id.hero,detail(c,id,false));v.setOnClickPendingIntent(R.id.timeline,detail(c,id,false));
        int[] counts=s==null?null:s.counts();
        v.setImageViewBitmap(R.id.timeline,OrbitArt.ring(counts,0,OrbitPalette.read(c)));
        v.setContentDescription(R.id.timeline,"30-day activity orbit, "+(counts==null?"not synced":Journal.activeDays(counts)+" active days, with "+ActivityMath.sum(counts,30)+" indexed commits")+". Tap for details.");
        String prefix=s!=null&&s.partial?"~":"";
        v.setTextViewText(R.id.count,s==null?"—":prefix+counts[ActivityMath.DAYS-1]);
        v.setTextViewText(R.id.week,(s==null?"—":prefix+ActivityMath.sum(counts,7))+" commits / 7d");
        v.setTextViewText(R.id.active_count,s==null?"Scroll ↓":prefix+Journal.activeDays(counts)+" active days ↓");
        v.setTextViewText(R.id.month,s==null?"—":prefix+ActivityMath.sum(counts,30));
        v.setTextViewText(R.id.empty,loading?"Loading activity…":!error.isEmpty()?"Sync unavailable. Tap refresh to retry.":"Tap sync to load public GitHub activity.");
        v.setOnClickPendingIntent(R.id.empty,sync(c,id));
        v.setEmptyView(R.id.daybook,R.id.empty);
        v.setPendingIntentTemplate(R.id.daybook,detail(c,id,true));
        if(Build.VERSION.SDK_INT>=31){
            RemoteViews.RemoteCollectionItems.Builder b=new RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1);
            if(s!=null)for(int pos:Journal.visibleOffsets(counts))b.addItem(Journal.dateAt(s.end,pos).toEpochDay(),DaybookService.row(c,s,pos));
            v.setRemoteAdapter(R.id.daybook,b.build());
        }else{
            Intent adapter=new Intent(c,DaybookService.class).setData(Uri.parse("activitytape://adapter/"+id)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
            v.setRemoteAdapter(R.id.daybook,adapter);
        }
        return v;
    }
    static int peak(int[] counts){int max=0;if(counts!=null)for(int n:counts)max=Math.max(max,n);return max;}
    static Bitmap chart(Context c,int[] counts,int offset){return OrbitArt.trace(counts,offset,OrbitPalette.read(c));}
}
