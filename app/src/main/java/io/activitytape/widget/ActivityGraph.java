package io.activitytape.widget;

import android.content.Context;
import android.graphics.*;
import android.view.*;

// A retained graph: the path and point positions are computed once per data update.
// Selection updates only invalidate the canvas. No Bitmap allocations or layout rebuilds.
final class ActivityGraph extends View {
    interface Listener {
        void preview(int offset);
        void finish(int offset);
        void cancel();
        void chooseDate();
    }
    private static final float W=720,H=148,SLOT=W/ActivityMath.DAYS;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curve=new Path();
    private final float[] ys=new float[ActivityMath.DAYS];
    private final int slop;
    private OrbitPalette colors;
    private int[] counts;
    private int selected;
    private Listener listener;
    private float startX,startY;
    private boolean dragging,touchClick;
    ActivityGraph(Context c){
        super(c);slop=ViewConfiguration.get(c).getScaledTouchSlop();
        setClickable(true);setFocusable(true);
    }
    void bind(int[] values,OrbitPalette palette){
        counts=values;colors=palette;curve.reset();
        if(values!=null){
            int peak=Math.max(1,TapeWidget.peak(values));
            for(int i=0;i<values.length;i++)ys[i]=H-20f-98f*(float)Math.sqrt(values[i]/(double)peak);
            curve.moveTo(SLOT/2,ys[0]);
            for(int i=1;i<values.length;i++){
                float a=(i-.5f)*SLOT,b=(i+.5f)*SLOT,mid=(a+b)/2;
                curve.cubicTo(mid,ys[i-1],mid,ys[i],b,ys[i]);
            }
        }
        invalidate();
    }
    void listen(Listener l){listener=l;}
    void select(int offset){
        int next=ActivityMath.clampOffset(offset);
        if(next!=selected){selected=next;invalidate();}
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        if(counts==null||colors==null||getWidth()==0||getHeight()==0)return;
        canvas.save();canvas.scale(getWidth()/W,getHeight()/H);
        paint.setColor(OrbitPalette.alpha(colors.accent,115));paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(curve,paint);paint.setStyle(Paint.Style.FILL);
        for(int i=0;i<counts.length;i++){
            paint.setColor(counts[i]==0?colors.quiet:colors.accent);
            canvas.drawCircle((i+.5f)*SLOT,ys[i],counts[i]==0?3.8f:5.8f,paint);
        }
        int i=ActivityMath.DAYS-1-selected;float x=(i+.5f)*SLOT,y=ys[i];
        paint.setColor(colors.surface);canvas.drawCircle(x,y,11,paint);
        paint.setColor(colors.focus);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3);
        canvas.drawCircle(x,y,9,paint);paint.setStyle(Paint.Style.FILL);canvas.drawCircle(x,y,4.8f,paint);
        canvas.restore();
    }
    private int at(float x){return Journal.offsetAt(x,getWidth());}
    @Override public boolean onTouchEvent(android.view.MotionEvent e){
        if(counts==null||listener==null)return super.onTouchEvent(e);
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:startX=e.getX();startY=e.getY();dragging=false;return true;
            case MotionEvent.ACTION_MOVE:
                float dx=e.getX()-startX,dy=e.getY()-startY;
                if(!dragging&&Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.1f){
                    dragging=true;getParent().requestDisallowInterceptTouchEvent(true);
                }
                if(dragging)listener.preview(at(e.getX()));
                return true;
            case MotionEvent.ACTION_UP:
                getParent().requestDisallowInterceptTouchEvent(false);
                if(dragging||Math.abs(e.getY()-startY)<=slop){
                    listener.finish(at(e.getX()));
                    if(!dragging){touchClick=true;performClick();touchClick=false;}
                }else listener.cancel();
                dragging=false;return true;
            case MotionEvent.ACTION_CANCEL:getParent().requestDisallowInterceptTouchEvent(false);dragging=false;listener.cancel();return true;
            default:return true;
        }
    }
    @Override public boolean performClick(){
        super.performClick();
        if(!touchClick&&listener!=null)listener.chooseDate();
        return true;
    }
    @Override public boolean onKeyDown(int key,KeyEvent event){
        if(listener!=null&&counts!=null&&(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT)){
            listener.finish(ActivityMath.clampOffset(selected+(key==KeyEvent.KEYCODE_DPAD_LEFT?1:-1)));return true;
        }
        return super.onKeyDown(key,event);
    }
}
