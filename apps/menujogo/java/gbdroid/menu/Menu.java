package gbdroid.menu;

import android.app.Activity;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AnimationUtils;
import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Menu de jogo do GBDroid. O que exige root vai como pedido em files/, lido pelo menu.sh do modulo. */
public class Menu extends Activity {
    static final int BRILHO = 0, VOLUME = 1, DESEMPENHO = 2, GOOGLE = 3, ABXY = 4, DIRECIONAL = 5, RELOGIO = 6, MONITOR = 7, FILTRO = 8, TAMANHO = 9, FOTO = 10, FECHAR = 11, DESLIGAR = 12, REINICIAR = 13, AJUSTES = 14, ENERGIA = 15, WIFI = 16, MOSTRA = 17, CANTO = 18, APARELHO = 19;
    /** Paginas: a principal so com o que se usa na hora. */
    static final int INICIO = 0, DO_JOGO = 1, DE_ENERGIA = 2, DO_MONITOR = 3, DO_APARELHO = 4;
    static final int[] NOMES = {R.string.economia, R.string.automatico, R.string.maximo}, GOOGLES = {R.string.g_ligado, R.string.g_suspenso},
            BOTOES = {R.string.normal, R.string.trocados}, DIRECOES = {R.string.normal, R.string.como_analogico}, SIMNAO = {R.string.desligado, R.string.ligado},
            MONITORES = {R.string.desligado, R.string.fps, R.string.barra, R.string.painel}, CANTOS = {R.string.cima_esq, R.string.cima_dir, R.string.baixo_esq, R.string.baixo_dir},
            FILTROS = {R.string.sem, R.string.linhas, R.string.lcd, R.string.crt, R.string.lcd3x}, TAMANHOS = {R.string.t2, R.string.t3, R.string.t4, R.string.t5};

    /** Na ordem das constantes acima. */
    static final int[] ROTULOS = {R.string.brilho, R.string.volume, R.string.desempenho, R.string.google, R.string.botoes, R.string.direcional,
            R.string.relogio, R.string.monitor, R.string.filtro, R.string.tamanho, R.string.capturar, R.string.fechar_jogo, R.string.desligar, R.string.reiniciar, R.string.ajustes_jogo, R.string.energia, R.string.wifi_repouso, R.string.mostrar, R.string.posicao, R.string.ajustes_aparelho};

    private Tela tela;
    private AudioManager som;
    private final List<Integer> itens = new ArrayList<>();
    private int pagina, sel, confirma = -1, modo = 1, bateria = -1, filtro, tamanho = 3;
    private boolean carregando, suspende, troca, analogico;
    private String jogo, nomeJogo;
    private Drawable icone;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        som = getSystemService(AudioManager.class);
        Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i != null) {
            bateria = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            carregando = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        }
        achaJogo();
        if (jogo != null) {   // valem para o app aberto e ficam lembrados
            modo = Perfil.modo(this, jogo); suspende = Perfil.suspende(this, jogo);
            troca = Perfil.troca(this, jogo); analogico = Perfil.analogico(this, jogo);
            filtro = Perfil.filtro(this, jogo); tamanho = Perfil.tamanho(this, jogo);
        }
        monta(INICIO, BRILHO);
        tela = new Tela();
        setContentView(tela);
        escondeBarras();
        tela.requestFocus();
    }

    private void monta(int pg, int onde) {
        pagina = pg; confirma = -1; itens.clear();
        if (pg == INICIO) {
            itens.add(BRILHO); itens.add(VOLUME);
            if (jogo != null) itens.add(AJUSTES);
            itens.add(MONITOR); itens.add(FOTO);
            if (jogo != null) itens.add(FECHAR);
            itens.add(REINICIAR); itens.add(DESLIGAR);   // na raiz; a pagina Energia saiu
        } else if (pg == DO_JOGO) {
            itens.add(DESEMPENHO); itens.add(FILTRO); if (filtro > 0) itens.add(TAMANHO);
            itens.add(ABXY); itens.add(DIRECIONAL); if (!Perfil.doGoogle(jogo)) itens.add(GOOGLE);
        } else if (pg == DO_MONITOR) { itens.add(MOSTRA); if (Perfil.monitor(this) > 0) itens.add(CANTO); }
        else { itens.add(DESLIGAR); itens.add(REINICIAR); }
        Monitor.noMenu(this, pg != DO_MONITOR);   // nos ajustes dele, aparece de verdade
        sel = Math.max(0, itens.indexOf(onde));
        if (tela != null) { tela.abre = .35f; tela.invalidate(); }
    }
    /** B: desfaz a confirmacao, volta a pagina principal ou fecha. */
    private void volta() {
        if (confirma >= 0) { confirma = -1; tela.invalidate(); }
        else if (pagina != INICIO) monta(INICIO, pagina == DO_JOGO ? AJUSTES : pagina == DO_MONITOR ? MONITOR : ENERGIA);
        else sai();
    }

    @SuppressWarnings("deprecation")
    private void escondeBarras() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    /** Segurar Power de novo fecha o menu. */
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); sai(); }
    @Override protected void onStart() { super.onStart(); Monitor.noMenu(this, pagina != DO_MONITOR); }
    @Override protected void onStop() { Monitor.noMenu(this, false); super.onStop(); finish(); }
    private void sai() { finish(); overridePendingTransition(0, 0); }

    /** Ultimo app em primeiro plano antes do menu, menos a tela inicial. */
    private void achaJogo() {
        try {
            String p = doScript();
            if (p == null) p = doAndroid();
            if (p == null || p.equals("android") || p.equals("com.android.systemui")) return;
            PackageManager pm = getPackageManager();
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0))
                if (r.activityInfo.packageName.equals(p) && !p.equals("com.android.settings")) return;
            nomeJogo = pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString();
            icone = pm.getApplicationIcon(p);
            jogo = p;
        } catch (Exception x) { Log.w("GBDMenu", x); }
    }

    /** O menu.sh anota na hora qual app abriu. */
    private String doScript() {
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(new File(getFilesDir(), "atual")))) {
            String p = r.readLine();
            return p == null || p.isEmpty() ? null : p;
        } catch (Exception x) { return null; }
    }
    /** Reserva: no primeiro minuto depois de ligar, o Android entrega estes eventos com atraso. */
    private String doAndroid() {
        long t = System.currentTimeMillis();
        UsageEvents ev = getSystemService(UsageStatsManager.class).queryEvents(t - 24 * 3600_000L, t + 1000);
        UsageEvents.Event e = new UsageEvents.Event();
        String p = null;
        while (ev != null && ev.getNextEvent(e))
            if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED && !getPackageName().equals(e.getPackageName())
                    && !String.valueOf(e.getClassName()).endsWith(".FallbackHome")) p = e.getPackageName();
        return p;
    }

    private void pede(String texto) { Perfil.grava(new File(getFilesDir(), "p" + SystemClock.elapsedRealtimeNanos()), texto); }

    private void poe(int m, boolean s) {
        if (m == modo && s == suspende) return;
        modo = m; suspende = s;
        Perfil.salva(this, jogo, m, s);
        pede("perfil " + jogo);
    }

    /** Os botoes so mudam quando o jogo volta ao primeiro plano: aqui dentro A e B ficam no padrao. */
    private void poeControle(boolean t, boolean a) {
        if (t == troca && a == analogico) return;
        troca = t; analogico = a;
        Perfil.controle(this, jogo, t, a);
    }

    /** Aparece na hora; o menu.sh recebe o pedido para tirar quando o app sair da frente. */
    private void poeFiltro(int f, int t) {
        if (f == filtro && t == tamanho) return;
        filtro = f; tamanho = t;
        Perfil.poeFiltro(this, jogo, f, t);
        Filtro.mostra(this, f, t);
        pede("filtro " + jogo);
        int i = itens.indexOf(TAMANHO);
        if (f > 0 && i < 0) itens.add(itens.indexOf(FILTRO) + 1, TAMANHO);
        else if (f == 0 && i >= 0) itens.remove(i);
    }

    private boolean ehEscolha(int it) { return it >= DESEMPENHO && it <= TAMANHO && it != MONITOR || it >= WIFI && it != APARELHO; }
    private int[] opcoes(int it) { return it == DESEMPENHO ? NOMES : it == GOOGLE ? GOOGLES : it == ABXY ? BOTOES : it == DIRECIONAL ? DIRECOES : it == MONITOR || it == MOSTRA ? MONITORES : it == CANTO ? CANTOS : it == FILTRO ? FILTROS : it == TAMANHO ? TAMANHOS : SIMNAO; }
    private int escolhida(int it) { return it == DESEMPENHO ? modo : it == MONITOR || it == MOSTRA ? Perfil.monitor(this) : it == CANTO ? Perfil.canto(this) : it == FILTRO ? filtro : it == TAMANHO ? tamanho - 2 : (it == GOOGLE ? suspende : it == ABXY ? troca : it == DIRECIONAL ? analogico : it == WIFI ? Perfil.wifi(this) : Perfil.relogio(this)) ? 1 : 0; }
    private void escolhe(int it, int n) {
        n = Math.max(0, Math.min(opcoes(it).length - 1, n));
        if (it == DESEMPENHO) poe(n, suspende);
        else if (it == GOOGLE) poe(modo, n == 1);
        else if (it == ABXY) poeControle(n == 1, analogico);
        else if (it == DIRECIONAL) poeControle(troca, n == 1);
        else if (it == FILTRO) poeFiltro(n, tamanho);
        else if (it == TAMANHO) poeFiltro(filtro, n + 2);
        else if (it == WIFI) Perfil.poeWifi(this, n == 1);
        else if (it == CANTO) { Perfil.poeCanto(this, n); Monitor.arruma(this); }
        else if (it == MOSTRA) {
            int a = Perfil.monitor(this);
            if (n == a) return;
            Perfil.poeMonitor(this, n);
            if (Math.min(2, n) != Math.min(2, a)) pede("monitor"); else Monitor.arruma(this);   // de barra para painel a medida e a mesma
            if (n > 0 && a == 0) itens.add(CANTO); else if (n == 0) itens.remove((Integer) CANTO);
        }
        else Perfil.poeRelogio(this, n == 1);
    }

    /** Escala do brilho pela percepcao: 0 a 100 na tela, ao quadrado no valor. */
    private int brilho() { return (int) Math.round(Math.sqrt(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 102) / 255.0) * 100); }
    private void poeBrilho(int p) {
        p = Math.max(10, Math.min(100, p));
        try { Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, (int) Math.round(p * p / 10000.0 * 255)); }
        catch (Exception x) { Log.w("GBDMenu", x); }
    }
    private int volMax() { return som.getStreamMaxVolume(AudioManager.STREAM_MUSIC); }
    private int vol() { return som.getStreamVolume(AudioManager.STREAM_MUSIC); }
    private void poeVol(int v) { som.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(0, Math.min(volMax(), v)), 0); }

    private void ajusta(int d) {
        int it = itens.get(sel);
        if (it == BRILHO) poeBrilho((int) Math.round(brilho() / 5.0) * 5 + 5 * d);
        else if (it == VOLUME) poeVol(vol() + d);
        else if (ehEscolha(it)) escolhe(it, escolhida(it) + d);
        tela.invalidate();
    }

    private void aciona() {
        int it = itens.get(sel);
        if (ehEscolha(it)) escolhe(it, (escolhida(it) + 1) % opcoes(it).length);
        else if (it == FOTO) { pede("foto"); sai(); return; }
        else if (it == AJUSTES) { monta(DO_JOGO, -1); return; }
        else if (it == ENERGIA) { monta(DE_ENERGIA, -1); return; }
        else if (it == MONITOR) { monta(DO_MONITOR, -1); return; }
        else if (it == DESLIGAR || it == REINICIAR) { if (confirma == it) { pede(it == DESLIGAR ? "desligar" : "reiniciar"); sai(); return; } confirma = it; }   // na raiz: 1o A confirma, 2o executa
        else if (it == FECHAR) {
            if (confirma == it) {
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                pede("fechar " + jogo); sai(); return;
            }
            confirma = it;
        }
        tela.invalidate();
    }

    private void move(int d) { confirma = -1; sel = (sel + d + itens.size()) % itens.size(); tela.invalidate(); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        boolean desce = e.getAction() == KeyEvent.ACTION_DOWN, primeira = desce && e.getRepeatCount() == 0;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP: if (desce) move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (desce) move(1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: if (desce) ajusta(-1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (desce) ajusta(1); return true;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: if (primeira) aciona(); return true;
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK:
                if (primeira) volta();
                return true;
            case KeyEvent.KEYCODE_VOLUME_UP: if (desce) { poeVol(vol() + 1); tela.invalidate(); } return true;
            case KeyEvent.KEYCODE_VOLUME_DOWN: if (desce) { poeVol(vol() - 1); tela.invalidate(); } return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Visual do GBHome: painel arredondado sobre o jogo escurecido, linha escolhida clara e dicas no rodape. */
    private class Tela extends View {
        private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Typeface forte = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private float u, w, esq, dir, topo, alt, base, xVolta, abre, yDicas; private int toque = -1; private long antes; private Shader rodape;

        Tela() { super(Menu.this); setFocusable(true); setFocusableInTouchMode(true); setDefaultFocusHighlightEnabled(false); }
        private float texto(Canvas c, String t, float x, float y, float tam, int cor, Paint.Align al, float max) {
            p.setTextSize(tam * u); p.setColor(cor); p.setTextAlign(al);
            String s = TextUtils.ellipsize(t, p, max, TextUtils.TruncateAt.END).toString(); c.drawText(s, x, y, p); return p.measureText(s);
        }

        @Override protected void onDraw(Canvas c) {
            w = getWidth(); float h = getHeight(); u = Math.min(w, h) / 720f;
            long t = AnimationUtils.currentAnimationTimeMillis();
            if (abre < 1) { abre = Math.min(1, abre + (antes == 0 ? 16 : Math.min(40, t - antes)) / 160f); antes = t; postInvalidateOnAnimation(); } else antes = 0;
            float f = 1 - (1 - abre) * (1 - abre), cx = w / 2; int n = itens.size();
            c.drawColor(pagina == INICIO ? (int) (0xC4 * f) << 24 | 0x05070A : 0xC405070A);
            if (rodape == null) rodape = new LinearGradient(0, h / 2 + 270 * u, 0, h / 2 + 302 * u, 0x0005070A, 0xFF05070A, Shader.TileMode.CLAMP);
            esq = cx - 316 * u; dir = cx + 316 * u; alt = 64 * u; float cab = 112 * u, tudo = cab + n * alt + 20 * u;
            float y0 = (h - 60 * u - tudo) / 2 + (1 - f) * 36 * u; topo = y0 + cab; base = y0 + tudo;
            p.setColor(0xFF000000);
            p.setShader(rodape); c.drawRect(0, h / 2 + 270 * u, w, h, p); p.setShader(null);   // o app de tras tambem tem dicas ali
            r.set(esq, y0, dir, base); p.setColor(0xF7171D28); c.drawRoundRect(r, 26 * u, 26 * u, p);
            cabeca(c, y0);
            for (int i = 0; i < n; i++) linha(c, i, itens.get(i));
            yDicas = pagina == DO_MONITOR ? base + 50 * u : h / 2 + 334 * u;   // embaixo pode estar o proprio monitor
            dicas(c, cx, yDicas);
        }
        private void cabeca(Canvas c, float y) {
            float x = esq + 32 * u; boolean ic = icone != null && pagina < DE_ENERGIA;
            if (ic) { icone.setBounds((int) x, (int) (y + 22 * u), (int) (x + 68 * u), (int) (y + 90 * u)); icone.draw(c); x += 86 * u; }
            String hora = DateFormat.getTimeFormat(Menu.this).format(new Date()), bat = (carregando ? getString(R.string.carregando) + "  " : "") + bateria + "%";
            p.setTypeface(forte); texto(c, hora, dir - 32 * u, y + 52 * u, 28, 0xFFFFFFFF, Paint.Align.RIGHT, 180 * u); p.setTypeface(Typeface.DEFAULT);
            float l = texto(c, bat, dir - 32 * u, y + 84 * u, 21, bateria <= 15 && !carregando ? 0xFFFF9A90 : 0xFFAAB4C2, Paint.Align.RIGHT, 230 * u), livre = dir - 56 * u - Math.max(l, 90 * u) - x;
            String t = pagina == INICIO ? nomeJogo != null ? nomeJogo : getString(R.string.menu_rapido) : getString(pagina == DO_JOGO ? R.string.ajustes_jogo : pagina == DO_MONITOR ? R.string.monitor : R.string.energia);
            String d = pagina == INICIO ? nomeJogo != null ? getString(R.string.em_andamento) : "" : pagina == DO_JOGO ? getString(R.string.so_neste, nomeJogo) : pagina == DO_MONITOR ? "" : getString(R.string.salve_antes);
            boolean duas = !d.isEmpty(); p.setTypeface(forte); texto(c, t, x, y + (duas ? 52 : 66) * u, 28, 0xFFFFFFFF, Paint.Align.LEFT, livre); p.setTypeface(Typeface.DEFAULT);
            if (duas) texto(c, d, x, y + 84 * u, 21, 0xFFAAB4C2, Paint.Align.LEFT, livre);
        }

        private void linha(Canvas c, int i, int it) {
            float y = topo + i * alt, meio = y + alt / 2, ini = esq + 262 * u, fim = dir - 112 * u; boolean s = i == sel, perigo = confirma == it;
            if (s) { r.set(esq + 12 * u, y + 2 * u, dir - 12 * u, y + alt - 2 * u); p.setColor(perigo ? 0xFFB3372F : 0xFFEEF2F8); c.drawRoundRect(r, 17 * u, 17 * u, p); }
            int cor = perigo ? 0xFFFFFFFF : s ? 0xFF10151E : 0xFFDDE3EC, fraca = s ? 0xFF3C4A5E : 0xFF8FA0B5;
            String t = it == FECHAR ? getString(R.string.fechar_jogo, nomeJogo) : getString(ROTULOS[it]);
            if (perigo) t = getString(R.string.confirma, it == FECHAR ? getString(R.string.sem_salvar) : getString(ROTULOS[it]));
            boolean barra = it == BRILHO || it == VOLUME, esc = ehEscolha(it);
            texto(c, t, esq + 32 * u, meio + 9 * u, 26, cor, Paint.Align.LEFT, barra ? 210 * u : esc || it == MONITOR ? 320 * u : 540 * u);
            if (barra) {
                float f = it == BRILHO ? brilho() / 100f : vol() / (float) volMax();
                r.set(ini, meio - 5 * u, fim, meio + 5 * u); p.setColor(s ? 0x26101520 : 0x2EFFFFFF); c.drawRoundRect(r, 5 * u, 5 * u, p);
                float x = ini + (fim - ini) * f; p.setColor(s ? 0xFF2F74AE : 0xFF6FB3E8);
                if (f > 0) { r.right = x; c.drawRoundRect(r, 5 * u, 5 * u, p); }
                if (s) c.drawCircle(Math.max(ini + 6 * u, x), meio, 13 * u, p);
                texto(c, it == BRILHO ? brilho() + "%" : String.valueOf(vol()), dir - 32 * u, meio + 8 * u, 23, fraca, Paint.Align.RIGHT, 80 * u);
            } else if (esc) {   // valor a direita; escolhida, mostra as setas e quantas opcoes ha
                int[] q = opcoes(it); int k = q.length, atual = escolhida(it); String v = getString(q[atual]);
                if (!s) { texto(c, v, dir - 32 * u, meio + 8 * u, 23, fraca, Paint.Align.RIGHT, 240 * u); return; }
                float cx = dir - 152 * u; seta(c, dir - 272 * u, meio, -1, atual > 0 ? 0xFF2F74AE : 0x332F74AE); seta(c, dir - 32 * u, meio, 1, atual < k - 1 ? 0xFF2F74AE : 0x332F74AE);
                p.setTypeface(forte); texto(c, v, cx, meio + 3 * u, 23, 0xFF10151E, Paint.Align.CENTER, 204 * u); p.setTypeface(Typeface.DEFAULT);
                for (int m = 0; m < k; m++) { p.setColor(m == atual ? 0xFF2F74AE : 0x33101520); c.drawCircle(cx + (m - (k - 1) / 2f) * 15 * u, meio + 18 * u, (m == atual ? 4 : 3) * u, p); }
            } else if (it == MONITOR) {
                texto(c, getString(MONITORES[escolhida(it)]), dir - 58 * u, meio + 8 * u, 23, fraca, Paint.Align.RIGHT, 214 * u); seta(c, dir - 36 * u, meio, 1, fraca);
            } else if (it == AJUSTES || it == ENERGIA) seta(c, dir - 36 * u, meio, 1, fraca);
        }
        private void seta(Canvas c, float x, float y, int d, int cor) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.4f * u); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(cor);
            c.drawLine(x - d * 4 * u, y - 8 * u, x + d * 4 * u, y, p); c.drawLine(x - d * 4 * u, y + 8 * u, x + d * 4 * u, y, p); p.setStyle(Paint.Style.FILL);
        }
        private void dicas(Canvas c, float cx, float y) {
            int it = itens.get(sel); boolean lados = it <= VOLUME || ehEscolha(it);
            String[] t = {lados ? "\u25C0 \u25B6" : "A", getString(lados ? R.string.ajustar : R.string.selecionar), "B", getString(confirma >= 0 ? R.string.cancelar : pagina == INICIO ? R.string.fechar : R.string.voltar)};
            float tot = 30 * u; float[] b = {lados ? 62 * u : 32 * u, 32 * u}; p.setTextSize(21 * u); for (int k = 0; k < 2; k++) tot += b[k] + 9 * u + p.measureText(t[k * 2 + 1]);
            float x = cx - tot / 2;
            for (int k = 0; k < 2; k++) {
                if (k == 1) xVolta = x - 15 * u;
                r.set(x, y - 23 * u, x + b[k], y + 9 * u); p.setColor(0x33FFFFFF); c.drawRoundRect(r, 16 * u, 16 * u, p);
                p.setTypeface(forte); texto(c, t[k * 2], x + b[k] / 2, y, k == 0 && lados ? 15 : 20, 0xFFF0F4FA, Paint.Align.CENTER, w); p.setTypeface(Typeface.DEFAULT);
                x += b[k] + 9 * u; x += texto(c, t[k * 2 + 1], x, y, 21, 0xFFD5DAE2, Paint.Align.LEFT, w) + 30 * u;
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int i = (int) Math.floor((e.getY() - topo) / alt);
            boolean dentro = i >= 0 && i < itens.size() && e.getX() >= esq && e.getX() <= dir;
            float ini = esq + 262 * u, fim = dir - 112 * u, f = Math.max(0, Math.min(1, (e.getX() - ini) / (fim - ini)));
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                toque = dentro ? i : -2;
                if (dentro && i != sel) { confirma = -1; sel = i; }
            }
            int it = toque >= 0 && toque < itens.size() ? itens.get(toque) : -1;
            if (a != MotionEvent.ACTION_CANCEL && (it == BRILHO || it == VOLUME) && e.getX() >= ini - 30 * u) {
                if (it == BRILHO) poeBrilho(Math.round(f * 100)); else poeVol(Math.round(f * volMax()));
            } else if (a == MotionEvent.ACTION_UP) {
                if (toque == -2) {
                    if (e.getY() > yDicas - 39 * u && e.getY() < yDicas + 26 * u) { if (e.getX() > xVolta) volta(); }
                    else if (e.getY() < topo - 112 * u || e.getY() > base || e.getX() < esq || e.getX() > dir) sai();   // fora do painel
                } else if (dentro && i == toque) {
                    if (!ehEscolha(it)) { if (it >= FOTO || it == MONITOR) aciona(); }
                    else if (e.getX() > dir - 300 * u && e.getX() < dir - 210 * u) escolhe(it, escolhida(it) - 1);   // seta da esquerda
                    else if (e.getX() >= dir - 300 * u) escolhe(it, (escolhida(it) + 1) % opcoes(it).length);
                }
            }
            invalidate();
            return true;
        }
    }
}
