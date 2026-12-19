package br.discnet.discpad;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class PadState {
    static final int SOUTH=0, EAST=1, WEST=2, NORTH=3,
        L1=4, R1=5, SHARE=6, OPTIONS=7, L3=8, R3=9, HOME=10, AUX=11,
        UP=12, DOWN=13, LEFT=14, RIGHT=15;
    static final int SIZE=21;
    static final PadState NEUTRAL = new PadState(0,0,0,0,0,0,0);
    final int buttons, lx, ly, rx, ry, lt, rt;
    PadState(int buttons, int lx, int ly, int rx, int ry, int lt, int rt) {
        this.buttons=buttons; this.lx=lx; this.ly=ly; this.rx=rx;
        this.ry=ry; this.lt=lt; this.rt=rt;
    }
    static int axis(float v) {
        return Math.round(32767f * Math.max(-1f, Math.min(1f, v)));
    }
    byte[] encode() { return encode(0,0,0,0,0); }
    byte[] encode(int dx,int dy,int mouse,int leftTaps,int rightTaps) {
        return ByteBuffer.allocate(SIZE).order(ByteOrder.BIG_ENDIAN)
            .putInt(buttons & 0xffff).putShort((short)lx).putShort((short)ly)
            .putShort((short)rx).putShort((short)ry).put((byte)lt).put((byte)rt)
            .putShort((short)dx).putShort((short)dy).put((byte)mouse)
            .put((byte)leftTaps).put((byte)rightTaps).array();
    }
}
