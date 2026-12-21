package br.discnet.discpad;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

public final class HidReportsTest {
    static void check(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
    public static void main(String[] args) {
        byte[] neutral=HidReports.gamepad(PadState.NEUTRAL);
        check(neutral.length==13&&neutral[2]==8,"Neutral hat");
        neutral[2]=0;
        check(Arrays.equals(neutral,new byte[13]),"Neutral buttons and axes");
        int b=(1<<PadState.SOUTH)|(1<<PadState.WEST)|(1<<PadState.UP)|(1<<PadState.RIGHT);
        ByteBuffer report=ByteBuffer.wrap(HidReports.gamepad(new PadState(b,-32767,32767,123,-456,255,21)))
            .order(ByteOrder.LITTLE_ENDIAN);
        check((report.getShort()&0xffff)==0x309,"Buttons and both digital triggers");
        check(report.get()==1,"Up-right hat");
        check(report.getShort()==-32767&&report.getShort()==32767&&report.getShort()==123&&report.getShort()==-456,"Axes");
        check((report.get()&255)==255&&(report.get()&255)==21,"Triggers");
        check(HidReports.hat((1<<PadState.LEFT)|(1<<PadState.RIGHT))==8,"Opposite directions");
        check(Arrays.equals(HidReports.mouse(3,12,-7),new byte[]{3,12,0,-7,-1}),"Mouse");
        // Read the short HID descriptor items and sum all Input payload bits per report.
        byte[] descriptor=HidReports.descriptor();
        int size=0,count=0,id=0;
        Map<Integer,Integer> bits=new HashMap<>();
        for(int i=0;i<descriptor.length;) {
            int item=descriptor[i++]&255;
            int len=item&3;if(len==3)len=4;
            int value=0;
            for(int j=0;j<len;j++)value|=(descriptor[i++]&255)<<(j*8);
            switch(item&0xfc) {
                case 0x74: size=value;break;
                case 0x94: count=value;break;
                case 0x84: id=value;break;
                case 0x80: bits.merge(id,size*count,Integer::sum);break;
                default:break;
            }
        }
        check(bits.get(HidReports.GAMEPAD)==13*8,"Gamepad descriptor length");
        check(bits.get(HidReports.MOUSE)==5*8,"Mouse descriptor length");
        System.out.println("Bluetooth HID report tests passed");
    }
}
