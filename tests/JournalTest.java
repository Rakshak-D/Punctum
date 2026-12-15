package io.activitytape.widget;
import java.time.LocalDate;
public final class JournalTest {
    static int checks;
    static void check(boolean value){checks++;if(!value)throw new AssertionError("Daybook check "+checks);}
    public static void main(String[] args){
        LocalDate end=LocalDate.of(2026,1,5);
        check(Journal.dateAt(end,0).equals(end));check(Journal.dateAt(end,29).equals(LocalDate.of(2025,12,7)));
        for(int i=0;i<30;i++){check(Journal.offset(end,Journal.dateAt(end,i))==i);check(Journal.offsetAt(i+.5f,30)==29-i);}
        check(Journal.offset(end,end.plusDays(10))==0);check(Journal.offset(end,end.minusYears(2))==29);
        check(Journal.offsetAt(-5,30)==29);check(Journal.offsetAt(30,30)==0);check(Journal.offsetAt(5,0)==0);
        check(Journal.swipe(0,-1)==0);check(Journal.swipe(29,1)==29);check(Journal.swipe(7,1)==8);check(Journal.swipe(7,-1)==6);check(Journal.swipe(7,0)==7);
        int[] quiet=new int[30];check(Journal.activeDays(quiet)==0);check(java.util.Arrays.equals(Journal.visibleOffsets(quiet),new int[]{0}));
        quiet[0]=4;quiet[18]=2;quiet[29]=3;check(Journal.activeDays(quiet)==3);check(java.util.Arrays.equals(Journal.visibleOffsets(quiet),new int[]{0,11,29}));
        quiet[29]=0;check(Journal.activeDays(quiet)==2);check(java.util.Arrays.equals(Journal.visibleOffsets(quiet),new int[]{0,11,29}));
        java.util.Arrays.fill(quiet,1);check(Journal.activeDays(quiet)==30);check(Journal.visibleOffsets(quiet).length==30);
        for(int i=0;i<30;i++)check(Journal.visibleOffsets(quiet)[i]==i);
        check(Journal.visibleOffsets(null).length==0);
        System.out.println(checks+" daybook checks passed.");
    }
}
