package gbdroid.wizard;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

/** Senha da rede, com o teclado do sistema, no visual do assistente. Fica na metade de cima: o teclado ocupa a de baixo. */
final class Senha extends LinearLayout {
    private final float u; private final EditText campo; private final TextView aviso, ver; private final Runnable sai; private final Consumer<String> ok; private boolean visivel;

    Senha(Context c, float u, String rede, boolean errou, Consumer<String> ok, Runnable sai) {
        super(c); this.u = u; this.ok = ok; this.sai = sai;
        setOrientation(VERTICAL); setGravity(Gravity.CENTER_HORIZONTAL); setPadding(d(56), d(34), d(56), 0); setBackgroundColor(0xFF0E1521); setClickable(true);
        texto(rede, 30, 0xFFFFFFFF, true, 0); texto(c.getString(R.string.redes_senha), 21, 0xFFB6C1D0, false, 6);
        campo = new EditText(c); campo.setSingleLine(true); campo.setTextColor(0xFFFFFFFF); campo.setTextSize(TypedValue.COMPLEX_UNIT_PX, 26 * u); campo.setPadding(d(24), 0, d(24), 0);
        campo.setBackground(fundo(0xFF24364E, 0xFF6FB3E8, 0xFF1A2231)); campo.setDefaultFocusHighlightEnabled(false); campo.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        campo.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN); mostra(false);
        campo.setOnEditorActionListener((v, a, e) -> { if (a != EditorInfo.IME_ACTION_DONE && (e == null || e.getAction() != KeyEvent.ACTION_DOWN)) return false; manda(); return true; });
        LayoutParams p = new LayoutParams(-1, d(70)); p.topMargin = d(16); addView(campo, p);
        LinearLayout h = new LinearLayout(c); p = new LayoutParams(-1, d(62)); p.topMargin = d(14); addView(h, p);
        botao(h, c.getString(R.string.redes_conectar), v -> manda()); ver = botao(h, c.getString(R.string.redes_mostrar), v -> mostra(!visivel)); botao(h, c.getString(R.string.voltar), v -> fecha());
        aviso = texto(errou ? c.getString(R.string.redes_falhou) : "", 20, 0xFFFF9A90, false, 12); aviso.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    }
    void abre() { campo.requestFocus(); campo.postDelayed(() -> teclado(true), 250); }
    private void fecha() { teclado(false); sai.run(); }
    private void manda() {
        String s = campo.getText().toString(); if (s.length() < 8 || s.length() > 63) { aviso.setText(R.string.redes_curta); return; }
        teclado(false); ok.accept(s);
    }
    private void mostra(boolean s) {
        visivel = s; int i = campo.getSelectionEnd();
        campo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | (s ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD)); campo.setTypeface(Typeface.DEFAULT);
        campo.setSelection(Math.max(0, i)); if (ver != null) ver.setText(s ? R.string.redes_ocultar : R.string.redes_mostrar);
    }
    private void teclado(boolean s) { InputMethodManager m = getContext().getSystemService(InputMethodManager.class); if (s) m.showSoftInput(campo, 0); else m.hideSoftInputFromWindow(getWindowToken(), 0); }
    boolean tecla(KeyEvent e) {
        boolean um = e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled(); View v = findFocus();
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: if (um) fecha(); return true;
            case KeyEvent.KEYCODE_BUTTON_START: if (um) manda(); return true;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_DPAD_CENTER: if (um && v == campo) teclado(true); else if (um && v != null) v.performClick(); return true;
        }
        return false;
    }

    private int d(float v) { return Math.round(v * u); }
    private GradientDrawable forma(int cor, int borda) { GradientDrawable g = new GradientDrawable(); g.setColor(cor); g.setCornerRadius(d(18)); if (borda != 0) g.setStroke(d(3), borda); return g; }
    private StateListDrawable fundo(int foco, int borda, int normal) { StateListDrawable s = new StateListDrawable(); s.addState(new int[]{android.R.attr.state_focused}, forma(foco, borda)); s.addState(new int[0], forma(normal, 0)); return s; }
    private TextView texto(String t, float tam, int cor, boolean forte, int topo) {
        TextView v = new TextView(getContext()); v.setText(t); v.setTextColor(cor); v.setTextSize(TypedValue.COMPLEX_UNIT_PX, tam * u); v.setGravity(Gravity.CENTER); if (forte) { v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); v.setSingleLine(true); v.setEllipsize(android.text.TextUtils.TruncateAt.END); }
        LayoutParams p = new LayoutParams(-1, -2); p.topMargin = d(topo); addView(v, p); return v;
    }
    private TextView botao(LinearLayout l, String t, OnClickListener f) {
        TextView v = new TextView(getContext()); v.setText(t); v.setGravity(Gravity.CENTER); v.setTextSize(TypedValue.COMPLEX_UNIT_PX, 22 * u); v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); v.setSingleLine(true);
        v.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF10151E, 0xFFDDE3EC})); v.setBackground(fundo(0xFFEEF2F8, 0, 0x24FFFFFF)); v.setFocusable(true); v.setClickable(true); v.setDefaultFocusHighlightEnabled(false); v.setOnClickListener(f);
        LayoutParams p = new LayoutParams(0, -1, 1); if (l.getChildCount() > 0) p.leftMargin = d(12); l.addView(v, p); return v;
    }
}
