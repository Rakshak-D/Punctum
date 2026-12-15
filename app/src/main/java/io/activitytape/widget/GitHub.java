package io.activitytape.widget;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

final class GitHub {
    interface Stop { boolean stopped(); }
    static final class ApiError extends IOException {
        final int status;
        ApiError(int code,String msg) {super(msg); status=code;}
    }
    private final Stop stop;
    GitHub(Stop stop) { this.stop=stop; }
    private void check() throws InterruptedIOException { if (stop.stopped() || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Cancelled"); }
    static String encode(String s) throws UnsupportedEncodingException { return URLEncoder.encode(s,"UTF-8"); }
    private JSONObject get(String path) throws IOException,JSONException {
        check();
        HttpsURLConnectionGuard guard = new HttpsURLConnectionGuard(path);
        HttpURLConnection c=guard.connection;
        try {
            c.setConnectTimeout(12000); c.setReadTimeout(15000); c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Accept","application/vnd.github+json");
            c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
            c.setRequestProperty("User-Agent","ActivityTape-Android/1.0");
            int code=c.getResponseCode();
            if(code!=200) throw new ApiError(code,code==403||code==429?"GitHub rate limit or access restriction":code==404?"Not found":"GitHub HTTP "+code);
            try(InputStream input=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buf=new byte[8192]; int n; while((n=input.read(buf))!=-1) {check();out.write(buf,0,n); if(out.size()>12_000_000)throw new IOException("Response too large");}
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        } finally {c.disconnect();}
    }
    private static final class HttpsURLConnectionGuard {
        final HttpURLConnection connection;
        HttpsURLConnectionGuard(String path) throws IOException { if(!path.startsWith("/"))throw new IOException("Invalid API path"); connection=(HttpURLConnection)new URL("https://api.github.com"+path).openConnection(); }
    }
    Snapshot fetch(String login) throws IOException,JSONException {
        if(!ActivityMath.validLogin(login)) throw new IOException("Invalid GitHub username");
        LocalDate end=ActivityMath.today();
        LocalDate start=end.minusDays(ActivityMath.DAYS-1);
        String q=encode("author:"+login+" author-date:>="+start.minusDays(1));
        Map<String,Snapshot.Commit> unique=new LinkedHashMap<>();
        boolean partial=false; int total=0,seen=0;
        for(int page=1;page<=10;page++) {
            check(); JSONObject o=get("/search/commits?q="+q+"&sort=author-date&order=desc&per_page=100&page="+page);
            if(page==1)total=o.getInt("total_count");
            partial |= o.optBoolean("incomplete_results") || total>1000;
            JSONArray a=o.getJSONArray("items"); seen+=a.length();
            for(int i=0;i<a.length();i++) {
                try {
                    JSONObject item=a.getJSONObject(i), commit=item.getJSONObject("commit"), author=commit.getJSONObject("author");
                    String iso=author.getString("date"); LocalDate d=ActivityMath.day(iso);
                    if(d.isBefore(start)||d.isAfter(end))continue;
                    String repo=item.getJSONObject("repository").getString("full_name");
                    String id=repo+":"+item.getString("sha");
                    String msg=commit.optString("message","").split("\\R",2)[0].trim();
                    if(msg.length()>160)msg=msg.substring(0,160)+"...";
                    unique.putIfAbsent(id,new Snapshot.Commit(id,repo,msg,item.getString("html_url"),iso));
                } catch(JSONException|DateTimeException ex){partial=true;}
            }
            if(a.length()<100||seen>=Math.min(total,1000))break;
        }
        if(seen<Math.min(total,1000))partial=true;
        List<Snapshot.Commit> list=new ArrayList<>(unique.values());
        list.sort((a,b)->Instant.parse(b.iso).compareTo(Instant.parse(a.iso)));
        int openPr=optionalCount("author:"+login+" is:pr is:open");
        int mergedPr=optionalCount("author:"+login+" is:pr is:merged merged:>="+start);
        String release="",ci="";
        Snapshot interim=new Snapshot(login,System.currentTimeMillis(),end,partial,openPr,mergedPr,release,ci,list);
        List<Map.Entry<String,Integer>> top=interim.repos();
        if(!top.isEmpty()) {
            String repo=top.get(0).getKey();
            if(repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) {
                try {JSONObject r=get("/repos/"+repo+"/releases/latest"); release=r.optString("tag_name","");}catch(ApiError e){if(e.status==404)release="No published release";else release="Unavailable";}catch(IOException|JSONException e){release="Unavailable";}
                try {JSONArray a=get("/repos/"+repo+"/actions/runs?per_page=1").getJSONArray("workflow_runs"); if(a.length()>0){JSONObject r=a.getJSONObject(0);ci=r.optString("conclusion","");if(ci.isEmpty()||ci.equals("null"))ci=r.optString("status","");} else ci="No recent runs";}catch(IOException|JSONException e){ci="Unavailable";}
            }
        }
        check(); return new Snapshot(login,System.currentTimeMillis(),end,partial,openPr,mergedPr,release,ci,list);
    }
    private int optionalCount(String q) throws IOException {
        check(); try {JSONObject o=get("/search/issues?q="+encode(q)+"&per_page=1"); return o.optBoolean("incomplete_results")?-1:o.getInt("total_count");}catch(IOException|JSONException e){return -1;}
    }
}
