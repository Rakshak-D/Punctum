package io.activitytape.widget;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

final class ActivityMath {
    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    static final int DAYS = 30;
    static LocalDate today() { return LocalDate.now(IST); }
    static LocalDate day(String iso) { return Instant.parse(iso).atZone(IST).toLocalDate(); }
    static int index(LocalDate day, LocalDate end) {
        long i = ChronoUnit.DAYS.between(end.minusDays(DAYS - 1), day);
        return i >= 0 && i < DAYS ? (int)i : -1;
    }
    static int[] counts(List<LocalDate> days, LocalDate end) {
        int[] out = new int[DAYS];
        for (LocalDate d : days) { int i = index(d, end); if (i >= 0) out[i]++; }
        return out;
    }
    static int sum(int[] a, int n) { int s=0; for (int i=Math.max(0,a.length-n);i<a.length;i++) s+=a[i]; return s; }
    static boolean validLogin(String s) { return s != null && s.matches("[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?") && !s.contains("--"); }
    static int clampOffset(int offset) { return Math.max(0, Math.min(DAYS-1,offset)); }
}
