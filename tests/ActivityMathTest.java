package io.activitytape.widget;

import java.time.LocalDate;
import java.util.List;

public final class ActivityMathTest {
    private static int n=0;
    private static void eq(Object a,Object b){n++; if(!a.equals(b))throw new AssertionError("Expected "+b+", got "+a);}
    public static void main(String[] args){
        LocalDate day=LocalDate.of(2026,12,15);
        eq(ActivityMath.day("2026-12-14T18:29:59Z"),day.minusDays(1));
        eq(ActivityMath.day("2026-12-14T18:30:00Z"),day);
        eq(ActivityMath.day("2026-12-15T18:29:59Z"),day);
        eq(ActivityMath.day("2026-12-15T18:30:00Z"),day.plusDays(1));
        eq(ActivityMath.index(day,day),29);eq(ActivityMath.index(day.minusDays(29),day),0);
        eq(ActivityMath.index(day.minusDays(30),day),-1);eq(ActivityMath.index(day.plusDays(1),day),-1);
        int[] a=ActivityMath.counts(List.of(day,day,day.minusDays(1),day.minusDays(6),day.minusDays(7),day.minusDays(29),day.minusDays(30),day.plusDays(1)),day);
        eq(a.length,30);eq(a[29],2);eq(a[28],1);eq(a[0],1);eq(ActivityMath.sum(a,7),4);eq(ActivityMath.sum(a,30),6);
        eq(ActivityMath.sum(new int[30],30),0);eq(ActivityMath.clampOffset(-1),0);eq(ActivityMath.clampOffset(31),29);
        eq(ActivityMath.validLogin("Rakshak-D"),true);eq(ActivityMath.validLogin("a"),true);eq(ActivityMath.validLogin("a-b"),true);
        eq(ActivityMath.validLogin("a--b"),false);eq(ActivityMath.validLogin("a-"),false);eq(ActivityMath.validLogin("-a"),false);
        eq(ActivityMath.validLogin("a b"),false);eq(ActivityMath.validLogin("a/b"),false);eq(ActivityMath.validLogin(null),false);
        eq(ActivityMath.validLogin("a".repeat(39)),true);eq(ActivityMath.validLogin("a".repeat(40)),false);
        System.out.println(n+" checks passed.");
    }
}
