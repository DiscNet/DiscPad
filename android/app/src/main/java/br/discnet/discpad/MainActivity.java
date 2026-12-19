package br.discnet.discpad;

import android.app.Activity;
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
        retryCode="";
        disconnect();
        showPairing("Conexão encerrada ao sair do aplicativo.");
        super.onPause();
    }
    @Override protected void onDestroy() { disconnect(); super.onDestroy(); }
    @Override public void onBackPressed() {
        if(session!=null || pad!=null) { retryCode=""; disconnect(); showPairing(""); }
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
        form.addView(text("Conectar ao Linux",20,INK,true));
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
        labelField(addressGroup,"Endereço IP do PC",host);
        Runnable refreshMode=()->{
            addressGroup.setVisibility(usbMode?View.GONE:View.VISIBLE);
            info.setText(usbMode
                ?"Conecte o cabo de dados e autorize a depuração USB no seu PC. Inicie discpad-receiver --usb no Linux. Digite a porta e o código do terminal. Não é necessário Wi-Fi."
                :"Inicie discpad-receiver no Linux. Use a mesma rede Wi-Fi ou compartilhamento USB e digite o IP, a porta e o código do terminal.");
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
        status=text(message,13,MUTED,false);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2); sp.topMargin=dp(8);
        form.addView(status,sp);
        layout.setFocusableInTouchMode(true); layout.requestFocus();
        setContentView(scroll);
    }
    private void connect() {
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
        connect.setEnabled(false);
        for(int i=0;i<transport.getChildCount();i++) transport.getChildAt(i).setEnabled(false);
        status.setText(usbMode?"Conectando via USB…":"Conectando…");
        session=new PadConnection(address,p,key,this);
        session.start();
    }
    @Override public void connected(PadConnection source) {
        runOnUiThread(()->{
            if(session!=source || !active) return;
            pad=new GamepadView(this,source,()->{
                retryCode=""; disconnect(); showPairing("Desconectado.");
            });
            setContentView(pad); immersive();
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
    }
}
