package io.activitytape.widget;

import android.content.Context;
import android.graphics.*;
import android.view.View;

// Draw the radial marks directly instead of building a new bitmap on each drag.
final class ActivityOrbit extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] xs=new float[ActivityMath.DAYS],ys=new float[ActivityMath.DAYS],lengths=new float[ActivityMath.DAYS];
    private int[] counts;
    private OrbitPalette colors;
    private int selected;
    ActivityOrbit(Context c){
        super(c);
        for(int i=0;i<ActivityMath.DAYS;i++){double a=Math.PI*2*(i+1)/ActivityMath.DAYS-Math.PI/2;xs[i]=(float)Math.cos(a);ys[i]=(float)Math.sin(a);}
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    void bind(int[] values,OrbitPalette p){
        counts=values;colors=p;int max=Math.max(1,TapeWidget.peak(counts));
        for(int i=0;i<lengths.length;i++){
            int n=counts==null?0:counts[i];
            lengths[i]=n==0?4f:(float)(9+27*Math.sqrt(n/(double)max));
        }
        invalidate();
    }
    void select(int offset){
        int next=ActivityMath.clampOffset(offset);
        if(next!=selected){selected=next;invalidate();}
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);if(colors==null||getWidth()==0||getHeight()==0)return;
        float scale=Math.min(getWidth(),getHeight())/324f,c=162f;
        canvas.save();canvas.translate((getWidth()-324*scale)/2,(getHeight()-324*scale)/2);canvas.scale(scale,scale);
        paint.setStyle(Paint.Style.FILL);paint.setColor(colors.soft);canvas.drawCircle(c,c,103,paint);
        paint.setStrokeCap(Paint.Cap.ROUND);
        int at=ActivityMath.DAYS-1-selected;
        for(int i=0;i<xs.length;i++){
            boolean focus=counts!=null&&i==at;
            paint.setColor(focus?colors.focus:counts==null||counts[i]==0?colors.quiet:colors.accent);
            paint.setStrokeWidth(focus?11f:7f);
            float x=xs[i],y=ys[i],r=145f,len=lengths[i];
            canvas.drawLine(c+x*(r-len),c+y*(r-len),c+x*r,c+y*r,paint);
            if(focus)canvas.drawCircle(c+x*154,c+y*154,4f,paint);
        }
        canvas.restore();
    }
}
