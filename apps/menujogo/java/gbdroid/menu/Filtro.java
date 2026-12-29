package gbdroid.menu;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;

/** Filtro de imagem sobre o app aberto: camada fixa, somada pelo chip de tela sem usar a GPU.
 *  So escurece e tinge; nao le a imagem do jogo. */
class Filtro extends View {
    static final int LINHAS = 1, LCD = 2, CRT = 3, LCD3X = 4;
    private static Filtro atual;
    private static boolean oculto;

    private final int tipo, tam;
    private final Paint p = new Paint(), borda = new Paint();

    private Filtro(Context c, int tipo, int tam) { super(c); this.tipo = tipo; this.tam = tam; }

    /** Na linha principal. tipo 0 tira. */
    static void mostra(Context c0, int tipo, int tam) {
        if (tipo < 0 || tipo > 4) tipo = 0;
        tam = Math.max(2, Math.min(5, tam));
        if (atual == null ? tipo == 0 : atual.tipo == tipo && atual.tam == tam) return;
        Context c = c0.getApplicationContext();
        WindowManager wm = c.getSystemService(WindowManager.class);
        Filtro velho = atual;
        atual = null;
        if (velho != null) try { wm.removeView(velho); } catch (Exception x) { Log.w("GBDMenu", x); }
        if (tipo != 0) {
            Filtro f = new Filtro(c, tipo, tam);
            WindowManager.LayoutParams l = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
            l.setFitInsetsTypes(0);
            l.gravity = Gravity.TOP | Gravity.LEFT;
            l.alpha = 0.8f;   // acima disso o Android 12 bloqueia os toques que passam por baixo
            l.setTitle("GBDroidFiltro");
            if (oculto) f.setVisibility(GONE);
            try { wm.addView(f, l); atual = f; } catch (Exception x) { Log.w("GBDMenu", x); }
        }
        Monitor.arruma(c);
    }

    /** O relogio com a tela fechada fica sem filtro. */
    static void oculta(boolean o) { oculto = o; if (atual != null) atual.setVisibility(o ? GONE : VISIBLE); }

    /** O monitor e desenhado aqui dentro: duas janelas do mesmo app somariam opacidade e bloqueariam o toque. */
    static boolean ativo() { return atual != null; }
    static void redesenha() { if (atual != null) atual.invalidate(); }

    @Override protected void onSizeChanged(int w, int h, int a, int b) {
        p.setShader(new BitmapShader(ladrilho(tipo, tam), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        borda.setShader(new RadialGradient(w / 2f, h / 2f, Math.max(1, Math.max(w, h) * .74f), new int[]{0, 0, 0xB0000000}, new float[]{0, .62f, 1}, Shader.TileMode.CLAMP));
    }

    static Bitmap ladrilho(int tipo, int e) {
        // as cores repetem a cada 3 pontos da tela; o desenho, a cada e: so assim nenhuma cor domina
        int l = tipo == LINHAS ? 1 : tipo == LCD ? e : tipo == CRT || e == 3 ? 3 : 3 * e;
        int[] cor = {0xFF0000, 0x00FF00, 0x0000FF};
        Bitmap b = Bitmap.createBitmap(l, e, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < e; y++) for (int x = 0; x < l; x++) {
            boolean baixo = y == e - 1, lado = x % e == e - 1;
            int k = 0;
            if (tipo == LINHAS) k = baixo ? (e == 2 ? 0x80000000 : 0xB0000000) : y == e - 2 && e > 3 ? 0x48000000 : 0;
            else if (tipo == LCD) k = baixo || lado ? (e == 2 ? 0x40000000 : 0x70000000) : 0;
            else if (tipo == CRT) k = baixo ? (e == 2 ? 0x68000000 : 0x98000000) : 0x18000000 | cor[x];
            else k = baixo ? (e == 2 ? 0x58000000 : 0x80000000) : lado && e > 2 ? 0x40000000 : 0x18000000 | cor[x % 3];
            b.setPixel(x, y, k);
        }
        return b;
    }

    @Override protected void onDraw(Canvas c) {
        c.drawRect(0, 0, getWidth(), getHeight(), p);
        if (tipo == CRT) c.drawRect(0, 0, getWidth(), getHeight(), borda);
        WindowInsets i = getRootWindowInsets();
        android.graphics.Insets b = i == null ? android.graphics.Insets.NONE : i.getInsets(WindowInsets.Type.systemBars());
        float u = Math.min(getWidth(), getHeight()) / 720f, m = 8 * u;
        c.translate(b.left + m, b.top + m);
        Monitor.desenha(c, getWidth() - b.left - b.right - 2 * m, getHeight() - b.top - b.bottom - 2 * m, u);
    }
}
