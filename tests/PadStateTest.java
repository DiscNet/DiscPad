package br.discnet.discpad;

import java.util.Arrays;

public final class PadStateTest {
    public static void main(String[] args) {
        PadState state = new PadState(0x8021, -1234, 32767, -20, 10, 255, 37);
        byte[] expected = {0, 0, (byte)0x80, 0x21, (byte)0xfb, 0x2e, 0x7f, (byte)0xff,
                           (byte)0xff, (byte)0xec, 0, 10, (byte)0xff, 37, 0, 12, (byte)0xff, (byte)0xf9, 1, 0, 1};
        if (!Arrays.equals(expected, state.encode(12,-7,1,0,1))) throw new AssertionError("Wire format");
        if (!Arrays.equals(new byte[21], PadState.NEUTRAL.encode())) throw new AssertionError("Neutral");
        if (PadState.axis(-2) != -32767 || PadState.axis(2) != 32767)
            throw new AssertionError("Axis bounds");
        System.out.println("Android wire-format tests passed");
    }
}
