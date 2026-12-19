package br.discnet.discpad;

import android.content.Context;
import android.graphics.*;
import android.util.SparseArray;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

final class GamepadView extends View {
    interface Output { void update(PadState state); }
    private static final int BG=0xff111216, EDGE=0xff41434d,
        PANEL=0xff1c1d24, TEXT=0xffdddfe7, MUTED=0xff989aa6, ACTIVE=0xffbb9bff,
        ACTIVE_BG=0xff3c3052;
    private static final float W=1000,H=480;
    private static final int STICK_L=100, STICK_R=101, DPAD=102, LT=103, RT=104, EXIT=105;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Output output;
    private final Runnable exit;
    private final SparseArray<Touch> fingers=new SparseArray<>();
    private float scale=1,offX,offY;
    private PadState state=PadState.NEUTRAL;
    private static final class Touch {
        int id;
        float x,y;
        Touch(int id,float x,float y) { this.id=id; this.x=x; this.y=y; }
    }
    GamepadView(Context c,Output output,Runnable exit) {
        super(c); this.output=output; this.exit=exit;
        setFocusable(true); setKeepScreenOn(true);
        setContentDescription("Controle DiscPad");
        paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        scale=Math.min(w/W,h/H);
        if(scale<=0) scale=1;
        offX=(w-W*scale)/2; offY=(h-H*scale)/2;
    }
    private void fill(Canvas c, float l,float t,float r,float b,float radius,int color) {
        paint.setColor(color); paint.setStyle(Paint.Style.FILL);
        c.drawRoundRect(l,t,r,b,radius,radius,paint);
    }
    private void outline(Canvas c,float l,float t,float r,float b,float radius,int color) {
        paint.setColor(color); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.5f);
        c.drawRoundRect(l,t,r,b,radius,radius,paint); paint.setStyle(Paint.Style.FILL);
    }
    private void text(Canvas c,String s,float x,float y,float size,int color) {
        paint.setTextSize(size); paint.setTextAlign(Paint.Align.CENTER); paint.setColor(color);
        c.drawText(s,x,y-(paint.ascent()+paint.descent())/2,paint);
    }
    private void disk(Canvas c,float x,float y,float radius,int color,boolean stroke) {
        paint.setColor(color); paint.setStyle(stroke?Paint.Style.STROKE:Paint.Style.FILL);
        paint.setStrokeWidth(1.5f); c.drawCircle(x,y,radius,paint); paint.setStyle(Paint.Style.FILL);
    }
    private boolean held(int bit) { return (state.buttons & (1<<bit))!=0; }
    private void pill(Canvas c,float x,float y,float w,float h,String name,boolean on) {
        fill(c,x-w/2,y-h/2,x+w/2,y+h/2,13,on?ACTIVE_BG:PANEL);
        outline(c,x-w/2,y-h/2,x+w/2,y+h/2,13,on?ACTIVE:EDGE);
        text(c,name,x,y,18,on?ACTIVE:TEXT);
    }
    private void face(Canvas c,float x,float y,int bit,String glyph) {
        boolean on=held(bit);
        disk(c,x,y,33,on?ACTIVE_BG:PANEL,false);
        disk(c,x,y,33,on?ACTIVE:EDGE,true);
        text(c,glyph,x,y,32,on?ACTIVE:TEXT);
    }
    private void dpad(Canvas c) {
        disk(c,146,246,110,0xff17181e,false);
        disk(c,146,246,110,0xff292b35,true);
        pill(c,146,191,62,66,"▲",held(PadState.UP));
        pill(c,146,301,62,66,"▼",held(PadState.DOWN));
        pill(c,91,246,66,62,"◀",held(PadState.LEFT));
        pill(c,201,246,66,62,"▶",held(PadState.RIGHT));
        disk(c,146,246,17,0xff31323b,false);
    }
    private void stick(Canvas c,float x,float y,int vx,int vy,String label) {
        disk(c,x,y,76,0xff15161c,false);
        disk(c,x,y,76,EDGE,true);
        disk(c,x,y,55,0xff31333c,true);
        paint.setColor(0xff30313a); paint.setStrokeWidth(1);
        c.drawLine(x-66,y,x+66,y,paint); c.drawLine(x,y-66,x,y+66,paint);
        float px=x+vx/32767f*47,py=y+vy/32767f*47;
        boolean on=vx!=0||vy!=0;
        disk(c,px,py,31,on?ACTIVE_BG:0xff2c2e37,false);
        disk(c,px,py,31,on?ACTIVE:0xff676976,true);
        disk(c,px,py,22,on?0xff6c528f:0xff383a45,false);
        text(c,label,x,y-92,13,MUTED);
    }
    @Override protected void onDraw(Canvas c) {
        c.drawColor(BG); c.save(); c.translate(offX,offY); c.scale(scale,scale);
        pill(c,146,39,202,46,"L2",state.lt>0);
        pill(c,146,99,202,46,"L1",held(PadState.L1));
        pill(c,854,39,202,46,"R2",state.rt>0);
        pill(c,854,99,202,46,"R1",held(PadState.R1));
        text(c,"DiscPad",500,29,27,TEXT);
        disk(c,458,55,4,0xffa6dfab,false); text(c,"Conectado",509,55,13,MUTED);
        pill(c,500,96,136,36,"Desconectar",false);
        pill(c,415,156,110,42,"SHARE",held(PadState.SHARE));
        pill(c,585,156,110,42,"OPTIONS",held(PadState.OPTIONS));
        pill(c,500,215,164,55,"TOUCH",held(PadState.AUX));
        dpad(c);
        disk(c,854,246,110,0xff17181e,false); disk(c,854,246,110,0xff292b35,true);
        face(c,854,186,PadState.NORTH,"△");
        face(c,914,246,PadState.EAST,"○");
        face(c,794,246,PadState.WEST,"□");
        face(c,854,306,PadState.SOUTH,"×");
        stick(c,342,354,state.lx,state.ly,"ANALÓGICO E");
        stick(c,658,354,state.rx,state.ry,"ANALÓGICO D");
        disk(c,500,338,34,held(PadState.HOME)?ACTIVE_BG:PANEL,false);
        disk(c,500,338,34,held(PadState.HOME)?ACTIVE:EDGE,true);
        text(c,"HOME",500,338,13,held(PadState.HOME)?ACTIVE:TEXT);
        pill(c,342,453,94,40,"L3",held(PadState.L3));
        pill(c,658,453,94,40,"R3",held(PadState.R3));
        c.restore();
    }
    private static boolean rect(float x,float y,float cx,float cy,float w,float h) {
        return Math.abs(x-cx)<=w/2 && Math.abs(y-cy)<=h/2;
    }
    private static boolean circle(float x,float y,float cx,float cy,float r) {
        return Math.hypot(x-cx,y-cy)<=r;
    }
    private int hit(float x,float y) {
        if(rect(x,y,500,96,140,44))return EXIT;
        if(rect(x,y,146,39,210,52))return LT;
        if(rect(x,y,854,39,210,52))return RT;
        if(rect(x,y,146,99,210,52))return PadState.L1;
        if(rect(x,y,854,99,210,52))return PadState.R1;
        if(rect(x,y,415,156,116,48))return PadState.SHARE;
        if(rect(x,y,585,156,116,48))return PadState.OPTIONS;
        if(rect(x,y,500,215,170,62))return PadState.AUX;
        if(circle(x,y,146,246,112))return DPAD;
        if(circle(x,y,854,186,39))return PadState.NORTH;
        if(circle(x,y,914,246,39))return PadState.EAST;
        if(circle(x,y,794,246,39))return PadState.WEST;
        if(circle(x,y,854,306,39))return PadState.SOUTH;
        if(circle(x,y,342,354,83))return STICK_L;
        if(circle(x,y,658,354,83))return STICK_R;
        if(circle(x,y,500,338,40))return PadState.HOME;
        if(rect(x,y,342,453,102,46))return PadState.L3;
        if(rect(x,y,658,453,102,46))return PadState.R3;
        return -1;
    }
    private float x(MotionEvent e,int i) { return (e.getX(i)-offX)/scale; }
    private float y(MotionEvent e,int i) { return (e.getY(i)-offY)/scale; }
    @Override public boolean onTouchEvent(MotionEvent e) {
        int action=e.getActionMasked(), idx=e.getActionIndex();
        if(action==MotionEvent.ACTION_CANCEL) { neutralize(); return true; }
        if(action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_POINTER_DOWN) {
            float x=x(e,idx),y=y(e,idx); int target=hit(x,y);
            if(target>=0) {
                fingers.put(e.getPointerId(idx),new Touch(target,x,y));
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            }
        }
        if(action==MotionEvent.ACTION_MOVE || action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_POINTER_UP) {
            for(int i=0;i<e.getPointerCount();i++) {
                Touch t=fingers.get(e.getPointerId(i));
                if(t!=null) { t.x=x(e,i);t.y=y(e,i); }
            }
        }
        if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_POINTER_UP) {
            int pointer=e.getPointerId(idx); Touch t=fingers.get(pointer);
            fingers.remove(pointer);
            if(t!=null && t.id==EXIT && hit(t.x,t.y)==EXIT) { neutralize(); exit.run(); return true; }
            if(action==MotionEvent.ACTION_UP) fingers.clear();
        }
        recompute(); return true;
    }
    private void recompute() {
        int mask=0,lx=0,ly=0,rx=0,ry=0,lt=0,rt=0;
        boolean leftOwned=false,rightOwned=false,dpadOwned=false;
        for(int i=0;i<fingers.size();i++) {
            Touch t=fingers.valueAt(i);
            if(t.id>=0 && t.id<16) mask|=1<<t.id;
            else if(t.id==LT) lt=255;
            else if(t.id==RT) rt=255;
            else if(t.id==DPAD && !dpadOwned) {
                dpadOwned=true;
                float dx=t.x-146,dy=t.y-246, mag=(float)Math.hypot(dx,dy);
                if(mag>19) {
                    if(dx/mag>.38f) mask|=1<<PadState.RIGHT;
                    if(dx/mag<-.38f) mask|=1<<PadState.LEFT;
                    if(dy/mag>.38f) mask|=1<<PadState.DOWN;
                    if(dy/mag<-.38f) mask|=1<<PadState.UP;
                }
            } else if((t.id==STICK_L && !leftOwned)||(t.id==STICK_R && !rightOwned)) {
                float dx=t.x-(t.id==STICK_L?342:658),dy=t.y-354;
                float mag=(float)Math.hypot(dx,dy);
                float strength=Math.max(0,Math.min(1,(mag-6)/62));
                int ax=mag>0?PadState.axis(dx/mag*strength):0;
                int ay=mag>0?PadState.axis(dy/mag*strength):0;
                if(t.id==STICK_L){lx=ax;ly=ay;leftOwned=true;}
                else {rx=ax;ry=ay;rightOwned=true;}
            }
        }
        state=new PadState(mask,lx,ly,rx,ry,lt,rt); output.update(state); invalidate();
    }
    void neutralize() { fingers.clear(); state=PadState.NEUTRAL; output.update(state); invalidate(); }
    @Override protected void onDetachedFromWindow(){neutralize();super.onDetachedFromWindow();}
}
