package io.activitytape.widget;

import java.time.*;
import java.time.temporal.ChronoUnit;

final class Journal {
    private Journal(){}
    static LocalDate dateAt(LocalDate end,int position){return end.minusDays(ActivityMath.clampOffset(position));}
    static int offset(LocalDate end,LocalDate day){
        long n=ChronoUnit.DAYS.between(day,end);
        return (int)Math.max(0,Math.min(ActivityMath.DAYS-1,n));
    }
    static int offsetAt(float x,float width){
        if(width<=0||Float.isNaN(x))return 0;
        // The strip has equal date slots, newest on the right.
        int index=Math.min(ActivityMath.DAYS-1,Math.max(0,(int)(x/width*ActivityMath.DAYS)));
        return ActivityMath.DAYS-1-index;
    }
    static int activeDays(int[] counts){int n=0;if(counts!=null)for(int value:counts)if(value>0)n++;return n;}
    // Keep the newest day even when quiet; other quiet days remain in the date picker.
    static int[] visibleOffsets(int[] counts){
        if(counts==null||counts.length!=ActivityMath.DAYS)return new int[0];
        int n=1;for(int i=0;i<counts.length-1;i++)if(counts[i]>0)n++;
        int[] offsets=new int[n];int at=1;
        for(int off=1;off<ActivityMath.DAYS;off++)if(counts[ActivityMath.DAYS-1-off]>0)offsets[at++]=off;
        return offsets;
    }
    static int swipe(int offset,float dx){return ActivityMath.clampOffset(offset+(dx>0?1:dx<0?-1:0));}
}
