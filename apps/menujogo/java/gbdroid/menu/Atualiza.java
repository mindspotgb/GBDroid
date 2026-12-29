package gbdroid.menu;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONObject;

/** Atualizacao do GBDroid: compara a versao instalada com a ultima publicada no GitHub. So consulta quando a pagina abre ou a pedido.
 *  Ainda NAO instala: a gravacao pelo proprio aparelho entra em instala(), depois de provada; ate la, o caminho e o instalador no computador. */
public class Atualiza extends Painel {
    private static final String REPO = "mindspotgb/GBDroid", PAGINA = "https://github.com/" + REPO + "/releases/latest";
    private static final int LIMITE = 1 << 20;

    private Emblema emblema; private TextView nome, det, quando, sim, denovo; private LinearLayout quadro, dados, extra; private boolean buscando;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); topo(getString(R.string.at_titulo), "GBDroid");
        quadro = coluna(); quadro.setGravity(Gravity.CENTER); quadro.setPadding(d(28), d(22), d(28), d(24)); quadro.setBackground(cantos(CARTAO, 24)); corpo.addView(quadro, margem(-1, -2, 1, 0, d(20), 0));
        emblema = new Emblema(); quadro.addView(emblema, new LinearLayout.LayoutParams(d(188), d(188)));
        nome = texto("", 32, BRANCO, true); nome.setGravity(Gravity.CENTER); nome.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); quadro.addView(nome, margem(-1, -2, 0, 0, d(16), 0));
        det = texto("", 21, 0xFFB4BFCE, false); det.setGravity(Gravity.CENTER); det.setLineSpacing(0, 1.15f); quadro.addView(det, margem(-1, -2, 0, 0, d(9), 0));
        dados = new LinearLayout(this); dado(R.string.at_instalada, 0).setText("GBDroid " + instalada()); quando = dado(R.string.at_ultima, 12); quando.setText("\u2014"); corpo.addView(dados, margem(-1, -2, 0, 0, d(12), 0));
        LinearLayout l = new LinearLayout(this); corpo.addView(l, margem(-1, -2, 0, 0, d(12), 0));
        sim = botao(getString(R.string.at_como), 0xFF2F6FAE, this::instala); l.addView(sim, margem(0, d(78), 1, 0, 0, d(12))); sim.setVisibility(View.GONE);
        denovo = botao(getString(R.string.at_procurar), 0xFF2F6FAE, this::busca); l.addView(denovo, margem(0, d(78), 1, 0, 0, 0)); for (TextView b1 : new TextView[]{sim, denovo}) b1.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, b1.getTextSize() * 1.1f);
        extra = coluna(); corpo.addView(extra, margem(-1, -2, 0, 0, 0, 0)); denovo.requestFocus(); busca();
    }
    private LinearLayout coluna() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private TextView dado(int t, int vao) {
        LinearLayout l = coluna(); l.setPadding(d(20), d(14), d(16), d(14)); l.setBackground(cantos(CARTAO, 18)); l.addView(texto(getString(t), 17, CINZA, false));
        TextView v = texto("", 22, BRANCO, true); l.addView(v, margem(-1, -2, 0, 0, d(7), 0)); dados.addView(l, margem(0, -2, 1, d(vao), 0, 0)); return v;
    }

    static String instalada() {
        try { return new String(Files.readAllBytes(new File("/system/etc/gbdroid/versao").toPath()), StandardCharsets.UTF_8).trim(); } catch (IOException x) { return ""; }
    }
    /** "v1.0.2" contra "0.10.21", numero a numero. Texto que nao for versao nunca conta como nova. */
    static boolean maisNova(String nova, String atual) {
        String n = nova.replaceFirst("^[vV]", ""), t = atual.replaceFirst("^[vV]", "");
        if (!n.matches("\\d{1,6}(\\.\\d{1,6}){0,3}") || !t.matches("\\d{1,6}(\\.\\d{1,6}){0,3}")) return false;
        String[] a = n.split("\\."), b = t.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? Integer.parseInt(a[i]) : 0, y = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }
    private static HttpURLConnection liga(String u) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000); c.setInstanceFollowRedirects(false); c.setRequestProperty("User-Agent", "GBDroid"); return c;
    }
    /** null: nada publicado ainda. A versao vem do desvio da pagina publica; a API aceita so 60 consultas por hora por rede e serve apenas para as novidades. */
    private static JSONObject consulta() throws Exception {
        String v; HttpURLConnection c = liga(PAGINA);
        try {
            int r = c.getResponseCode(); if (r == 404) return null; if (r != 301 && r != 302) throw new IOException("HTTP " + r);
            String l = c.getHeaderField("Location"); int k = l == null ? -1 : l.indexOf("/releases/tag/"); if (k < 0) return null;
            v = Uri.decode(l.substring(k + 14));
        } finally { c.disconnect(); }
        JSONObject o = new JSONObject().put("tag_name", v);
        if (maisNova(v, instalada())) try { o.put("body", novidades(v)); } catch (Exception x) { Log.w("GBDAtualiza", "novidades: " + x); }
        return o;
    }
    private static String novidades(String v) throws Exception {
        HttpURLConnection c = liga("https://api.github.com/repos/" + REPO + "/releases/tags/" + Uri.encode(v));
        try {
            c.setRequestProperty("Accept", "application/vnd.github+json"); if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream e = c.getInputStream()) {
                ByteArrayOutputStream s = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
                while ((n = e.read(b)) > 0) { s.write(b, 0, n); if (s.size() > LIMITE) throw new IOException("grande demais"); }
                JSONObject o = new JSONObject(s.toString("UTF-8")); return o.isNull("body") ? "" : o.optString("body");
            }
        } finally { c.disconnect(); }
    }

    private void diz(int estado, String n, String e) { emblema.poe(estado); nome.setText(n); det.setText(e); det.setVisibility(e.isEmpty() ? View.GONE : View.VISIBLE); }
    private void busca() {
        if (buscando) return;
        buscando = true; extra.removeAllViews(); diz(BUSCANDO, getString(R.string.at_buscando), "");
        new Thread(() -> {
            JSONObject o = null; boolean falhou = false;
            try { o = consulta(); } catch (Exception x) { falhou = true; Log.w("GBDAtualiza", x.toString()); }
            JSONObject f = o; boolean ruim = falhou;
            runOnUiThread(() -> { buscando = false; if (!isDestroyed()) mostra(f, ruim); });
        }).start();
    }
    private void mostra(JSONObject o, boolean falhou) {
        String v = o == null ? "" : o.optString("tag_name").trim(); boolean nova = !falhou && maisNova(v, instalada());
        if (!falhou) quando.setText(android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date()));
        int lado = d(nova ? 124 : 188); emblema.getLayoutParams().height = lado; emblema.getLayoutParams().width = lado; emblema.requestLayout(); dados.setVisibility(nova ? View.GONE : View.VISIBLE);   // com versao nova, o espaco e das novidades
        boolean era = denovo.isFocused() || sim.isFocused(); sim.setVisibility(nova ? View.VISIBLE : View.GONE); denovo.setBackground(fundo(nova ? 0xFF27344A : 0xFF2F6FAE, 16)); if (era) (nova ? sim : denovo).requestFocus();
        if (falhou) { diz(FALHOU, getString(R.string.at_falhou), getString(R.string.at_falhou_det)); return; }
        if (!nova) { diz(EM_DIA, getString(R.string.at_em_dia), getString(R.string.at_em_dia_det)); return; }
        diz(NOVA, getString(R.string.at_nova, v.replaceFirst("^[vV]", "")), getString(R.string.at_como_det) + "\n" + getString(R.string.at_instalada) + ": " + instalada());
        String n = o.optString("body").replace("\r", "").replaceAll("(?m)^#+\\s*", "").replaceAll("(?m)^[-*]\\s+", "\u2022 ").replaceAll("[*`]", "").trim(); if (n.isEmpty()) return;
        LinearLayout l = coluna(); l.setPadding(d(22), d(20), d(22), d(20)); l.setBackground(cantos(CARTAO, 20)); l.addView(texto(getString(R.string.at_novidades), 21, 0xFF8FB8DC, true));
        TextView t = texto(n.length() > 1500 ? n.substring(0, 1500) + "\u2026" : n, 20, 0xFFC4CCD8, false); t.setLineSpacing(0, 1.25f); l.addView(t, margem(-1, -2, 0, 0, d(12), 0)); extra.addView(l, margem(-1, -2, 0, 0, d(12), 0));
    }
    private static final int BUSCANDO = 0, EM_DIA = 1, NOVA = 2, FALHOU = 3;
    /** Situacao num relance: anel girando, visto, seta ou exclamacao. O desenho muda junto com a cor. */
    private class Emblema extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final Path g = new Path(); private int e; private long desde;
        Emblema() { super(Atualiza.this); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        void poe(int n) { e = n; desde = SystemClock.uptimeMillis(); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float m = getWidth() / 2f, r = m * .64f, k = m / 94; long t = SystemClock.uptimeMillis() - desde; float f = Math.min(1, t / 420f); f = 1 - (1 - f) * (1 - f) * (1 - f);
            int cor = e == EM_DIA ? VERDE : e == FALHOU ? AMBAR : AZUL; c.translate(m, m);
            p.setStyle(Paint.Style.FILL); p.setShader(new RadialGradient(0, 0, m, (cor & 0xFFFFFF) | 0x4D000000, cor & 0xFFFFFF, Shader.TileMode.CLAMP)); c.drawCircle(0, 0, m, p); p.setShader(null);
            p.setColor(0xFF101722); c.drawCircle(0, 0, r, p); p.setColor((cor & 0xFFFFFF) | 0x24000000); c.drawCircle(0, 0, r, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeWidth(6 * k); p.setColor((cor & 0xFFFFFF) | 0x40000000); c.drawCircle(0, 0, r, p); p.setColor(cor);
            if (e == BUSCANDO) { c.drawArc(-r, -r, r, r, t * .3f % 360 - 90, 90, false, p); postInvalidateOnAnimation(); } else c.drawArc(-r, -r, r, r, -90, 360 * f, false, p);
            p.setStrokeWidth(9 * k); p.setColor(BRANCO); float q = 22 * k; g.rewind();
            if (e == EM_DIA) { g.moveTo(-q, q * .05f); g.lineTo(-q * .28f, q * .75f); g.lineTo(q * 1.05f, -q * .7f); }
            else if (e == FALHOU) { g.moveTo(0, -q); g.lineTo(0, q * .25f); g.moveTo(0, q * .98f); g.lineTo(0, q); }
            else { g.moveTo(0, -q); g.lineTo(0, q * .5f); g.moveTo(-q * .7f, -q * .15f); g.lineTo(0, q * .55f); g.lineTo(q * .7f, -q * .15f); g.moveTo(-q * .85f, q * 1.1f); g.lineTo(q * .85f, q * 1.1f); }
            c.drawPath(g, p); if (f < 1 && e != BUSCANDO) postInvalidateOnAnimation();
        }
    }
    private void instala() { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PAGINA))); } catch (Exception x) { Log.w("GBDAtualiza", x.toString()); } }
}
