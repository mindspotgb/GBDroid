package gbdroid.menu;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import java.util.HashSet;
import java.util.Set;

/** Teste dos botoes: o desenho do controle acende enquanto o botao esta apertado e fica marcado depois. Segurar B sai. */
public class Teste extends Activity {
    private static final class Botao { final int k; final String n; final float x, y, l, a; Botao(int k, String n, float x, float y, float l, float a) { this.k = k; this.n = n; this.x = x; this.y = y; this.l = l; this.a = a; } }
    private static final Botao[] BOTOES = {
        new Botao(KeyEvent.KEYCODE_BUTTON_L2, "L2", 112, 176, 144, 56), new Botao(KeyEvent.KEYCODE_BUTTON_L1, "L1", 112, 244, 144, 56),
        new Botao(KeyEvent.KEYCODE_BUTTON_R2, "R2", 608, 176, 144, 56), new Botao(KeyEvent.KEYCODE_BUTTON_R1, "R1", 608, 244, 144, 56),
        new Botao(KeyEvent.KEYCODE_VOLUME_DOWN, "VOL \u2212", 296, 176, 112, 56), new Botao(KeyEvent.KEYCODE_VOLUME_UP, "VOL +", 424, 176, 112, 56),
        new Botao(KeyEvent.KEYCODE_DPAD_UP, "\u25B2", 170, 366, 76, 76), new Botao(KeyEvent.KEYCODE_DPAD_DOWN, "\u25BC", 170, 522, 76, 76),
        new Botao(KeyEvent.KEYCODE_DPAD_LEFT, "\u25C0", 92, 444, 76, 76), new Botao(KeyEvent.KEYCODE_DPAD_RIGHT, "\u25B6", 248, 444, 76, 76),
        new Botao(KeyEvent.KEYCODE_BUTTON_X, "X", 550, 366, 76, 76), new Botao(KeyEvent.KEYCODE_BUTTON_B, "B", 550, 522, 76, 76),
        new Botao(KeyEvent.KEYCODE_BUTTON_Y, "Y", 472, 444, 76, 76), new Botao(KeyEvent.KEYCODE_BUTTON_A, "A", 628, 444, 76, 76),
        new Botao(KeyEvent.KEYCODE_BUTTON_SELECT, "SELECT", 296, 592, 116, 48), new Botao(KeyEvent.KEYCODE_BUTTON_START, "START", 424, 592, 116, 48)};
    private final Set<Integer> agora = new HashSet<>(), feitos = new HashSet<>();
    private Tela tela;

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); tela = new Tela(this); setContentView(tela); tela.requestFocus();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
    private void marca(int k, boolean s) { if (s) { agora.add(k); feitos.add(k); } else agora.remove(k); tela.invalidate(); }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode(); boolean desce = e.getAction() == KeyEvent.ACTION_DOWN;
        for (Botao b : BOTOES) if (b.k == k) {
            marca(k, desce);
            if (k == KeyEvent.KEYCODE_BUTTON_B && e.isLongPress()) finish();
            return true;
        }
        return super.dispatchKeyEvent(e);   // Voltar e os demais seguem com o Android
    }
    /** Em alguns modos do controle o direcional e os gatilhos chegam como eixos. */
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        eixo(e.getAxisValue(MotionEvent.AXIS_HAT_X), KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT);
        eixo(e.getAxisValue(MotionEvent.AXIS_HAT_Y), KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN);
        eixo(Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)), 0, KeyEvent.KEYCODE_BUTTON_L2);
        eixo(Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)), 0, KeyEvent.KEYCODE_BUTTON_R2);
        return super.dispatchGenericMotionEvent(e);
    }
    private final Set<Integer> porEixo = new HashSet<>();
    private void eixo(float v, int menos, int mais) { liga(menos, v < -.5f); liga(mais, v > .5f); }
    private void liga(int k, boolean s) { if (k != 0 && s != porEixo.contains(k)) { if (s) porEixo.add(k); else porEixo.remove(k); marca(k, s); } }

    private class Tela extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final RectF r = new RectF();
        private final Typeface forte = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        Tela(Context c) { super(c); setFocusable(true); setFocusableInTouchMode(true); setDefaultFocusHighlightEnabled(false); }
        private void texto(Canvas c, String t, float x, float y, float tam, int cor, Typeface f) { p.setTypeface(f); p.setTextSize(tam); p.setColor(cor); p.setTextAlign(Paint.Align.CENTER); c.drawText(t, x, y, p); }
        @Override protected void onDraw(Canvas c) {
            float u = Math.min(getWidth(), getHeight()) / 720f; c.drawColor(0xFF0B0E14); c.translate((getWidth() - 720 * u) / 2, (getHeight() - 720 * u) / 2); c.scale(u, u);
            int n = 0; for (Botao b : BOTOES) if (feitos.contains(b.k)) n++;
            texto(c, getString(R.string.teste_botoes), 360, 68, 32, 0xFFFFFFFF, forte);
            texto(c, n == BOTOES.length ? getString(R.string.teste_tudo) : getString(R.string.teste_conta, n, BOTOES.length), 360, 106, 22, n == BOTOES.length ? 0xFF7FD0A0 : 0xFFAAB4C2, Typeface.DEFAULT);
            for (Botao b : BOTOES) {
                boolean s = agora.contains(b.k), f = feitos.contains(b.k); float q = b.l == b.a ? 38 : 18; r.set(b.x - b.l / 2, b.y - b.a / 2, b.x + b.l / 2, b.y + b.a / 2);
                p.setStyle(Paint.Style.FILL); p.setColor(s ? 0xFFEEF2F8 : f ? 0xFF1F3A2C : 0xFF171D28); c.drawRoundRect(r, q, q, p);
                if (!s) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f); p.setColor(f ? 0xFF7FD0A0 : 0x33FFFFFF); r.inset(1.5f, 1.5f); c.drawRoundRect(r, q, q, p); p.setStyle(Paint.Style.FILL); }
                texto(c, b.n, b.x, b.y + 9, b.n.length() > 2 ? 21 : 26, s ? 0xFF10151E : f ? 0xFF7FD0A0 : 0xFFDDE3EC, forte);
            }
            texto(c, getString(R.string.teste_sair), 360, 680, 21, 0xFFAAB4C2, Typeface.DEFAULT);
        }
    }
}
