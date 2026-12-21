package br.discnet.discpad;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

/** Android 9+ system HID peripheral, no receiver app required on the host. */
final class HidPadConnection implements PadOutput {
    interface Listener {
        void ready(HidPadConnection source);
        void connected(HidPadConnection source);
        void ended(HidPadConnection source,String reason);
    }
    private final Context context;
    private final BluetoothAdapter adapter;
    private final Listener listener;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private BluetoothHidDevice hid;
    private BluetoothDevice host, selected;
    private boolean closed, registered, registrationRequested;
    private byte[] last=HidReports.gamepad(PadState.NEUTRAL);
    private int mouse;
    private int failures;
    HidPadConnection(Context context,BluetoothAdapter adapter,Listener listener) {
        this.context=context;this.adapter=adapter;this.listener=listener;
    }
    void start() {
        try {
            if(!adapter.getProfileProxy(context,service,BluetoothProfile.HID_DEVICE))
                fail("Este aparelho não disponibiliza Bluetooth HID Device.");
            else handler.postDelayed(()->{
                if(!closed&&!registered) fail("Bluetooth HID indisponível neste aparelho.");
            },10000);
        } catch(RuntimeException e) { fail("Não foi possível iniciar Bluetooth HID."); }
    }
    private final BluetoothProfile.ServiceListener service=new BluetoothProfile.ServiceListener(){
        @Override public void onServiceConnected(int profile,BluetoothProfile proxy) {
            handler.post(()->{
                if(closed) { adapter.closeProfileProxy(profile,proxy);return; }
                hid=(BluetoothHidDevice)proxy;
                try {
                    BluetoothHidDeviceAppSdpSettings sdp=new BluetoothHidDeviceAppSdpSettings(
                        "DiscPad","Gamepad e mouse","DiscNet",BluetoothHidDevice.SUBCLASS2_GAMEPAD,
                        HidReports.descriptor());
                    registrationRequested=hid.registerApp(sdp,null,null,handler::post,callback);
                    if(!registrationRequested) fail("O sistema recusou o perfil HID.");
                } catch(RuntimeException e) { fail("Perfil HID indisponível."); }
            });
        }
        @Override public void onServiceDisconnected(int profile) {
            handler.post(()->fail("Serviço Bluetooth encerrado."));
        }
    };
    private final BluetoothHidDevice.Callback callback=new BluetoothHidDevice.Callback(){
        @Override public void onAppStatusChanged(BluetoothDevice pluggedDevice,boolean status) {
            if(closed)return;
            registered=status;
            if(status) listener.ready(HidPadConnection.this);
            else fail("O sistema encerrou o perfil HID.");
        }
        @Override public void onConnectionStateChanged(BluetoothDevice device,int state) {
            if(closed)return;
            if(state==BluetoothProfile.STATE_CONNECTED) {
                if((selected!=null&&!selected.equals(device)) || (host!=null&&!host.equals(device))
                    || device.getBondState()!=BluetoothDevice.BOND_BONDED) {
                    hid.disconnect(device);return;
                }
                if(device.equals(host)) return;
                host=device;selected=device;failures=0;
                resetInputs();
                if(!closed) listener.connected(HidPadConnection.this);
            } else if(state==BluetoothProfile.STATE_DISCONNECTED &&
                (device.equals(host)||device.equals(selected))) {
                fail("Controle Bluetooth desconectado.");
            }
        }
        @Override public void onGetReport(BluetoothDevice device,byte type,byte id,int size) {
            if(closed||!device.equals(host))return;
            if(type!=BluetoothHidDevice.REPORT_TYPE_INPUT) {
                hid.reportError(device,BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ);return;
            }
            if(id==HidReports.GAMEPAD) hid.replyReport(device,type,id,last);
            else if(id==HidReports.MOUSE) hid.replyReport(device,type,id,HidReports.mouse(mouse,0,0));
            else hid.reportError(device,BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID);
        }
    };
    List<BluetoothDevice> bonded() {
        try { return new ArrayList<>(adapter.getBondedDevices()); }
        catch(RuntimeException e) { return new ArrayList<>(); }
    }
    void connect(BluetoothDevice device) {
        if(closed||!registered||device==null||host!=null)return;
        selected=device;
        try {
            if(!hid.connect(device)) { selected=null;listener.ready(this); }
            else handler.postDelayed(()->{
                if(!closed&&host==null&&device.equals(selected)) fail("O receptor Bluetooth não respondeu.");
            },12000);
        } catch(RuntimeException e) { fail("Falha ao conectar Bluetooth."); }
    }
    private void send(int id,byte[] report) {
        if(closed||host==null||hid==null)return;
        try {
            if(hid.sendReport(host,id,report)) failures=0;
            else if(++failures>=3) fail("Falha ao enviar comandos Bluetooth.");
        } catch(RuntimeException e) { fail("Conexão Bluetooth interrompida."); }
    }
    @Override public void update(PadState s) {
        byte[] data=HidReports.gamepad(s);
        if(!Arrays.equals(last,data)) { last=data;send(HidReports.GAMEPAD,data); }
    }
    @Override public void mouseMove(int dx,int dy) {
        if(dx!=0||dy!=0)send(HidReports.MOUSE,HidReports.mouse(mouse,dx,dy));
    }
    @Override public void mouseButtons(int buttons) {
        buttons&=3;
        if(buttons!=mouse) { mouse=buttons;send(HidReports.MOUSE,HidReports.mouse(mouse,0,0)); }
    }
    @Override public void mouseTap(boolean right) {
        int bit=right?2:1;
        if((mouse&bit)!=0)return;
        send(HidReports.MOUSE,HidReports.mouse(mouse|bit,0,0));
        send(HidReports.MOUSE,HidReports.mouse(mouse,0,0));
    }
    @Override public void resetInputs() {
        last=HidReports.gamepad(PadState.NEUTRAL);mouse=0;
        send(HidReports.GAMEPAD,last);send(HidReports.MOUSE,HidReports.mouse(0,0,0));
    }
    private void fail(String message) {
        if(closed)return;
        close();listener.ended(this,message);
    }
    @Override public void close() {
        if(closed)return;
        // Do not call send() here: an error could recurse into fail().
        closed=true;handler.removeCallbacksAndMessages(null);
        if(hid!=null) {
            try {
                if(host!=null) {
                    hid.sendReport(host,HidReports.GAMEPAD,HidReports.gamepad(PadState.NEUTRAL));
                    hid.sendReport(host,HidReports.MOUSE,HidReports.mouse(0,0,0));
                    hid.disconnect(host);
                }
            } catch(RuntimeException ignored) {}
            try { if(registrationRequested)hid.unregisterApp(); } catch(RuntimeException ignored) {}
            try { adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE,hid); } catch(RuntimeException ignored) {}
        }
        host=null;hid=null;registered=false;
    }
}
