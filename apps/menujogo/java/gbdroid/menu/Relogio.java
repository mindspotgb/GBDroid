package gbdroid.menu;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.Date;
import java.util.Locale;

/** Relogio com a tela fechada. O menu.sh abre e fecha pelo sensor da dobradica; qualquer botao ou toque tambem fecha.
 *  Na bateria a tela apaga 30 s depois de fechada, com o brilho minimo; no carregador fica acesa com pouco brilho. */
public class Relogio extends Activity {
    private static WeakReference<Relogio> aberto = new WeakReference<>(null);
    private static final long TEMPO = 29500;   // o menu.sh leva cerca de meio segundo para apagar
    private final Handler relogio = new Handler(Looper.getMainLooper());
    private View tela;
    private int bateria = -1;
    private boolean carregando;

    private final BroadcastReceiver avisos = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())) {
                int b = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                boolean q = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
                if (b == bateria && q == carregando) return;
                boolean mudou = bateria < 0 || q != carregando;
                bateria = b; carregando = q;
                if (mudou) energia();
            }
            tela.invalidate();
        }
    };

    /** A tela fica presa acesa para o tempo do Android, contado do ultimo toque, nao encurtar os 30 s. */
    private void energia() {
        relogio.removeCallbacksAndMessages(null);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = carregando ? .12f : .055f;
        getWindow().setAttributes(p);
        if (!carregando) relogio.postDelayed(this::apaga, TEMPO);
    }
    private void apaga() {
        // se o root nao atender, a tela apaga pelo tempo normal do Android
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Perfil.grava(new File(getFilesDir(), "p" + SystemClock.elapsedRealtimeNanos()), "apagar");
    }

    static void fecha() { Relogio r = aberto.get(); if (r != null) r.sai(); }
    private void sai() { finish(); overridePendingTransition(0, 0); }

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        aberto = new WeakReference<>(this);
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = .055f;
        getWindow().setAttributes(p);
        tela = new Tela();
        setContentView(tela);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED); f.addAction(Intent.ACTION_TIMEZONE_CHANGED); f.addAction(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(avisos, f);
    }

    @Override protected void onStart() { super.onStart(); Filtro.oculta(true); }
    @Override protected void onStop() { super.onStop(); Filtro.oculta(false); finish(); }
    @Override protected void onDestroy() { relogio.removeCallbacksAndMessages(null); unregisterReceiver(avisos); if (aberto.get() == this) aberto.clear(); super.onDestroy(); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        // F9 e F12 sao a propria dobradica; volume segue com o Android
        if (k == KeyEvent.KEYCODE_F9 || k == KeyEvent.KEYCODE_F12) return true;
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) sai();   // ao soltar, para o jogo nao receber metade do toque
        return true;
    }

    private class Tela extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Tela() { super(Relogio.this); setFocusableInTouchMode(true); requestFocus(); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), u = Math.min(w, h) / 720f;
            Date d = new Date();
            c.drawColor(0xFF000000);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            p.setTextSize(236 * u); p.setColor(0xFFF0F4FA);
            c.drawText(DateFormat.format(DateFormat.is24HourFormat(Relogio.this) ? "HH:mm" : "h:mm", d).toString(), w / 2, h / 2 + 50 * u, p);
            p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            p.setTextSize(36 * u); p.setColor(0xFF8FB8DC);
            c.drawText(new java.text.SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM")).format(d), w / 2, h / 2 + 128 * u, p);
            if (bateria >= 0) {
                p.setTextSize(28 * u); p.setColor(bateria <= 15 && !carregando ? 0xFFE0655C : 0xFF7C8796);
                c.drawText(getString(carregando ? R.string.carregando : R.string.bateria) + "  " + bateria + "%", w / 2, h - 60 * u, p);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) { if (e.getActionMasked() == MotionEvent.ACTION_UP) sai(); return true; }
    }
}
