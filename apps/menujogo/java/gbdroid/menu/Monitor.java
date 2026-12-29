package gbdroid.menu;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Locale;

/** Medidas sobre o jogo. O menu.sh mede (exige root) e manda uma linha por segundo pelo cano files/medidas;
 *  quando ele fecha o cano, o monitor some. Nada e gravado no armazenamento. */
class Monitor {
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static int vez;
    private static Faixa faixa;
    private static int[] v;             // ultimas medidas; null: nada a mostrar
    private static boolean menu;
    static final int FPS = 1, BARRA = 2, PAINEL = 3;
    private static final int LARGURA = 304;
    private static int jeito, canto, ramTotal;
    private static final int[] FPSS = new int[60];   // ultimo minuto, para o grafico do painel
    private static int nf;

    /** Com o menu aberto a faixa cobriria a hora e a bateria. */
    static void noMenu(Context c, boolean m) { menu = m; arruma(c); }

    /** Na linha principal. */
    static void liga(Context c0) {
        final Context c = c0.getApplicationContext();
        final int minha = ++vez;
        new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(new File(c.getFilesDir(), "medidas"))), 256)) {
                for (String l; (l = r.readLine()) != null; ) { final String s = l; H.post(() -> { if (minha == vez) mostra(c, s); }); }
            } catch (Exception x) { Log.w("GBDMenu", x); }
            H.post(() -> { if (minha == vez) { v = null; arruma(c); } });
        }, "monitor").start();
    }

    private static void mostra(Context c, String s) {
        int[] n = s.equals("oculta") ? null : numeros(s);
        if (n == null && !s.equals("oculta")) return;
        v = n;
        if (n != null) { System.arraycopy(FPSS, 1, FPSS, 0, 59); FPSS[59] = n[0]; if (nf < 60) nf++; }
        arruma(c);
    }

    /** Janela propria so quando nao ha filtro. */
    static void arruma(Context c) {
        int j = v == null ? 0 : v.length == 1 ? FPS : Perfil.monitor(c) == PAINEL ? PAINEL : BARRA, k = Perfil.canto(c);
        boolean ver = v != null && !menu;
        if (faixa != null && (!ver || Filtro.ativo() || jeito != j || canto != k)) {
            try { faixa.wm.removeView(faixa); } catch (Exception x) { Log.w("GBDMenu", x); }
            faixa = null;
        }
        jeito = j; canto = k;
        if (ramTotal == 0) {
            android.app.ActivityManager.MemoryInfo i = new android.app.ActivityManager.MemoryInfo();
            c.getSystemService(android.app.ActivityManager.class).getMemoryInfo(i); ramTotal = (int) (i.totalMem >> 20);
        }
        if (Filtro.ativo()) { Filtro.redesenha(); return; }
        if (!ver) return;
        if (faixa == null) {
            Faixa f = new Faixa(c.getApplicationContext());
            try { f.poe(); } catch (Exception x) { Log.w("GBDMenu", x); return; }
            faixa = f;
        }
        faixa.invalidate();
    }

    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Typeface FORTE = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final int CLARO = 0xFFFFFFFF, FRACO = 0xFFA3B1C4, AZUL = 0xFF6FB3E8, AMBAR = 0xFFFFC46B, VERMELHO = 0xFFFF8A80;
    static { P.setTypeface(FORTE); P.setFontFeatureSettings("tnum"); }

    private static float mede(String t, float tam) { P.setTextSize(tam); return P.measureText(t); }
    /** Escreve e devolve a largura. */
    private static float poe(Canvas c, String t, float x, float y, float tam, int cor, boolean direita) {
        float l = mede(t, tam); P.setColor(cor); c.drawText(t, direita ? x - l : x, y, P); return l;
    }
    private static int calor(int g) { return g >= 85 ? VERMELHO : g >= 75 ? AMBAR : CLARO; }
    private static String gb(int mb) { return String.format(Locale.ROOT, "%.1fG", mb / 1024f); }
    private static String watts() { return String.format(Locale.ROOT, "%.1fW", v[6] / 1000f); }
    private static String resta() { return String.format(Locale.ROOT, "%dh%02d", v[8] / 60, v[8] % 60); }
    private static int carga() { return v[6] > 0 && v[7] <= 15 ? VERMELHO : CLARO; }
    private static void fundo(Canvas c, float l, float a, float raio) { P.setColor(0xF20B0E14); c.drawRoundRect(0, 0, l, a, raio, raio, P); }

    /** Desenha no canto escolhido de uma area de w por h pontos. */
    static void desenha(Canvas c, float w, float h, float u) {
        if (v == null || menu) return;
        boolean direita = (canto & 1) == 1, baixo = canto > 1;
        float l, a, e = 1;
        String[] s = null;
        if (jeito == FPS) { l = 34 * u + mede("60", 28 * u) + mede("FPS", 16 * u); a = 40 * u; }
        else if (jeito == PAINEL) { l = LARGURA * u; a = altura() * u; }
        else {   // pares rotulo, valor, segundo valor
            s = new String[]{"FPS", "" + v[0], "", "CPU", v[1] + "%", v[2] + "\u00b0", "GPU", v[3] + "%", v[4] + "\u00b0", "RAM", gb(v[5]), "",
                    "BAT", v[7] + "%", v[8] > 0 ? resta() : "", "", v[6] > 0 ? watts() : "", ""};
            l = 0;
            for (int i = 0; i < s.length; i += 3) if (!s[i + 1].isEmpty()) l += (i > 0 ? 16 * u : 0) + (s[i].isEmpty() ? 0 : mede(s[i], 16 * u) + 5 * u) + mede(s[i + 1], 23 * u) + (s[i + 2].isEmpty() ? 0 : 6 * u + mede(s[i + 2], 23 * u));
            l += 24 * u; a = 38 * u; e = Math.min(1, w / l);
        }
        c.save();
        c.translate(direita ? w - l * e : 0, baixo ? h - a * e : 0); c.scale(e, e);
        if (jeito == FPS) {
            fundo(c, l, a, 13 * u);
            poe(c, "" + v[0], 14 * u + mede("60", 28 * u), 30 * u, 28 * u, CLARO, true);
            poe(c, "FPS", l - 13 * u, 30 * u, 16 * u, FRACO, true);
        } else if (jeito == PAINEL) painel(c, l, a, u);
        else {
            fundo(c, l, a, 12 * u);
            float x = 12 * u, y = 27 * u;
            for (int i = 0; i < s.length; i += 3) {
                if (s[i + 1].isEmpty()) continue;
                if (i > 0) x += 16 * u;
                if (!s[i].isEmpty()) x += poe(c, s[i], x, y, 16 * u, FRACO, false) + 5 * u;
                x += poe(c, s[i + 1], x, y, 23 * u, i == 12 ? carga() : CLARO, false);
                if (!s[i + 2].isEmpty()) { x += 6 * u; x += poe(c, s[i + 2], x, y, 23 * u, i == 3 ? calor(v[2]) : i == 6 ? calor(v[4]) : FRACO, false); }
            }
        }
        c.restore();
    }

    private static int altura() { return 204 + (v[6] > 0 ? 30 : 0); }

    private static void painel(Canvas c, float l, float a, float u) {
        fundo(c, l, a, 20 * u);
        float x = 18 * u, fim = l - 18 * u;
        float n = poe(c, "" + v[0], x, 50 * u, 44 * u, CLARO, false);
        poe(c, "FPS", x + n + 7 * u, 50 * u, 17 * u, FRACO, false);
        // ultimo minuto: linhas de 60 e 30 FPS e a curva
        float gx = 128 * u, gy = 18 * u, ga = 34 * u, passo = (fim - gx) / 59;
        P.setColor(0x2EFFFFFF); P.setStrokeWidth(Math.max(1, u));
        c.drawLine(gx, gy, fim, gy, P); c.drawLine(gx, gy + ga / 2, fim, gy + ga / 2, P); c.drawLine(gx, gy + ga, fim, gy + ga, P);
        if (nf > 1) {
            Path p = new Path();
            for (int i = 60 - nf; i < 60; i++) { float y = gy + ga * (1 - Math.min(60, FPSS[i]) / 60f); if (i == 60 - nf) p.moveTo(gx + i * passo, y); else p.lineTo(gx + i * passo, y); }
            P.setStyle(Paint.Style.STROKE); P.setStrokeWidth(2.6f * u); P.setStrokeJoin(Paint.Join.ROUND); P.setColor(AZUL); c.drawPath(p, P);
            P.setStyle(Paint.Style.FILL);
        }
        linha(c, "CPU", v[1] / 100f, AZUL, v[1] + "%", v[2] + "\u00b0", calor(v[2]), 92, l, u);
        linha(c, "GPU", v[3] / 100f, AZUL, v[3] + "%", v[4] + "\u00b0", calor(v[4]), 122, l, u);
        linha(c, "RAM", v[5] / (float) Math.max(1, ramTotal), AZUL, gb(v[5]), "", CLARO, 152, l, u);
        linha(c, "BAT", v[7] / 100f, carga() == CLARO ? AZUL : VERMELHO, v[7] + "%", v[8] > 0 ? resta() : "", FRACO, 182, l, u);
        if (v[6] > 0) linha(c, "PWR", -1, 0, watts(), "", CLARO, 212, l, u);
    }
    private static void linha(Canvas c, String nome, float f, int cor, String a, String b, int corB, float y, float l, float u) {
        poe(c, nome, 18 * u, y * u, 17 * u, FRACO, false);
        poe(c, a, l - 92 * u, y * u, 21 * u, CLARO, true);
        if (!b.isEmpty()) poe(c, b, l - 18 * u, y * u, 21 * u, corB, true);
        if (f < 0) return;
        float x = 64 * u, t = 76 * u, m = (y - 7) * u, g = 3.5f * u;
        P.setColor(0x2EFFFFFF); c.drawRoundRect(x, m - g, x + t, m + g, g, g, P);
        P.setColor(cor); c.drawRoundRect(x, m - g, x + Math.max(2 * g, t * Math.min(1, f)), m + g, g, g, P);
    }

    /** "fps" ou "fps cpu% cpuC gpu% gpuC ramMB mW bateria% minutos" (mW 0 = na tomada; minutos 0 = sem estimativa). */
    static int[] numeros(String s) {
        try {
            String[] p = s.split(" ");
            int[] n = new int[p.length];
            for (int i = 0; i < n.length; i++) n[i] = Integer.parseInt(p[i]);
            return n.length == 1 || n.length == 9 ? n : null;
        } catch (NumberFormatException x) { return null; }
    }

    private static class Faixa extends View {
        final WindowManager wm;
        final float u;

        Faixa(Context c) {
            super(c);
            wm = c.getSystemService(WindowManager.class);
            android.graphics.Rect r = wm.getMaximumWindowMetrics().getBounds();   // a tela inteira: a outra medida desconta a barra de navegacao
            u = Math.min(r.width(), r.height()) / 720f;
        }

        /** Tamanho fixo por jeito: a janela nao muda a cada medida, so o desenho. */
        void poe() {
            WindowManager.LayoutParams w = new WindowManager.LayoutParams(jeito == BARRA ? (int) (704 * u) : (int) (jeito == FPS ? 110 * u : LARGURA * u),
                    (int) ((jeito == FPS ? 40 : jeito == BARRA ? 38 : 234) * u), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
            w.gravity = (canto > 1 ? Gravity.BOTTOM : Gravity.TOP) | ((canto & 1) == 1 ? Gravity.RIGHT : Gravity.LEFT);
            w.x = w.y = (int) (8 * u);
            w.alpha = 0.8f;   // acima disso o Android 12 bloqueia os toques que passam por baixo
            w.setTitle("GBDroidMonitor");
            wm.addView(this, w);
        }

        @Override protected void onDraw(Canvas c) { desenha(c, getWidth(), getHeight(), u); }
    }
}
