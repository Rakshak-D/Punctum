package io.activitytape.widget;

import java.time.LocalDate;
import java.util.*;

// One immutable, indexed window per successful sync; no parsing or sorting on gestures.
final class ActivityData {
    final Snapshot snapshot;
    final int[] counts=new int[ActivityMath.DAYS];
    private final List<List<Snapshot.Commit>> days=new ArrayList<>();
    final List<Map.Entry<String,Integer>> repositories;
    final int week,month,active;
    ActivityData(Snapshot s){
        snapshot=s;
        for(int i=0;i<ActivityMath.DAYS;i++)days.add(new ArrayList<>());
        for(Snapshot.Commit c:s.commits){
            int i=ActivityMath.index(c.date,s.end);
            if(i>=0){counts[i]++;days.get(i).add(c);}
        }
        for(int i=0;i<days.size();i++)days.set(i,Collections.unmodifiableList(days.get(i)));
        week=ActivityMath.sum(counts,7);month=ActivityMath.sum(counts,30);
        active=Journal.activeDays(counts);repositories=Collections.unmodifiableList(s.repos());
    }
    LocalDate day(int offset){return Journal.dateAt(snapshot.end,offset);}
    int count(int offset){return counts[ActivityMath.DAYS-1-ActivityMath.clampOffset(offset)];}
    List<Snapshot.Commit> commits(int offset){return days.get(ActivityMath.DAYS-1-ActivityMath.clampOffset(offset));}
    String prefix(){return snapshot.partial?"~":"";}
    String number(int n){return prefix()+n;}
}
