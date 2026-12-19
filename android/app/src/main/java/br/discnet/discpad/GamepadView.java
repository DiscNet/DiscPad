package br.discnet.discpad;

import android.content.Context;
import android.graphics.*;
import android.util.SparseArray;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

final class GamepadView extends View {
    private static final int BG=0xff111216, EDGE=0xff41434d, PANEL=0xff1c1d24,
        TEXT=0xffdddfe7, MUTED=0xff989aa6, ACTIVE=0xffbb9bff, ACTIVE_BG=0xff3c3052;
    private static final float W=1000,H=480, DL=132, DR=868, DY=190, LX=188, RX=812, SY=365;
    private static final int STICK_L=100, STICK_R=101, DPAD=102, LT=103, RT=104, EXIT=105,
        MOUSE=106, CLICK_L=107, CLICK_R=108;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PadConnection output;
    private final Runnable exit;
    private final SparseArray<Touch> fingers=new SparseArray<>();
    private float scale=1,offX,offY,mouseRemainderX,mouseRemainderY;
    private PadState state=PadState.NEUTRAL;
    private int mouseButtons, mouseOwner=-1;
    private long gestureStarted;
    private boolean gestureMoved,gestureTwo;
    private int gestureCount;
    private static final class Touch {
        int id; float x,y,originX,originY; long started;
        Touch(int id,float x,float y,long time) {
            this.id=id; this.x=this.originX=x; this.y=this.originY=y; this.started=time;
        }
    }
    GamepadView(Context c,PadConnection output,Runnable exit) {
        super(c); this.output=output; this.exit=exit;
        setFocusable(true); setKeepScreenOn(true);
        setContentDescription("Controle DiscPad");
        paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        neutralize(); scale=Math.min(w/W,h/H);
        if(scale<=0) scale=1;
        offX=(w-W*scale)/2; offY=(h-H*scale)/2;
    }
    private void fill(Canvas c,float l,float t,float r,float b,float radius,int color) {
        paint.setColor(color); paint.setStyle(Paint.Style.FILL); c.drawRoundRect(l,t,r,b,radius,radius,paint);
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
        text(c,name,x,y,17,on?ACTIVE:TEXT);
    }
    private void face(Canvas c,float x,float y,int bit,String glyph) {
        boolean on=held(bit); disk(c,x,y,34,on?ACTIVE_BG:PANEL,false);
        disk(c,x,y,34,on?ACTIVE:EDGE,true); text(c,glyph,x,y,30,on?ACTIVE:TEXT);
    }
    private void dpad(Canvas c) {
        disk(c,DL,DY,103,0xff17181e,false); disk(c,DL,DY,103,0xff292b35,true);
        pill(c,DL,DY-56,61,64,"▲",held(PadState.UP)); pill(c,DL,DY+56,61,64,"▼",held(PadState.DOWN));
        pill(c,DL-56,DY,64,61,"◀",held(PadState.LEFT)); pill(c,DL+56,DY,64,61,"▶",held(PadState.RIGHT));
        disk(c,DL,DY,17,0xff31323b,false);
    }
    private void stick(Canvas c,float x,float y,int vx,int vy) {
        disk(c,x,y,73,0xff15161c,false); disk(c,x,y,73,EDGE,true); disk(c,x,y,50,0xff31333c,true);
        paint.setColor(0xff30313a); paint.setStrokeWidth(1);
        c.drawLine(x-65,y,x+65,y,paint); c.drawLine(x,y-65,x,y+65,paint);
        float px=x+vx/32767f*43,py=y+vy/32767f*43;
        boolean on=vx!=0||vy!=0;
        disk(c,px,py,30,on?ACTIVE_BG:0xff2c2e37,false);
        disk(c,px,py,30,on?ACTIVE:0xff676976,true); disk(c,px,py,21,on?0xff6c528f:0xff383a45,false);
    }
    @Override protected void onDraw(Canvas c) {
        c.drawColor(BG); c.save(); c.translate(offX,offY); c.scale(scale,scale);
        pill(c,132,26,212,38,"L2",state.lt>0); pill(c,132,69,212,38,"L1",held(PadState.L1));
        pill(c,868,26,212,38,"R2",state.rt>0); pill(c,868,69,212,38,"R1",held(PadState.R1));
        text(c,"DiscPad",500,23,25,TEXT);
        disk(c,451,47,4,0xffa6dfab,false); text(c,"Conectado",503,47,13,MUTED);
        pill(c,325,76,105,38,"SHARE",held(PadState.SHARE));
        pill(c,675,76,105,38,"OPTIONS",held(PadState.OPTIONS));
        pill(c,500,76,136,33,"Desconectar",false);
        fill(c,286,111,714,315,20,0xff1c1d24);
        outline(c,286,111,714,315,20,mouseOwner>=0?ACTIVE:EDGE);
        for(int i=0;i<9;i++) for(int j=0;j<4;j++) disk(c,324+i*44,140+j*46,1.5f,0xff393b44,false);
        text(c,"TOUCHPAD",500,201,19,TEXT);
        text(c,"Deslize para mover • toque para clicar",500,228,12,MUTED);
        pill(c,393,341,210,43,"Clique esquerdo",(mouseButtons&1)!=0);
        pill(c,607,341,210,43,"Clique direito",(mouseButtons&2)!=0);
        dpad(c); disk(c,DR,DY,103,0xff17181e,false); disk(c,DR,DY,103,0xff292b35,true);
        face(c,DR,DY-57,PadState.NORTH,"△"); face(c,DR+57,DY,PadState.EAST,"○");
        face(c,DR-57,DY,PadState.WEST,"□"); face(c,DR,DY+57,PadState.SOUTH,"×");
        stick(c,LX,SY,state.lx,state.ly); stick(c,RX,SY,state.rx,state.ry);
        pill(c,90,447,104,43,"L3",held(PadState.L3)); pill(c,910,447,104,43,"R3",held(PadState.R3));
        pill(c,500,416,100,43,"HOME",held(PadState.HOME));
        pill(c,500,462,100,30,"TOUCH",held(PadState.AUX)); c.restore();
    }
    private static boolean rect(float x,float y,float cx,float cy,float w,float h) {
        return Math.abs(x-cx)<=w/2 && Math.abs(y-cy)<=h/2;
    }
    private static boolean circle(float x,float y,float cx,float cy,float r) { return Math.hypot(x-cx,y-cy)<=r; }
    private int hit(float x,float y) {
        if(rect(x,y,500,76,138,35))return EXIT;
        if(rect(x,y,132,26,218,41))return LT;
        if(rect(x,y,868,26,218,41))return RT;
        if(rect(x,y,132,69,218,42))return PadState.L1;
        if(rect(x,y,868,69,218,42))return PadState.R1;
        if(rect(x,y,325,76,110,42))return PadState.SHARE;
        if(rect(x,y,675,76,110,42))return PadState.OPTIONS;
        if(rect(x,y,500,213,428,204))return MOUSE;
        if(rect(x,y,393,341,210,46))return CLICK_L;
        if(rect(x,y,607,341,210,46))return CLICK_R;
        if(circle(x,y,DL,DY,104))return DPAD;
        if(circle(x,y,DR,DY-57,39))return PadState.NORTH;
        if(circle(x,y,DR+57,DY,39))return PadState.EAST;
        if(circle(x,y,DR-57,DY,39))return PadState.WEST;
        if(circle(x,y,DR,DY+57,39))return PadState.SOUTH;
        if(circle(x,y,LX,SY,85))return STICK_L;
        if(circle(x,y,RX,SY,85))return STICK_R;
        if(rect(x,y,90,447,108,47))return PadState.L3;
        if(rect(x,y,910,447,108,47))return PadState.R3;
        if(rect(x,y,500,416,105,47))return PadState.HOME;
        if(rect(x,y,500,462,105,33))return PadState.AUX;
        return -1;
    }
    private float x(MotionEvent e,int i) {return (e.getX(i)-offX)/scale;}
    private float y(MotionEvent e,int i) {return (e.getY(i)-offY)/scale;}
    private void moveMouse(float dx,float dy) {
        mouseRemainderX+=dx*1.8f; mouseRemainderY+=dy*1.8f;
        int mx=(int)mouseRemainderX,my=(int)mouseRemainderY;
        mouseRemainderX-=mx; mouseRemainderY-=my; output.mouseMove(mx,my);
    }
    private int countMouse() {
        int n=0; for(int i=0;i<fingers.size();i++)if(fingers.valueAt(i).id==MOUSE)n++;
        return n;
    }
    private void chooseMouseOwner() {
        mouseOwner=-1;
        for(int i=0;i<fingers.size();i++) if(fingers.valueAt(i).id==MOUSE) {mouseOwner=fingers.keyAt(i);break;}
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        int action=e.getActionMasked(),idx=e.getActionIndex(),pid=e.getPointerId(idx);
        if(action==MotionEvent.ACTION_CANCEL){neutralize();return true;}
        // A new gesture must never inherit stale pointer IDs from an interrupted gesture.
        if(action==MotionEvent.ACTION_DOWN){fingers.clear();mouseOwner=-1;gestureCount=0;}
        for(int i=fingers.size()-1;i>=0;i--) {
            if(e.findPointerIndex(fingers.keyAt(i))<0) {
                if(fingers.keyAt(i)==mouseOwner){mouseOwner=-1;gestureMoved=true;}
                fingers.removeAt(i);
            }
        }
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN) {
            float px=x(e,idx),py=y(e,idx);int target=hit(px,py);
            if(target>=0) {
                if(target==MOUSE) {
                    if(countMouse()==0){gestureStarted=e.getEventTime();gestureMoved=false;gestureTwo=false;gestureCount=0;mouseOwner=pid;mouseRemainderX=mouseRemainderY=0;}
                    gestureCount++;gestureTwo|=gestureCount>=2;
                }
                fingers.put(pid,new Touch(target,px,py,e.getEventTime()));
                if(target!=MOUSE)performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            }
        }
        if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP) {
            for(int i=0;i<e.getPointerCount();i++){
                int id=e.getPointerId(i);Touch t=fingers.get(id);if(t==null)continue;
                float px=x(e,i),py=y(e,i);
                if(t.id==MOUSE){
                    if(Math.hypot(px-t.originX,py-t.originY)>8)gestureMoved=true;
                    if(id==mouseOwner&&countMouse()==1&&gestureMoved)moveMouse(px-t.x,py-t.y);
                }
                t.x=px;t.y=py;
            }
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP) {
            Touch t=fingers.get(pid);fingers.remove(pid);
            if(t!=null&&t.id==EXIT&&hit(t.x,t.y)==EXIT){neutralize();exit.run();return true;}
            if(t!=null&&t.id==MOUSE){
                if(pid==mouseOwner)chooseMouseOwner();
                if(countMouse()==0){
                    if(!gestureMoved&&e.getEventTime()-gestureStarted<300&&gestureCount<=2){
                        output.mouseTap(gestureTwo);performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    }
                    mouseOwner=-1;gestureCount=0;
                }
            }
            if(action==MotionEvent.ACTION_UP){fingers.clear();mouseOwner=-1;}
        }
        recompute();return true;
    }
    private void recompute(){
        int mask=0,lx=0,ly=0,rx=0,ry=0,lt=0,rt=0,mb=0;
        boolean leftOwned=false,rightOwned=false,dpadOwned=false;
        for(int i=0;i<fingers.size();i++){
            Touch t=fingers.valueAt(i);
            if(t.id>=0&&t.id<16) mask|=1<<t.id;
            else if(t.id==LT)lt=255;else if(t.id==RT)rt=255;
            else if(t.id==CLICK_L)mb|=1;else if(t.id==CLICK_R)mb|=2;
            else if(t.id==DPAD&&!dpadOwned){
                dpadOwned=true;float dx=t.x-DL,dy=t.y-DY,mag=(float)Math.hypot(dx,dy);
                if(mag>24){
                    if(dx/mag>.39f)mask|=1<<PadState.RIGHT;if(dx/mag<-.39f)mask|=1<<PadState.LEFT;
                    if(dy/mag>.39f)mask|=1<<PadState.DOWN;if(dy/mag<-.39f)mask|=1<<PadState.UP;
                }
            } else if((t.id==STICK_L&&!leftOwned)||(t.id==STICK_R&&!rightOwned)){
                // Relative origin under the thumb. Touching the edge alone is neutral.
                float dx=t.x-t.originX,dy=t.y-t.originY,mag=(float)Math.hypot(dx,dy);
                float strength=Math.max(0,Math.min(1,(mag-10)/53));
                int ax=mag>0?PadState.axis(dx/mag*strength):0,ay=mag>0?PadState.axis(dy/mag*strength):0;
                if(t.id==STICK_L){lx=ax;ly=ay;leftOwned=true;}else{rx=ax;ry=ay;rightOwned=true;}
            }
        }
        state=new PadState(mask,lx,ly,rx,ry,lt,rt);mouseButtons=mb;
        output.update(state);output.mouseButtons(mb);invalidate();
    }
    void neutralize(){
        fingers.clear();mouseOwner=-1;gestureCount=0;gestureMoved=true;
        state=PadState.NEUTRAL;mouseButtons=0;output.resetInputs();invalidate();
    }
    @Override protected void onDetachedFromWindow(){neutralize();super.onDetachedFromWindow();}
}
