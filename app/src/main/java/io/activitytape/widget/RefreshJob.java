package io.activitytape.widget;

import android.app.job.*;
import android.appwidget.AppWidgetManager;
import android.content.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RefreshJob extends JobService {
    private static final int PERIODIC=100, MANUAL=101;
    private final ExecutorService pool=Executors.newSingleThreadExecutor();
    private final ConcurrentHashMap<JobParameters,AtomicBoolean> running=new ConcurrentHashMap<>();
    private static JobScheduler scheduler(Context c){return c.getSystemService(JobScheduler.class);}
    private static JobInfo.Builder builder(Context c,int id){return new JobInfo.Builder(id,new ComponentName(c,RefreshJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);}
    static void periodic(Context c){JobScheduler js=scheduler(c);if(js.getPendingJob(PERIODIC)==null)js.schedule(builder(c,PERIODIC).setPeriodic(60*60*1000L,15*60*1000L).build());}
    static void stopPeriodic(Context c){scheduler(c).cancel(PERIODIC);}
    static void request(Context c,boolean force){
        Snapshot s=Store.read(c); if(!force&&s!=null&&s.end.equals(ActivityMath.today())&&System.currentTimeMillis()-s.fetched<45*60*1000L)return;
        if(Store.isLoading(c))return;
        Store.loading(c); Store.notifyChanged(c); TapeWidget.renderAll(c);
        if(scheduler(c).schedule(builder(c,MANUAL).build())!=JobScheduler.RESULT_SUCCESS){Store.error(c,Store.login(c),"Android could not schedule sync");Store.notifyChanged(c);TapeWidget.renderAll(c);}
    }
    @Override public boolean onStartJob(JobParameters p){
        AtomicBoolean cancelled=new AtomicBoolean(false);running.put(p,cancelled);
        pool.execute(()->{
            String login=Store.login(this);
            try{
                if(cancelled.get())return;
                Snapshot prior=Store.read(this);
                if(p.getJobId()==PERIODIC&&prior!=null&&prior.end.equals(ActivityMath.today())&&System.currentTimeMillis()-prior.fetched<45*60*1000L)return;
                Store.loading(this);TapeWidget.renderAll(this);Store.notifyChanged(this);
                Snapshot s=new GitHub(cancelled::get).fetch(login);
                if(!cancelled.get())Store.save(this,s);
            }catch(Exception e){if(!cancelled.get()){String msg=e instanceof GitHub.ApiError?e.getMessage():"Network or GitHub response unavailable";Store.error(this,login,msg);}}
            finally{running.remove(p);if(!cancelled.get()){TapeWidget.renderAll(this);Store.notifyChanged(this);jobFinished(p,false);}}
        });return true;
    }
    @Override public boolean onStopJob(JobParameters p){AtomicBoolean flag=running.remove(p);if(flag!=null)flag.set(true);Store.error(this,Store.login(this),"Sync interrupted; will retry");TapeWidget.renderAll(this);Store.notifyChanged(this);return true;}
    @Override public void onDestroy(){pool.shutdownNow();super.onDestroy();}
}
