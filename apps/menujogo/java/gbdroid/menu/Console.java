package gbdroid.menu;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.usage.StorageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.StatFs;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import java.util.Locale;

/** "Meu console": no lugar do "Sobre" do Android. Le os numeros a cada 2 s; a pagina original continua no botao A (textos legais, numero da versao). */
public class Console extends Activity {
    private static final int AZUL = 0xFF4A90CD, VERDE = 0xFF7FD0A0, ROXO = 0xFFA58BE0, BRANCO = 0xFFF0F4FA, CINZA = 0xFF96A2B4;
    private Tela tela;
    private final float[] parte = new float[3]; private final String[] valor = {"", "", ""}, resto = {"", "", ""};
    private String temperatura = "", cartao = "";
    private final Runnable passo = new Runnable() { @Override public void run() { mede(); tela.invalidate(); tela.postDelayed(this, 2000); } };

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); tela = new Tela(this); setContentView(tela); tela.requestFocus();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
    @Override protected void onResume() { super.onResume(); passo.run(); }
    @Override protected void onPause() { super.onPause(); tela.removeCallbacks(passo); }

    private static String gb(double b) { double g = b / 1e9; return g >= 9.95 ? String.valueOf(Math.round(g)) : String.format(Locale.getDefault(), "%.1f", g); }
    private void mede() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo(); getSystemService(ActivityManager.class).getMemoryInfo(m);
        long total = (long) Math.ceil(m.totalMem / (double) (1L << 30)), g = 1L << 30;   // o Android mostra um pouco menos do que o chip tem
        parte[0] = 1 - (float) m.availMem / m.totalMem; valor[0] = String.format(Locale.getDefault(), "%.1f GB", (m.totalMem - m.availMem) / (double) g); resto[0] = getString(R.string.mc_de, total + " GB");
        try {
            StorageStatsManager s = getSystemService(StorageStatsManager.class); long t = s.getTotalBytes(StorageManager.UUID_DEFAULT), l = s.getFreeBytes(StorageManager.UUID_DEFAULT);
            parte[1] = 1 - (float) l / t; valor[1] = gb(t - l) + " GB"; resto[1] = getString(R.string.mc_de, gb(t) + " GB");
        } catch (Exception x) { valor[1] = "\u2014"; }
        Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i != null) {
            parte[2] = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) / (float) Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)); valor[2] = Math.round(parte[2] * 100) + "%";
            resto[2] = getString(i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 ? R.string.carregando : R.string.bateria);
            temperatura = Math.round(i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f) + " \u00B0C";
        }
        cartao = getString(R.string.mc_sem_cartao);
        for (StorageVolume v : getSystemService(StorageManager.class).getStorageVolumes()) if (v.isRemovable() && v.getDirectory() != null)
            try { StatFs f = new StatFs(v.getDirectory().getPath()); cartao = getString(R.string.mc_livre, gb(f.getAvailableBytes()) + " GB"); } catch (Exception x) { cartao = "\u2014"; }
    }
    private String ligado() { long s = SystemClock.elapsedRealtime() / 60000; return s < 60 ? s + " min" : s < 1440 ? s / 60 + " h " + s % 60 + " min" : s / 1440 + " d " + s % 1440 / 60 + " h"; }
    private void detalhes() { try { startActivity(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)); } catch (Exception x) { /* sem a pagina do Android, nada a abrir */ } }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode(); boolean a = k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER, b = k == KeyEvent.KEYCODE_BUTTON_B || k == KeyEvent.KEYCODE_BACK;
        if (!a && !b) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) { if (a) detalhes(); else finish(); }
        return true;
    }

    private class Tela extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final RectF r = new RectF();
        private final Typeface forte = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private final String hz; private long abriu; private float meio;
        Tela(Context c) {
            super(c); setFocusable(true); setFocusableInTouchMode(true); setDefaultFocusHighlightEnabled(false);
            android.view.Display.Mode m = c.getDisplay().getMode(); hz = m.getPhysicalWidth() + " \u00D7 " + m.getPhysicalHeight() + "  \u00B7  " + Math.round(m.getRefreshRate()) + " Hz";
        }
        private void texto(Canvas c, String t, float x, float y, float tam, int cor, Typeface f, Paint.Align al, float max) {
            p.setTypeface(f); p.setTextSize(tam); p.setColor(cor); p.setTextAlign(al);
            float l = p.measureText(t); if (max > 0 && l > max) { p.setTextSize(Math.max(tam * .75f, tam * max / l)); t = TextUtils.ellipsize(t, new android.text.TextPaint(p), max, TextUtils.TruncateAt.END).toString(); }
            c.drawText(t, x, y, p);
        }
        /** O simbolo da animacao de inicio: gira 90 graus ao abrir a pagina. */
        private void simbolo(Canvas c, float x, float y, float q, float e) {
            c.save(); c.translate(x, y);
            p.setShader(new RadialGradient(0, 0, q * 2.3f, 0x554A90CD, 0x004A90CD, Shader.TileMode.CLAMP)); c.drawCircle(0, 0, q * 2.3f, p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(0x40FFFFFF); c.drawRoundRect(-q, -q, q, q, q * .28f, q * .28f, p);
            c.rotate(-90 * (1 - e));
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF1A2C40); c.drawRoundRect(-q, -q, q, q, q * .28f, q * .28f, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(q * .1f); p.setColor(AZUL); c.drawRoundRect(-q, -q, q, q, q * .28f, q * .28f, p); p.setStyle(Paint.Style.FILL);
            p.setColor(BRANCO); c.drawRoundRect(q * .49f, -q * .74f, q * .74f, -q * .49f, q * .08f, q * .08f, p); c.restore();
        }
        private void medidor(Canvas c, int i, float x, float y, String nome, int cor, float e) {
            float q = 74; r.set(x - q, y - q, x + q, y + q); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(12);
            p.setColor(0xFF1A2230); c.drawArc(r, 135, 270, false, p); p.setColor(cor); c.drawArc(r, 135, Math.max(.5f, 270 * parte[i] * e), false, p);
            p.setStyle(Paint.Style.FILL); p.setStrokeCap(Paint.Cap.BUTT);
            texto(c, valor[i], x, y + 6, 30, BRANCO, forte, Paint.Align.CENTER, 118); texto(c, resto[i], x, y + 34, 18, CINZA, Typeface.DEFAULT, Paint.Align.CENTER, 100);
            texto(c, nome, x, y + 92, 20, cor, forte, Paint.Align.CENTER, 200);
        }
        private void peca(Canvas c, int col, int lin, String nome, String v) {
            float x = 36 + col * 330, y = 428 + lin * 70; r.set(x, y, x + 318, y + 60); p.setColor(0xFF141A25); c.drawRoundRect(r, 14, 14, p);
            p.setColor(AZUL); c.drawRoundRect(x, y + 14, x + 4, y + 46, 2, 2, p);
            texto(c, nome, x + 20, y + 24, 17, CINZA, Typeface.DEFAULT, Paint.Align.LEFT, 285); texto(c, v, x + 20, y + 49, 22, BRANCO, forte, Paint.Align.LEFT, 285);
        }
        private float dica(Canvas c, String b, String t, float x) {
            p.setColor(0xFF2A3342); c.drawCircle(x + 14, 676, 14, p); texto(c, b, x + 14, 682, 17, BRANCO, forte, Paint.Align.CENTER, 0); texto(c, t, x + 36, 683, 20, 0xFFC4CCD8, Typeface.DEFAULT, Paint.Align.LEFT, 0); return x + 36 + p.measureText(t) + 34;
        }
        @Override protected void onDraw(Canvas c) {
            long t = SystemClock.uptimeMillis(); if (abriu == 0) abriu = t; float k = Math.min(1, (t - abriu) / 750f), e = 1 - (1 - k) * (1 - k) * (1 - k);
            float u = Math.min(getWidth(), getHeight()) / 720f; p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, 0, getHeight(), 0xFF111A28, 0xFF0B0E14, Shader.TileMode.CLAMP)); c.drawRect(0, 0, getWidth(), getHeight(), p); p.setShader(null);
            c.translate((getWidth() - 720 * u) / 2, (getHeight() - 720 * u) / 2); c.scale(u, u);
            simbolo(c, 98, 104, 46, e);
            texto(c, Build.MODEL, 180, 104, 46, BRANCO, forte, Paint.Align.LEFT, 500);
            texto(c, "GBDroid " + Atualiza.instalada() + "  \u00B7  Android " + Build.VERSION.RELEASE, 181, 140, 22, 0xFF8FB8DC, Typeface.DEFAULT, Paint.Align.LEFT, 500);
            medidor(c, 0, 138, 286, getString(R.string.mc_memoria), AZUL, e); medidor(c, 1, 360, 286, getString(R.string.mc_espaco), ROXO, e); medidor(c, 2, 582, 286, getString(R.string.bateria), parte[2] <= .15f ? 0xFFE0655C : VERDE, e);
            peca(c, 0, 0, getString(R.string.mc_chip), "Unisoc T618"); peca(c, 1, 0, getString(R.string.mc_video), "Mali-G52");
            peca(c, 0, 1, getString(R.string.mc_tela), hz); peca(c, 1, 1, getString(R.string.mc_cartao), cartao);
            peca(c, 0, 2, getString(R.string.mc_temp), temperatura); peca(c, 1, 2, getString(R.string.mc_ligado), ligado());
            meio = dica(c, "A", getString(R.string.mc_android), 40); dica(c, "B", getString(R.string.voltar), meio);
            if (k < 1) postInvalidateOnAnimation();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            float u = Math.min(getWidth(), getHeight()) / 720f, y = (e.getY() - (getHeight() - 720 * u) / 2) / u, x = (e.getX() - (getWidth() - 720 * u) / 2) / u;
            if (e.getActionMasked() == MotionEvent.ACTION_UP && y > 646) { if (x < meio - 10) detalhes(); else if (x < meio + 160) finish(); }
            return true;
        }
    }
}
