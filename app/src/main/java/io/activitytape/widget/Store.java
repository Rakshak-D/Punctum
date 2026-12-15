package io.activitytape.widget;

import android.content.*;

final class Store {
    static final String CHANGED="io.activitytape.widget.DATA_CHANGED";
    static final String DEFAULT_LOGIN="Rakshak-D";
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("tape",Context.MODE_PRIVATE);}
    static String login(Context c){return prefs(c).getString("login",DEFAULT_LOGIN);}
    static Snapshot read(Context c){ try{Snapshot s=Snapshot.parse(prefs(c).getString("snapshot",""));return s.login.equalsIgnoreCase(login(c))?s:null;}catch(Exception e){return null;} }
    static synchronized void setLogin(Context c,String name){if(!login(c).equalsIgnoreCase(name))prefs(c).edit().putString("login",name).remove("snapshot").remove("error").remove("loading_until").apply();}
    static synchronized void save(Context c,Snapshot s){if(!login(c).equalsIgnoreCase(s.login))return;try{prefs(c).edit().putString("snapshot",s.json().toString()).remove("error").remove("loading_until").apply();}catch(Exception e){error(c,s.login,"Could not save activity");}}
    static synchronized void error(Context c,String expected,String message){if(login(c).equalsIgnoreCase(expected))prefs(c).edit().putString("error",message).remove("loading_until").apply();}
    static String error(Context c){return prefs(c).getString("error","");}
    static void loading(Context c){prefs(c).edit().putLong("loading_until",System.currentTimeMillis()+240_000L).apply();}
    static boolean isLoading(Context c){return prefs(c).getLong("loading_until",0)>System.currentTimeMillis();}
    static int offset(Context c,int id){return ActivityMath.clampOffset(prefs(c).getInt("offset_"+id,0));}
    static void offset(Context c,int id,int offset){prefs(c).edit().putInt("offset_"+id,ActivityMath.clampOffset(offset)).apply();}
    static void delete(Context c,int id){prefs(c).edit().remove("offset_"+id).apply();}
    static void notifyChanged(Context c){c.sendBroadcast(new Intent(CHANGED).setPackage(c.getPackageName()));}
}
