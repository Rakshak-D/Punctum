package io.activitytape.widget;

import android.graphics.*;

final class OrbitArt {
    private OrbitArt(){}
    static Bitmap ring(int[] counts,int offset,OrbitPalette colors){
        final int size=324;final float c=size/2f;
        Bitmap bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(colors.soft);canvas.drawCircle(c,c,103,paint);
        int peak=Math.max(1,TapeWidget.peak(counts));
        int selected=ActivityMath.DAYS-1-ActivityMath.clampOffset(offset);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for(int i=0;i<ActivityMath.DAYS;i++){
            // The first day is clockwise from 12 o'clock; the latest is at 12.
            double a=Math.PI*2*(i+1)/ActivityMath.DAYS-Math.PI/2;
            float x=(float)Math.cos(a),y=(float)Math.sin(a);
            int n=counts==null?0:counts[i];
            float r=145f,len=n==0?4f:(float)(9+27*Math.sqrt(n/(double)peak));
            paint.setColor(counts==null||n==0?colors.quiet:colors.accent);
            if(counts!=null&&i==selected)paint.setColor(colors.focus);
            paint.setStrokeWidth(i==selected&&counts!=null?11f:7f);
            canvas.drawLine(c+x*(r-len),c+y*(r-len),c+x*r,c+y*r,paint);
            if(counts!=null&&i==selected){paint.setColor(colors.focus);canvas.drawCircle(c+x*154,c+y*154,4f,paint);}
        }
        return bitmap;
    }
    static Bitmap trace(int[] counts,int offset,OrbitPalette colors){
        final int w=720,h=148;final float slot=w/(float)ActivityMath.DAYS;
        Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        if(counts==null)return bitmap;
        int peak=Math.max(1,TapeWidget.peak(counts)),selected=ActivityMath.DAYS-1-ActivityMath.clampOffset(offset);
        float[] ys=new float[ActivityMath.DAYS];
        for(int i=0;i<ActivityMath.DAYS;i++)ys[i]=h-20f-98f*(float)Math.sqrt(counts[i]/(double)peak);
        Path path=new Path();path.moveTo(slot/2,ys[0]);
        for(int i=1;i<ActivityMath.DAYS;i++){
            float x0=(i-.5f)*slot,x1=(i+.5f)*slot,mid=(x0+x1)/2;
            path.cubicTo(mid,ys[i-1],mid,ys[i],x1,ys[i]);
        }
        paint.setColor(OrbitPalette.alpha(colors.accent,100));paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(path,paint);paint.setStyle(Paint.Style.FILL);
        for(int i=0;i<ActivityMath.DAYS;i++){
            float x=(i+.5f)*slot;
            paint.setColor(counts[i]==0?colors.quiet:colors.accent);canvas.drawCircle(x,ys[i],counts[i]==0?3.8f:5.8f,paint);
        }
        float x=(selected+.5f)*slot,y=ys[selected];
        paint.setColor(colors.surface);canvas.drawCircle(x,y,11,paint);
        paint.setColor(colors.focus);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3);canvas.drawCircle(x,y,9,paint);
        paint.setStyle(Paint.Style.FILL);canvas.drawCircle(x,y,4.8f,paint);
        return bitmap;
    }
}
