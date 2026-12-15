package io.activitytape.widget;

import android.content.Context;
import android.graphics.Color;

final class OrbitPalette {
    final int surface,ink,muted,accent,soft,onSoft,quiet,focus;
    private OrbitPalette(Context c){
        surface=c.getColor(R.color.orbit_surface);ink=c.getColor(R.color.orbit_ink);
        muted=c.getColor(R.color.orbit_muted);accent=c.getColor(R.color.orbit_accent);
        soft=c.getColor(R.color.orbit_soft);onSoft=c.getColor(R.color.orbit_onsoft);
        quiet=c.getColor(R.color.orbit_quiet);focus=c.getColor(R.color.orbit_focus);
    }
    static OrbitPalette read(Context c){return new OrbitPalette(c);}
    boolean same(OrbitPalette o){return o!=null&&surface==o.surface&&ink==o.ink&&muted==o.muted&&accent==o.accent&&soft==o.soft&&onSoft==o.onSoft&&quiet==o.quiet&&focus==o.focus;}
    static int alpha(int color,int opacity){return (color&0x00FFFFFF)|((opacity&255)<<24);}
    boolean light(){return Color.luminance(surface)>.5f;}
}
