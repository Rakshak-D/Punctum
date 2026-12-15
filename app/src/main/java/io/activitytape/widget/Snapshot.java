package io.activitytape.widget;

import org.json.*;
import java.time.*;
import java.util.*;

final class Snapshot {
    final String login;
    final long fetched;
    final LocalDate end;
    final boolean partial;
    final int openPr, mergedPr;
    final String release, ci;
    final List<Commit> commits;
    Snapshot(String login, long fetched, LocalDate end, boolean partial, int openPr, int mergedPr,
             String release, String ci, List<Commit> commits) {
        this.login=login; this.fetched=fetched; this.end=end; this.partial=partial;
        this.openPr=openPr; this.mergedPr=mergedPr; this.release=release; this.ci=ci;
        this.commits=Collections.unmodifiableList(new ArrayList<>(commits));
    }
    static final class Commit {
        final String id, repo, message, url, iso;
        final LocalDate date;
        Commit(String id,String repo,String message,String url,String iso) {
            this.id=id; this.repo=repo; this.message=message; this.url=url; this.iso=iso;
            this.date=ActivityMath.day(iso);
        }
        JSONObject json() throws JSONException {
            return new JSONObject().put("id",id).put("repo",repo).put("message",message).put("url",url).put("iso",iso);
        }
    }
    JSONObject json() throws JSONException {
        JSONArray a=new JSONArray(); for(Commit c:commits)a.put(c.json());
        return new JSONObject().put("login",login).put("fetched",fetched).put("end",end.toString())
          .put("partial",partial).put("openPr",openPr).put("mergedPr",mergedPr)
          .put("release",release).put("ci",ci).put("commits",a);
    }
    static Snapshot parse(String raw) throws JSONException {
        JSONObject o=new JSONObject(raw); JSONArray a=o.getJSONArray("commits");
        List<Commit> commits=new ArrayList<>();
        for(int i=0;i<a.length();i++) {JSONObject c=a.getJSONObject(i); commits.add(new Commit(c.getString("id"),c.getString("repo"),c.getString("message"),c.getString("url"),c.getString("iso")));}
        return new Snapshot(o.getString("login"),o.getLong("fetched"),LocalDate.parse(o.getString("end")),o.getBoolean("partial"),o.optInt("openPr",-1),o.optInt("mergedPr",-1),o.optString("release",""),o.optString("ci",""),commits);
    }
    int[] counts() { List<LocalDate> dates=new ArrayList<>(); for(Commit c:commits)dates.add(c.date); return ActivityMath.counts(dates,end); }
    List<Commit> on(LocalDate d) { List<Commit> a=new ArrayList<>(); for(Commit c:commits)if(c.date.equals(d))a.add(c); return a; }
    List<Map.Entry<String,Integer>> repos() {
        Map<String,Integer> m=new HashMap<>(); for(Commit c:commits) m.put(c.repo,m.getOrDefault(c.repo,0)+1);
        List<Map.Entry<String,Integer>> a=new ArrayList<>(m.entrySet());
        a.sort((x,y)->{int n=Integer.compare(y.getValue(),x.getValue()); return n!=0?n:x.getKey().compareTo(y.getKey());}); return a;
    }
}
