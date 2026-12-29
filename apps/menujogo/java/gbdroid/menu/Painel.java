package gbdroid.menu;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Base das paginas do GBDroid no visual do GBHome: fundo escuro com brilho azul, cartoes arredondados, item em foco claro e dicas dos botoes no rodape.
 *  Feita de Views comuns: o direcional, o toque, a rolagem e o leitor de tela sao os do Android. Medidas em 1/720 da tela. */
abstract class Painel extends Activity {
    static final int AZUL = 0xFF4A90CD, VERDE = 0xFF7FD0A0, ROXO = 0xFFA58BE0, AMBAR = 0xFFE5B567, VERMELHO = 0xFFE0655C, BRANCO = 0xFFF0F4FA, CINZA = 0xFF96A2B4, CARTAO = 0xFF141A25, CLARO = 0xFFE9F0F9, TINTA = 0xFF101722;
    static final Typeface FORTE = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    LinearLayout corpo; private float u; private LinearLayout dicas;

    @SuppressWarnings("deprecation")
    static void telaCheia(Window w) {
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
    int d(float v) { return Math.round(v * u); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); u = Math.min(getResources().getDisplayMetrics().widthPixels, getWindowManager().getCurrentWindowMetrics().getBounds().width()) / 720f; telaCheia(getWindow());
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF14233A, 0xFF0D131D, 0xFF0B0E14}));
        ScrollView s = new ScrollView(this); s.setVerticalScrollBarEnabled(false); s.setFillViewport(true); s.setVerticalFadingEdgeEnabled(true); s.setFadingEdgeLength(d(36)); s.setFocusable(false);
        corpo = new LinearLayout(this); corpo.setOrientation(LinearLayout.VERTICAL); corpo.setPadding(d(28), d(26), d(28), d(18)); s.addView(corpo, new FrameLayout.LayoutParams(-1, -2));
        t.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
        dicas = new LinearLayout(this); dicas.setGravity(Gravity.CENTER_VERTICAL); dicas.setPadding(d(34), 0, d(34), 0); dicas.setBackgroundColor(0xFF0E131C);
        dica("A", R.string.selecionar, () -> { View f = getCurrentFocus(); if (f != null) f.performClick(); }); dica("B", R.string.voltar, this::finish);
        t.addView(dicas, new LinearLayout.LayoutParams(-1, d(56))); setContentView(t);
    }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) telaCheia(getWindow()); }

    private static final int[] desceu = new int[2];   // janela que recebeu o inicio do toque de A e de B
    /** So age ao soltar se o botao desceu nesta mesma janela: o B que fecha a pagina de cima e solto ja na de baixo. */
    static boolean teclas(KeyEvent e, Object janela, View foco, Runnable volta) {
        int k = e.getKeyCode(); boolean a = k == KeyEvent.KEYCODE_BUTTON_A, b = k == KeyEvent.KEYCODE_BUTTON_B;
        if (!a && !b) return false;
        int q = b ? 1 : 0, j = System.identityHashCode(janela);
        if (e.getAction() == KeyEvent.ACTION_DOWN) { if (e.getRepeatCount() == 0) desceu[q] = j; return true; }
        boolean minha = desceu[q] == j; desceu[q] = 0;
        if (minha && e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) { if (b) volta.run(); else if (foco != null) foco.performClick(); }
        return true;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) { return teclas(e, this, getCurrentFocus(), this::finish) || super.dispatchKeyEvent(e); }

    // ---- pecas

    private void dica(String b, int t, Runnable r) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.setOnClickListener(v -> r.run()); l.setFocusable(false);
        TextView o = texto(b, 17, BRANCO, true); o.setGravity(Gravity.CENTER); o.setBackground(cantos(0xFF2A3342, 14)); l.addView(o, new LinearLayout.LayoutParams(d(28), d(28)));
        TextView n = texto(getString(t), 20, 0xFFC4CCD8, false); n.setPadding(d(9), 0, d(34), 0); l.addView(n); dicas.addView(l, new LinearLayout.LayoutParams(-2, -1));
    }
    TextView texto(CharSequence s, float tam, int cor, boolean forte) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, d(tam) * Math.min(1.15f, getResources().getConfiguration().fontScale)); t.setTextColor(cor); t.setIncludeFontPadding(false); if (forte) t.setTypeface(FORTE); return t;
    }
    GradientDrawable cantos(int cor, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(cor); g.setCornerRadius(d(r)); return g; }
    static ColorStateList foco(int comFoco, int sem) { return new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{comFoco, sem}); }
    /** Claro em foco, um pouco mais claro ao tocar. */
    Drawable fundo(int cor, float r) {
        StateListDrawable s = new StateListDrawable(); s.addState(new int[]{android.R.attr.state_focused}, cantos(CLARO, r)); s.addState(new int[]{android.R.attr.state_pressed}, cantos(0xFF26324A, r)); s.addState(new int[]{}, cantos(cor, r)); return s;
    }
    LinearLayout.LayoutParams margem(int w, int h, float peso, int e, int c, int dir) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, peso); p.setMargins(e, c, dir, 0); return p; }

    void topo(String nome, String sub) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.addView(new Simbolo(), new LinearLayout.LayoutParams(d(76), d(76)));
        LinearLayout x = coluna(texto(nome, 36, BRANCO, true), texto(sub, 20, 0xFF8FB8DC, false), 7); l.addView(x, margem(0, -2, 1, d(18), 0, 0)); corpo.addView(l, margem(-1, -2, 0, 0, 0, 0));
    }
    void secao(int t) { TextView s = texto(getString(t), 19, 0xFF8FB8DC, true); corpo.addView(s, margem(-2, -2, 0, d(8), d(26), 0)); }
    private LinearLayout coluna(TextView a, TextView b, int vao) {
        LinearLayout x = new LinearLayout(this); x.setOrientation(LinearLayout.VERTICAL); x.setDuplicateParentStateEnabled(true); a.setDuplicateParentStateEnabled(true); x.addView(a);
        if (b != null) { b.setDuplicateParentStateEnabled(true); x.addView(b, margem(-1, -2, 0, 0, d(vao), 0)); } return x;
    }
    private ImageView icone(int i, int cor) {
        ImageView v = new ImageView(this); v.setImageResource(i); v.setImageTintList(ColorStateList.valueOf(cor)); v.setBackground(cantos((cor & 0xFFFFFF) | 0x2B000000, 15)); v.setPadding(d(11), d(11), d(11), d(11)); v.setDuplicateParentStateEnabled(true);
        v.setImageTintList(foco(TINTA, cor)); return v;
    }
    /** Cartao que se abre ou liga: icone, nome, explicacao e, se houver, um controle a direita. */
    class Item extends LinearLayout {
        final TextView nome, det;
        Item(int i, int cor, String n, String e, View fim, Runnable r) {
            super(Painel.this); setGravity(Gravity.CENTER_VERTICAL); setPadding(d(18), d(15), d(18), d(15)); setMinimumHeight(d(84)); setBackground(fundo(CARTAO, 20)); setFocusable(true); setDefaultFocusHighlightEnabled(false); setOnClickListener(v -> r.run());
            nome = texto(n, 24, 0, true); nome.setTextColor(foco(TINTA, cor == VERMELHO ? 0xFFF08A82 : BRANCO)); det = texto(e, 18, 0, false); det.setTextColor(foco(0xFF45546A, CINZA)); det.setLineSpacing(0, 1.12f); det.setVisibility(e.isEmpty() ? GONE : VISIBLE);
            addView(icone(i, cor), new LayoutParams(d(50), d(50))); addView(coluna(nome, det, 6), margem(0, -2, 1, d(16), 0, fim == null ? 0 : d(14))); if (fim != null) { fim.setDuplicateParentStateEnabled(true); addView(fim); }
        }
    }
    Item item(int i, int cor, String n, String e, View fim, Runnable r) { Item x = new Item(i, cor, n, e, fim, r); corpo.addView(x, margem(-1, -2, 0, 0, d(12), 0)); return x; }

    /** Cartao com as opcoes a vista: um toque (ou A) escolhe, sem abrir janela. A escolhida leva a marca, nao so a cor. */
    class Escolha extends LinearLayout {
        final TextView det; private final TextView[] op; private final String[] nomes; int atual = -1;
        Escolha(int i, int cor, String n, String[] nomes, java.util.function.IntConsumer r) {
            super(Painel.this); this.nomes = nomes; setOrientation(VERTICAL); setPadding(d(18), d(15), d(18), d(16)); setBackground(cantos(CARTAO, 20));
            LinearLayout c = new LinearLayout(Painel.this); c.setGravity(Gravity.CENTER_VERTICAL); c.addView(icone(i, cor), new LayoutParams(d(50), d(50)));
            det = texto("", 18, CINZA, false); det.setLineSpacing(0, 1.12f); c.addView(coluna(texto(n, 24, BRANCO, true), det, 6), margem(0, -2, 1, d(16), 0, 0)); addView(c);
            LinearLayout t = new LinearLayout(Painel.this); t.setPadding(d(5), d(5), d(5), d(5)); t.setBackground(cantos(0xFF0C111A, 16)); addView(t, margem(-1, d(62), 0, 0, d(14), 0)); op = new TextView[nomes.length];
            for (int k = 0; k < nomes.length; k++) {
                int q = k; TextView b = op[k] = texto(nomes[k], 21, BRANCO, true); b.setGravity(Gravity.CENTER); b.setSingleLine(true); b.setEllipsize(TextUtils.TruncateAt.END); b.setPadding(d(6), 0, d(6), 0); b.setFocusable(true); b.setDefaultFocusHighlightEnabled(false);
                b.setOnClickListener(v -> { if (q != atual) { poe(q); r.accept(q); } }); t.addView(b, margem(0, -1, 1, k == 0 ? 0 : d(5), 0, 0));
            }
            poe(-1);
        }
        void poe(int n) {
            atual = n;
            for (int k = 0; k < op.length; k++) { boolean s = k == n; op[k].setText(s ? "\u2713  " + nomes[k] : nomes[k]); op[k].setSelected(s); op[k].setTextColor(foco(TINTA, s ? Color.WHITE : 0xFFB4BFCE)); op[k].setBackground(fundo(s ? 0xFF2F6FAE : 0, 12)); }
        }
    }
    Escolha escolha(int i, int cor, String n, String[] nomes, java.util.function.IntConsumer r) { Escolha x = new Escolha(i, cor, n, nomes, r); corpo.addView(x, margem(-1, -2, 0, 0, d(14), 0)); return x; }

    /** Chave desenhada: some a duvida de "ligado" so pela cor, porque a bolinha tambem muda de lado. */
    class Chave extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); boolean ligada; private float x;
        Chave() { super(Painel.this); setLayoutParams(new LinearLayout.LayoutParams(d(68), d(38))); }
        void poe(boolean s) { boolean anima = isLaidOut() && s != ligada; ligada = s; if (!anima) { x = s ? 1 : 0; invalidate(); return; }
            android.animation.ValueAnimator v = android.animation.ValueAnimator.ofFloat(x, s ? 1 : 0); v.setDuration(140); v.addUpdateListener(a -> { x = (Float) a.getAnimatedValue(); invalidate(); }); v.start(); }
        @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), r = h / 2; p.setColor(ligada ? 0xFF3B86C8 : isFocusedPai() ? 0xFF8D9BB0 : 0xFF333E50); c.drawRoundRect(0, 0, getWidth(), h, r, r, p); p.setColor(Color.WHITE); c.drawCircle(r + (getWidth() - h) * x, r, r - d(5), p);
        }
        private boolean isFocusedPai() { return getParent() instanceof View && ((View) getParent()).isFocused(); }
    }
    /** Seta de "abre outra pagina". */
    TextView seta() { TextView t = texto("\u203A", 34, 0, false); t.setTextColor(foco(TINTA, 0xFF6C7A8E)); t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); return t; }

    /** Confirmacao no mesmo visual; comeca em Cancelar. */
    void confirma(int titulo, int aviso, int sim, Runnable r) {
        Dialog j = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar) { @Override public boolean dispatchKeyEvent(KeyEvent e) { return teclas(e, this, getCurrentFocus(), this::dismiss) || super.dispatchKeyEvent(e); } };
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(d(30), d(28), d(30), d(26)); GradientDrawable g = cantos(0xFF182131, 26); g.setStroke(d(2), 0xFF2C3A50); l.setBackground(g);
        l.addView(texto(getString(titulo), 28, BRANCO, true)); TextView a = texto(getString(aviso), 21, 0xFFC4CCD8, false); a.setLineSpacing(0, 1.2f); l.addView(a, margem(-1, -2, 0, 0, d(14), 0));
        LinearLayout b = new LinearLayout(this); TextView nao = botao(getString(android.R.string.cancel), 0xFF27344A, j::dismiss), ok = botao(getString(sim), 0xFFA8433C, () -> { j.dismiss(); r.run(); });
        b.addView(nao, margem(0, d(62), 1, 0, 0, 0)); b.addView(ok, margem(0, d(62), 1, d(12), 0, 0)); l.addView(b, margem(-1, -2, 0, 0, d(24), 0));
        j.setContentView(l); Window w = j.getWindow(); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0)); w.setLayout(d(600), ViewGroup.LayoutParams.WRAP_CONTENT); w.setDimAmount(.7f); telaCheia(w); j.show(); nao.requestFocus();
    }
    TextView botao(String t, int cor, Runnable r) { TextView b = texto(t, 22, 0, true); b.setTextColor(foco(TINTA, BRANCO)); b.setGravity(Gravity.CENTER); b.setBackground(fundo(cor, 16)); b.setFocusable(true); b.setDefaultFocusHighlightEnabled(false); b.setOnClickListener(v -> r.run()); return b; }

    /** O simbolo da animacao de inicio. */
    private class Simbolo extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); Simbolo() { super(Painel.this); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onDraw(Canvas c) {
            float m = getWidth() / 2f, q = m * .8f; c.translate(m, m); p.setStyle(Paint.Style.FILL); p.setColor(0xFF1A2C40); c.drawRoundRect(-q, -q, q, q, q * .28f, q * .28f, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(q * .11f); p.setColor(AZUL); c.drawRoundRect(-q, -q, q, q, q * .28f, q * .28f, p); p.setStyle(Paint.Style.FILL); p.setColor(BRANCO); c.drawRoundRect(q * .47f, -q * .74f, q * .74f, -q * .47f, q * .08f, q * .08f, p);
        }
    }
}
