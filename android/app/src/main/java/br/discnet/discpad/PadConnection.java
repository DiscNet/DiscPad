package br.discnet.discpad;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class PadConnection implements PadOutput {
    interface Listener {
        void connected(PadConnection session);
        void ended(PadConnection session, String message);
    }
    private final String host, code;
    private final int port;
    private final Listener listener;
    private final AtomicReference<PadState> state = new AtomicReference<>(PadState.NEUTRAL);
    private volatile boolean stopped;
    private int dx,dy,mouseButtons,leftTaps,rightTaps,sentMouseButtons;
    @Override public synchronized void mouseMove(int x,int y) {
        dx=Math.max(-32767,Math.min(32767,dx+x));
        dy=Math.max(-32767,Math.min(32767,dy+y));
    }
    @Override public synchronized void mouseButtons(int buttons) {
        int missed=mouseButtons & ~buttons & ~sentMouseButtons;
        if((missed&1)!=0) mouseTap(false);
        if((missed&2)!=0) mouseTap(true);
        mouseButtons=buttons&3;
    }
    @Override public synchronized void mouseTap(boolean right) {
        if(right) rightTaps=Math.min(4,rightTaps+1);
        else leftTaps=Math.min(4,leftTaps+1);
    }
    @Override public synchronized void resetInputs() {
        state.set(PadState.NEUTRAL);
        dx=dy=mouseButtons=leftTaps=rightTaps=sentMouseButtons=0;
    }
    private synchronized byte[] frame() {
        byte[] data=state.get().encode(dx,dy,mouseButtons,leftTaps,rightTaps);
        sentMouseButtons=mouseButtons;
        dx=dy=leftTaps=rightTaps=0;
        return data;
    }
    private volatile Socket socket;
    private Thread thread;
    PadConnection(String host, int port, String code, Listener listener) {
        this.host=host; this.port=port; this.code=code; this.listener=listener;
    }
    synchronized void start() {
        if (thread != null) return;
        thread=new Thread(this::run, "DiscPad-network");
        thread.start();
    }
    @Override public void update(PadState s) { state.set(s); }
    private void run() {
        String message="Desconectado";
        try (Socket s = new Socket()) {
            socket=s;
            if (stopped) return;
            s.connect(new InetSocketAddress(host,port), 3500);
            s.setTcpNoDelay(true);
            s.setSoTimeout(3500);
            DataInputStream input=new DataInputStream(s.getInputStream());
            OutputStream output=s.getOutputStream();
            byte[] hello=new byte[20];
            input.readFully(hello);
            if (!new String(hello,0,4,StandardCharsets.US_ASCII).equals("DP01"))
                throw new IOException("Receptor incompatível.");
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(code.getBytes(StandardCharsets.US_ASCII),"HmacSHA256"));
            // DP02 is negotiated inside the authenticated challenge.
            hello[3]=(byte)'2';
            output.write(mac.doFinal(hello));
            output.flush();
            if(input.readUnsignedByte()!=1) throw new IOException("Código incorreto ou receptor antigo. Atualize o receiver DiscPad.");
            s.setSoTimeout(1800);
            if(stopped) return;
            listener.connected(this);
            // A full snapshot at 60 Hz. Receiver confirms periodically so a lost
            // connection is detected even when the phone is idle.
            long next=System.nanoTime();
            int frames=0;
            while(!stopped) {
                output.write(frame());
                if(++frames==30) {
                    if(input.readUnsignedByte()!=2) throw new IOException("Resposta inválida.");
                    frames=0;
                }
                next+=16_666_667L;
                long wait=next-System.nanoTime();
                if(wait>0) Thread.sleep(wait/1_000_000L, (int)(wait%1_000_000L));
                else if(wait < -50_000_000L) next=System.nanoTime();
            }
        } catch(Exception e) {
            if(!stopped) {
                if(e instanceof SocketTimeoutException) message="O receptor não respondeu.";
                else if(e instanceof ConnectException) message="Conexão recusada. Verifique o IP e o receptor.";
                else if(e instanceof UnknownHostException) message="Endereço do receptor inválido.";
                else message=e.getMessage()==null?"Conexão interrompida.":e.getMessage();
            }
        } finally {
            resetInputs();
            socket=null;
            listener.ended(this,message);
        }
    }
    @Override public void close() {
        stopped=true;
        resetInputs();
        Socket s=socket;
        if(s!=null) try { s.close(); } catch(IOException ignored) {}
        Thread t=thread;
        if(t!=null) t.interrupt();
    }
}
