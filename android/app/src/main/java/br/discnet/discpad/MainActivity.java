package br.discnet.discpad;

import android.app.Activity;
import android.app.AlertDialog;
import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.List;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.*;
import java.util.Locale;

public final class MainActivity extends Activity implements PadConnection.Listener {
    private static final int BG=0xff111216, PANEL=0xff202127, INK=0xffefeff3,
        MUTED=0xff9b9da9, ACCENT=0xffbb9bff;
    private PadConnection session;
    private HidPadConnection bluetooth;
    private Button bluetoothButton;
    private static final int BT_PERMISSIONS=42, BT_DISCOVERABLE=43, BT_ENABLE=44;
    private GamepadView pad;
    private TextView status;
    private Button connect;
    private EditText host, port, code;
    private boolean active, usbMode;
    private String retryCode="";
    private RadioGroup transport;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        showPairing("");
    }
    @Override public void onResume() { super.onResume(); active=true; }
    @Override public void onPause() {
        active=false;
        // Pairing confirmation may temporarily obscure the form. Keep the HID
        // registration in that case, but always release an active gamepad.
        if(bluetooth!=null&&pad==null) { super.onPause(); return; }
        retryCode="";
        disconnect();
        showPairing("Conexão encerrada ao sair do aplicativo.");
        super.onPause();
    }
    @Override protected void onStop() {
        if(bluetooth!=null) { disconnect();showPairing("Bluetooth encerrado ao sair do aplicativo."); }
        super.onStop();
    }
    @Override protected void onDestroy() { disconnect(); super.onDestroy(); }
    @Override public void onBackPressed() {
        if(session!=null || bluetooth!=null || pad!=null) { retryCode=""; disconnect(); showPairing(""); }
        else super.onBackPressed();
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if(hasFocus && pad!=null) immersive();
        if(!hasFocus && pad!=null) pad.neutralize();
    }
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    private int dp(float n){ return Math.round(n*getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int fill, int stroke, int r) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(fill); d.setCornerRadius(dp(r));
        if(stroke!=0) d.setStroke(dp(1),stroke);
        return d;
    }
    private TextView text(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if(bold) t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return t;
    }
    private EditText field(String hint, String value, int inputType) {
        EditText e=new EditText(this);
        e.setSingleLine(true); e.setHint(hint); e.setText(value); e.setTextSize(16);
        e.setTextColor(INK); e.setHintTextColor(MUTED);
        e.setInputType(inputType);
        e.setBackground(shape(0xff17181e,0xff393a43,10));
        e.setPadding(dp(14),dp(10),dp(14),dp(10));
        return e;
    }
    private void labelField(LinearLayout parent,String label,EditText e) {
        TextView t=text(label,12,MUTED,true);
        LinearLayout.LayoutParams tl=new LinearLayout.LayoutParams(-1,-2);
        tl.topMargin=dp(12); tl.bottomMargin=dp(6);
        parent.addView(t,tl);
        parent.addView(e,new LinearLayout.LayoutParams(-1,dp(48)));
    }
    private void showPairing(String message) {
        pad=null;
        getWindow().getDecorView().setSystemUiVisibility(0);
        SharedPreferences prefs=getPreferences(MODE_PRIVATE);
        usbMode=prefs.getBoolean("usbMode",false);
        // Keep only the endpoint. The pairing key is not persisted.
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true); scroll.setBackgroundColor(BG);
        LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setPadding(dp(24),dp(16),dp(24),dp(16));
        scroll.addView(layout,new ScrollView.LayoutParams(-1,-2));

        LinearLayout intro=new LinearLayout(this);
        intro.setOrientation(LinearLayout.VERTICAL);
        intro.setGravity(Gravity.CENTER_VERTICAL);
        intro.setPadding(0,0,dp(24),0);
        layout.addView(intro,new LinearLayout.LayoutParams(0,-2,1));
        TextView brand=text("DiscPad",36,INK,true);
        intro.addView(brand);
        TextView desc=text("Seu celular, seu controle.",18,ACCENT,false);
        intro.addView(desc);
        TextView info=text("",14,MUTED,false);
        info.setLineSpacing(dp(4),1f);
        LinearLayout.LayoutParams infop=new LinearLayout.LayoutParams(-1,-2);
        infop.topMargin=dp(14); intro.addView(info,infop);

        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18),dp(15),dp(18),dp(15));
        form.setBackground(shape(PANEL,0xff30313a,15));
        layout.addView(form,new LinearLayout.LayoutParams(0,-2,1.10f));
        form.addView(text("Conectar ao receptor",20,INK,true));
        transport=new RadioGroup(this);
        transport.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton wifi=new RadioButton(this), usb=new RadioButton(this);
        wifi.setId(View.generateViewId()); usb.setId(View.generateViewId());
        wifi.setText("Wi-Fi / rede"); usb.setText("USB direto");
        wifi.setTextColor(INK); usb.setTextColor(INK);
        transport.addView(wifi,new RadioGroup.LayoutParams(0,dp(48),1));
        transport.addView(usb,new RadioGroup.LayoutParams(0,dp(48),1));
        form.addView(transport);
        transport.check(usbMode?usb.getId():wifi.getId());
        host=field("192.168.1.10",prefs.getString("host",""),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        port=field("27182",prefs.getString("port","27182"),InputType.TYPE_CLASS_NUMBER);
        code=field("Código de 16 caracteres",retryCode,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout addressGroup=new LinearLayout(this);
        addressGroup.setOrientation(LinearLayout.VERTICAL);
        form.addView(addressGroup,new LinearLayout.LayoutParams(-1,-2));
        labelField(addressGroup,"Endereço IP do receptor",host);
        Runnable refreshMode=()->{
            addressGroup.setVisibility(usbMode?View.GONE:View.VISIBLE);
            info.setText(usbMode
                ?"Conecte o cabo de dados e autorize a depuração USB no seu PC. Inicie discpad-receiver --usb no Linux. Digite a porta e o código do terminal. Não é necessário Wi-Fi."
                :"Inicie discpad-receiver no Linux ou no Termux. Use a mesma rede e digite o IP, a porta e o código. Para jogar no Android sem uinput, use Bluetooth HID.");
        };
        refreshMode.run();
        transport.setOnCheckedChangeListener((group,id)->{
            usbMode=id==usb.getId();
            prefs.edit().putBoolean("usbMode",usbMode).apply();
            refreshMode.run();
        });
        labelField(form,"Porta",port); labelField(form,"Código de pareamento",code);
        connect=new Button(this);
        connect.setText("Conectar"); connect.setAllCaps(false); connect.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        connect.setTextColor(0xff18121f); connect.setBackground(shape(ACCENT,0,10));
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(46)); bp.topMargin=dp(16);
        form.addView(connect,bp); connect.setOnClickListener(v->connect());
        bluetoothButton=new Button(this);
        bluetoothButton.setText("Bluetooth HID (sem receiver)");
        bluetoothButton.setAllCaps(false);bluetoothButton.setTextColor(INK);
        bluetoothButton.setBackground(shape(0xff24252b,0xff454551,10));
        LinearLayout.LayoutParams bt=new LinearLayout.LayoutParams(-1,dp(46));bt.topMargin=dp(8);
        if(Build.VERSION.SDK_INT>=28) {
            form.addView(bluetoothButton,bt);
            bluetoothButton.setOnClickListener(v->beginBluetooth());
        }
        status=text(message,13,MUTED,false);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2); sp.topMargin=dp(8);
        form.addView(status,sp);
        layout.setFocusableInTouchMode(true); layout.requestFocus();
        setContentView(scroll);
    }
    private void connect() {
        if(bluetooth!=null) return;
        String address=usbMode?"127.0.0.1":host.getText().toString().trim();
        String key=code.getText().toString().trim().toLowerCase(Locale.ROOT);
        int p;
        try { p=Integer.parseInt(port.getText().toString().trim()); }
        catch(NumberFormatException e) { status.setText("Porta inválida."); return; }
        if(address.isEmpty() || p<1 || p>65535 || !key.matches("[0-9a-f]{16}")) {
            status.setText("Confira o IP, a porta e o código de 16 caracteres."); return;
        }
        SharedPreferences.Editor prefs=getPreferences(MODE_PRIVATE).edit()
            .putBoolean("usbMode",usbMode).putString("port",Integer.toString(p));
        if(!usbMode) prefs.putString("host",address);
        prefs.apply();
        retryCode=key;
        InputMethodManager imm=(InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
        if(imm!=null) imm.hideSoftInputFromWindow(code.getWindowToken(),0);
        connect.setEnabled(false);bluetoothButton.setEnabled(false);
        for(int i=0;i<transport.getChildCount();i++) transport.getChildAt(i).setEnabled(false);
        status.setText(usbMode?"Conectando via USB…":"Conectando…");
        session=new PadConnection(address,p,key,this);
        session.start();
    }
    private BluetoothAdapter bluetoothAdapter() {
        BluetoothManager manager=(BluetoothManager)getSystemService(Context.BLUETOOTH_SERVICE);
        return manager==null?null:manager.getAdapter();
    }
    private void beginBluetooth() {
        if(Build.VERSION.SDK_INT<28||session!=null) return;
        if(bluetooth!=null) { chooseBluetoothHost();return; }
        if(Build.VERSION.SDK_INT>=31 &&
            (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED||
             checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)!=PackageManager.PERMISSION_GRANTED)) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE},BT_PERMISSIONS);
            return;
        }
        BluetoothAdapter adapter=bluetoothAdapter();
        if(adapter==null) {status.setText("Bluetooth indisponível.");return;}
        try {
            if(!adapter.isEnabled()) {
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),BT_ENABLE);
                return;
            }
            Intent discover=new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            discover.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120);
            startActivityForResult(discover,BT_DISCOVERABLE);
        } catch(RuntimeException e) {status.setText("Não foi possível preparar Bluetooth.");}
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request!=BT_PERMISSIONS) return;
        if(grants.length==2&&grants[0]==PackageManager.PERMISSION_GRANTED&&grants[1]==PackageManager.PERMISSION_GRANTED)
            beginBluetooth();
        else status.setText("Permissão de dispositivos próximos não concedida.");
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==BT_ENABLE) {
            if(result==RESULT_OK)beginBluetooth();
            else status.setText("Bluetooth desativado.");
        } else if(request==BT_DISCOVERABLE) {
            // Even if discovery is declined, existing bonds can be selected.
            startHid();
        }
    }
    private void startHid() {
        BluetoothAdapter adapter=bluetoothAdapter();
        if(Build.VERSION.SDK_INT<28||adapter==null||bluetooth!=null||session!=null)return;
        connect.setEnabled(false);bluetoothButton.setEnabled(false);
        status.setText("Preparando controle Bluetooth…");
        bluetooth=new HidPadConnection(this,adapter,new HidPadConnection.Listener(){
            @Override public void ready(HidPadConnection source) {
                if(bluetooth!=source)return;
                bluetoothButton.setText("Selecionar aparelho pareado");
                bluetoothButton.setEnabled(true);
                status.setText("No Android receptor, abra Bluetooth e procure este celular. Confirme o pareamento nos dois aparelhos. Se já estão pareados, selecione o receptor aqui.");
            }
            @Override public void connected(HidPadConnection source) {
                if(bluetooth!=source)return;
                openPad(source);
            }
            @Override public void ended(HidPadConnection source,String reason) {
                if(bluetooth!=source)return;
                bluetooth=null;showPairing(reason);
            }
        });
        bluetooth.start();
    }
    private void chooseBluetoothHost() {
        HidPadConnection source=bluetooth;
        if(source==null)return;
        List<BluetoothDevice> devices=source.bonded();
        if(devices.isEmpty()) {
            status.setText("Nenhum aparelho pareado. Procure este celular pelo Bluetooth do receptor.");
            return;
        }
        String[] labels=new String[devices.size()];
        for(int i=0;i<labels.length;i++) {
            BluetoothDevice device=devices.get(i);
            try { labels[i]=(device.getName()==null?"Dispositivo":device.getName())+" · "+device.getAddress(); }
            catch(SecurityException e) {labels[i]="Dispositivo "+(i+1);}
        }
        new AlertDialog.Builder(this).setTitle("Conectar controle a")
            .setItems(labels,(dialog,index)->{
                if(bluetooth==source) {
                    status.setText("Conectando Bluetooth…");
                    source.connect(devices.get(index));
                }
            }).setNegativeButton("Cancelar",null).show();
    }
    private void openPad(PadOutput source) {
        pad=new GamepadView(this,source,()->{
            retryCode="";disconnect();showPairing("Desconectado.");
        });
        setContentView(pad); immersive();
    }
    @Override public void connected(PadConnection source) {
        runOnUiThread(()->{
            if(session!=source || !active) return;
            openPad(source);
        });
    }
    @Override public void ended(PadConnection source,String message) {
        runOnUiThread(()->{
            if(session!=source) return;
            session=null; showPairing(usbMode?message+" Confira o cabo e o receiver --usb, depois toque em Conectar.":message);
        });
    }
    private void disconnect() {
        if(pad!=null) { pad.neutralize(); pad=null; }
        PadConnection s=session; session=null;
        if(s!=null) s.close();
        HidPadConnection h=bluetooth;bluetooth=null;
        if(h!=null) h.close();
    }
}
