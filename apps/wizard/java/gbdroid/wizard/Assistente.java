package gbdroid.wizard;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AnimationUtils;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Primeira inicializacao, toda pelos botoes: idioma, Wi-Fi, hora, conta Google, tela inicial e fim. Ate escolher, vale o ingles do sistema. */
public class Assistente extends Activity {
    private static final int IDIOMA = 0, WIFI = 1, HORA = 2, CONTA = 3, TELA = 4, BEACON = 5, FIM = 6;
    /** Os idiomas com textos do GBDroid traduzidos (src/idiomas). Os outros do Android ficam em "outro idioma". */
    private static final String[][] LINGUAS = {{"en-US", "English"}, {"pt-BR", "Português (Brasil)"}, {"es-ES", "Español"}, {"fr-FR", "Français"}, {"de-DE", "Deutsch"}, {"it-IT", "Italiano"}};
    private static final int LIMITE = 45_000;   // recem-ligado, a parte root do Core pode levar alguns segundos

    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<String> nomes = new ArrayList<>();
    private final List<Runnable> acoes = new ArrayList<>();
    private Tela tela;
    private int passo, sel;
    private String pedido, titulo, detalhe;
    private long desde;
    private boolean falhou, foiConta; private volatile boolean conectado;
    private ConnectivityManager.NetworkCallback rede;
    // Redes Wi-Fi: a lista vem do redes.sh; a conexao e feita aqui, e a senha nao sai deste app
    private List<Rede> redes; private boolean listando, achou, caiu; private String atual; private long pedi; private Rede tentando; private int idRede = -1; private Senha senha; private android.widget.FrameLayout raiz;
    // Fuso horario: null = so o relogio; "" = lista de paises; codigo = fusos desse pais. Quem muda e a parte root
    private String pais, fuso; private Fusos fusos; private String fusosDe; private List<Fusos.Fuso> zonas; private long desdeFuso;
    private boolean ocupado() { return pedido != null || tentando != null || fuso != null; }

    static boolean feito(Context c) { return pref(c).getBoolean("feito", false); }
    static android.content.SharedPreferences pref(Context c) { return c.getSharedPreferences("wizard", 0); }
    /** Pedido a parte root (menu.sh), que vigia tambem este app: grava ao lado e troca o nome, para nunca ser lido pela metade. */
    static void pede(Context c, String t) {
        try { java.io.File x = new java.io.File(c.getFilesDir(), "tmp"), f = new java.io.File(c.getFilesDir(), "p" + android.os.SystemClock.elapsedRealtimeNanos());
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(x)) { o.write((t + "\n").getBytes("UTF-8")); }
            if (!x.renameTo(f)) Log.w("GBDWizard", "pedido nao gravado"); } catch (Exception e) { Log.w("GBDWizard", e); }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);   // durante a 1a configuracao a tela nao dorme: sem o relogio de carga/bloqueio por cima
        if (!feito(this)) passo = Math.max(0, Math.min(FIM, pref(this).getInt("passo", 0)));   // desligou no meio: continua
        tela = new Tela(); raiz = new android.widget.FrameLayout(this); raiz.addView(tela); setContentView(raiz); tela.requestFocus();
        monta(true);
    }
    @SuppressWarnings("deprecation")
    @Override protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        monta(false);
    }
    @Override protected void onStart() {
        super.onStart();
        rede = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) { h.post(() -> poeRede(true)); }
            @Override public void onLost(Network n) { h.post(() -> poeRede(false)); }
        };
        conectado = false; if (alvo != null) mira(alvo);
        registerReceiver(lista, new android.content.IntentFilter("gbdroid.wizard.REDES"), android.Manifest.permission.DUMP, null);   // so o shell e o root
        registerReceiver(mudou, new android.content.IntentFilter(Intent.ACTION_TIMEZONE_CHANGED));
        registerReceiver(recusa, new android.content.IntentFilter(android.net.wifi.WifiManager.SUPPLICANT_STATE_CHANGED_ACTION));
        getSystemService(ConnectivityManager.class).registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), rede);
    }
    @Override protected void onStop() { super.onStop(); getSystemService(ConnectivityManager.class).unregisterNetworkCallback(rede); h.removeCallbacksAndMessages(null); pedido = fuso = null; unregisterReceiver(mudou); unregisterReceiver(lista); unregisterReceiver(recusa);
        if (tentando != null) { getSystemService(android.net.wifi.WifiManager.class).removeNetwork(idRede); tentando = null; }   // senha ainda nao confirmada: nao fica salva
        listando = false; }   // na volta (tela do Android, Power) vale o estado real da rede, nao a lista antiga
    private void poeRede(boolean s) { if (!s) caiu = true; if (s != conectado) { conectado = s; if (s) localiza(); if (s && tentando != null && caiu) { tentando = null; h.removeCallbacks(desiste); listando = false; } if (passo == WIFI && tentando == null) monta(true); } }

    // ---- redes Wi-Fi
    private final android.content.BroadcastReceiver lista = new android.content.BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) {
        String a = i.getStringExtra("atual"); int p = a == null ? -1 : a.indexOf('"'), q = a == null ? -1 : a.lastIndexOf('"'); atual = p >= 0 && q > p ? a.substring(p + 1, q) : null;
        Rede s = listando && redes != null && sel < redes.size() ? redes.get(sel) : null; redes = Rede.le(i.getStringExtra("lista")); achou = i.getBooleanExtra("fim", false) || !redes.isEmpty(); if (achou) h.removeCallbacks(insisteRedes);
        if (passo != WIFI || !listando || tentando != null || senha != null) return;
        monta(false); if (s != null) for (int k = 0; k < redes.size(); k++) if (redes.get(k).nome.equals(s.nome)) sel = k; tela.invalidate();
    } };
    private final android.content.BroadcastReceiver recusa = new android.content.BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) {
        if (!isInitialStickyBroadcast() && tentando != null && i.getIntExtra(android.net.wifi.WifiManager.EXTRA_SUPPLICANT_ERROR, 0) == android.net.wifi.WifiManager.ERROR_AUTHENTICATING) naoDeu();
    } };
    private void procura() { listando = true; achou = false; falhou = false; redes = null; pedi = android.os.SystemClock.elapsedRealtime(); h.removeCallbacks(insisteRedes); insisteRedes.run(); monta(true); }
    /** Repete como no idioma: ao ligar, a parte root pode ainda nao estar ouvindo. Sem ela, vale a tela do Android. */
    private final Runnable insisteRedes = new Runnable() { @Override public void run() {
        if (achou || !listando) return;
        if (android.os.SystemClock.elapsedRealtime() - pedi > (pedi < 120_000 ? LIMITE : 15_000)) { listando = false; monta(true); abre(new Intent(Settings.ACTION_WIFI_SETTINGS)); return; }
        pede(Assistente.this, "redes"); h.postDelayed(this, 7000);
    } };
    private void escolhe(Rede r) {
        if (r.nome.equals(atual) && conectado) { listando = false; vai(HORA); }
        else if (r.tipo == Rede.OUTRA) abre(new Intent(Settings.ACTION_WIFI_SETTINGS));
        else if (r.tipo == Rede.SENHA || r.tipo == Rede.SENHA3) digita(r, false);
        else conecta(r, null);
    }
    private void digita(Rede r, boolean errou) {
        fechaSenha(); android.graphics.Rect t = getWindowManager().getMaximumWindowMetrics().getBounds();
        senha = new Senha(this, Math.min(t.width(), t.height()) / 720f, r.nome, errou, s -> { fechaSenha(); conecta(r, s); }, this::fechaSenha); raiz.addView(senha); senha.abre();
    }
    private void fechaSenha() { if (senha == null) return; raiz.removeView(senha); senha = null; tela.requestFocus(); }
    @SuppressWarnings("deprecation")
    private void conecta(Rede r, String s) {
        android.net.wifi.WifiManager w = getSystemService(android.net.wifi.WifiManager.class); idRede = w.addNetwork(r.config(s));
        if (idRede < 0) { abre(new Intent(Settings.ACTION_WIFI_SETTINGS)); return; }   // guardada por outro app: so o Android muda
        tentando = r; falhou = false; caiu = !conectado; w.enableNetwork(idRede, true); h.removeCallbacks(desiste); h.postDelayed(desiste, 30_000); tela.invalidate();
    }
    private final Runnable desiste = this::naoDeu;
    @SuppressWarnings("deprecation")
    private void naoDeu() {
        Rede r = tentando; if (r == null) return; tentando = null; h.removeCallbacks(desiste);
        android.net.wifi.WifiManager w = getSystemService(android.net.wifi.WifiManager.class); w.removeNetwork(idRede); w.reconnect();   // nao fica tentando sozinha com a senha errada
        if (r.tipo == Rede.SENHA || r.tipo == Rede.SENHA3) { monta(false); digita(r, true); } else { falhou = true; monta(false); }
    }

    // ---- fuso horario
    private Fusos fusos() { String l = Locale.getDefault().toLanguageTag(); if (fusos == null || !l.equals(fusosDe)) { fusos = new Fusos(Locale.getDefault()); fusosDe = l; } return fusos; }
    /** O pais em que o aparelho esta; sem ele, o do idioma. */
    private String meuPais() { String p = fusos().pais(TimeZone.getDefault().getID()); if (p == null) p = Locale.getDefault().getCountry(); return fusos().tem(p) ? p : ""; }
    // Automatico: o idioma da um palpite, e a internet acerta pelo lugar da conexao. A escolha da pessoa vale sobre os dois
    private static final String[] PALPITE = {"BR", "America/Sao_Paulo", "US", "America/New_York", "ES", "Europe/Madrid", "FR", "Europe/Paris", "DE", "Europe/Berlin", "IT", "Europe/Rome"};
    private static final String[] ONDE = {"https://get.geojs.io/v1/ip/geo.json", "https://ipapi.co/json/"};   // so respondem o fuso da conexao; nada da pessoa vai no pedido
    private String alvo; private int vezes; private volatile boolean buscando;
    private void palpite() {
        if (pref(this).getBoolean("fuso_certo", false)) return; String c = Locale.getDefault().getCountry();
        for (int i = 0; i < PALPITE.length; i += 2) if (PALPITE[i].equals(c)) { mira(PALPITE[i + 1]); return; }
        if (fusos().tem(c)) { List<Fusos.Fuso> z = fusos().de(c); if (z.size() == 1) mira(z.get(0).id); }
    }
    private void mira(String id) { alvo = id; vezes = 0; h.removeCallbacks(acerta); acerta.run(); }
    private final Runnable acerta = new Runnable() { @Override public void run() {
        if (alvo == null || alvo.equals(TimeZone.getDefault().getID()) || vezes++ > 9) { alvo = null; return; }
        pede(Assistente.this, "fuso " + alvo); h.postDelayed(this, 5000);
    } };
    /** Ao conectar. Tenta por um minuto: com o relogio ainda errado, o https so passa depois que o Android acerta a hora. */
    private void localiza() {
        if (buscando || pref(this).getBoolean("fuso_certo", false)) return;
        buscando = true;
        new Thread(() -> {
            String z = null;
            for (int i = 0; i < 12 && z == null && conectado; i++) { z = pergunta(ONDE[i % ONDE.length]); if (z == null) android.os.SystemClock.sleep(4000); }
            String achado = z; buscando = false;
            runOnUiThread(() -> { if (isDestroyed()) return; if (achado != null && !pref(this).getBoolean("fuso_certo", false)) { pref(this).edit().putBoolean("fuso_certo", true).apply(); mira(achado); } tela.invalidate(); });
        }).start();
    }
    private static String pergunta(String u) {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection(); c.setConnectTimeout(5000); c.setReadTimeout(5000); c.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (c.getResponseCode() != 200) return null;
            byte[] b = new byte[8192]; int n = 0, k; try (java.io.InputStream e = c.getInputStream()) { while (n < b.length && (k = e.read(b, n, b.length - n)) > 0) n += k; }
            String z = new org.json.JSONObject(new String(b, 0, n, "UTF-8")).optString("timezone");
            return java.util.Arrays.asList(TimeZone.getAvailableIDs()).contains(z) ? z : null;   // so um fuso que o Android conhece
        } catch (Exception x) { Log.w("GBDWizard", "fuso: " + x.getClass().getSimpleName()); return null; } finally { if (c != null) c.disconnect(); }
    }
    private void abreFusos(String p) { pais = p; falhou = false; zonas = p.isEmpty() ? null : fusos().de(p); monta(true); }
    private void trocaFuso(String id) {
        alvo = null; h.removeCallbacks(acerta); pref(this).edit().putBoolean("fuso_certo", true).apply();
        if (id.equals(TimeZone.getDefault().getID())) { pais = null; monta(true); return; }
        fuso = id; falhou = false; desdeFuso = android.os.SystemClock.elapsedRealtime(); insisteFuso.run(); tela.invalidate();
    }
    /** Repete como no idioma: ao ligar, a parte root pode ainda nao estar ouvindo. Sem ela, vale a tela do Android. */
    private final Runnable insisteFuso = new Runnable() { @Override public void run() {
        if (fuso == null) return;
        if (android.os.SystemClock.elapsedRealtime() - desdeFuso > (desdeFuso < 120_000 ? LIMITE : 12_000)) { fuso = null; falhou = true; monta(false); abre(new Intent(Settings.ACTION_DATE_SETTINGS)); return; }
        pede(Assistente.this, "fuso " + fuso); h.postDelayed(this, 5000);
    } };
    private final android.content.BroadcastReceiver mudou = new android.content.BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) {
        String z = i.getStringExtra("time-zone"); if (z != null) TimeZone.setDefault(TimeZone.getTimeZone(z));
        if (z != null && z.equals(alvo)) alvo = null;
        if (fuso != null && fuso.equals(z)) { fuso = pais = null; h.removeCallbacks(insisteFuso); monta(true); } else tela.invalidate();
    } };

    /** O Android avisa aqui quando o idioma mudou de verdade. */
    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (pedido != null && pedido.equals(c.getLocales().get(0).toLanguageTag())) { pedido = null; h.removeCallbacksAndMessages(null); vai(WIFI); }
        else monta(false);
    }

    // ---- passos

    private void mais(String n, Runnable r) { nomes.add(n); acoes.add(r); }
    private void monta(boolean inicio) {
        nomes.clear(); acoes.clear(); detalhe = null; if (inicio && passo != IDIOMA) sel = 0;
        if (passo == IDIOMA) {
            titulo = getString(R.string.bem_vindo); detalhe = getString(falhou ? R.string.idioma_falhou : R.string.escolha_idioma);
            String a = Locale.getDefault().getLanguage();
            for (int i = 0; i < LINGUAS.length; i++) {
                String[] l = LINGUAS[i]; mais(l[1], () -> idioma(l[0]));
                if (inicio && l[0].startsWith(a + "-")) sel = i;
            }
            mais(getString(R.string.outro_idioma), () -> abre(new Intent(Settings.ACTION_LOCALE_SETTINGS)));
            boolean conhecido = false; for (String[] l : LINGUAS) conhecido |= l[0].equals(Locale.getDefault().toLanguageTag());
            if (!conhecido) { mais(getString(R.string.avancar) + " (" + Locale.getDefault().getDisplayName() + ")", () -> vai(WIFI)); if (inicio) sel = nomes.size() - 1; }
        } else if (passo == WIFI && listando) {
            titulo = getString(R.string.wifi); detalhe = getString(falhou ? R.string.redes_longe : !achou ? R.string.redes_procura : redes.isEmpty() ? R.string.redes_nada : R.string.redes_escolha);
            if (redes != null) for (Rede r : redes) mais(r.nome, () -> escolhe(r));
            if (achou) mais(getString(R.string.redes_denovo), this::procura);
            mais(getString(R.string.redes_outra), () -> abre(new Intent(Settings.ACTION_WIFI_SETTINGS)));
        } else if (passo == WIFI) {
            titulo = getString(R.string.wifi); detalhe = conectado ? getString(R.string.conectado) : getString(R.string.wifi_det);
            if (conectado) mais(getString(R.string.avancar), () -> vai(HORA));
            mais(getString(R.string.escolher_rede), this::procura);
            if (!conectado) mais(getString(R.string.agora_nao), () -> vai(HORA));
        } else if (passo == HORA && pais != null) {
            titulo = getString(R.string.fuso); detalhe = falhou ? getString(R.string.fuso_falhou) : pais.isEmpty() ? getString(R.string.fuso_pais) : new Locale("", pais).getDisplayCountry();
            if (pais.isEmpty()) {
                String a = meuPais();
                for (Fusos.Pais q : fusos().paises) { if (inicio && q.codigo.equals(a)) sel = nomes.size(); mais(q.nome, () -> { if (fusos().de(q.codigo).size() == 1) trocaFuso(fusos().de(q.codigo).get(0).id); else abreFusos(q.codigo); }); }
            } else {
                for (Fusos.Fuso q : zonas) { if (inicio && q.vale(TimeZone.getDefault().getID())) sel = nomes.size(); mais(q.nome, () -> trocaFuso(q.id)); }
                mais(getString(R.string.fuso_outro), () -> abreFusos(""));
            }
        } else if (passo == HORA) {
            titulo = getString(R.string.hora);
            mais(getString(R.string.avancar), () -> vai(CONTA));
            mais(getString(R.string.fuso_mudar), () -> abreFusos(meuPais()));
            mais(getString(R.string.hora_android), () -> abre(new Intent(Settings.ACTION_DATE_SETTINGS)));
        } else if (passo == CONTA) {
            titulo = getString(R.string.google); detalhe = getString(R.string.google_det);
            if (foiConta) mais(getString(R.string.avancar), () -> vai(TELA));
            mais(getString(R.string.entrar), () -> { foiConta = true; sel = 0; abre(new Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_ACCOUNT_TYPES, new String[]{"com.google"})); });
            if (!foiConta) mais(getString(R.string.agora_nao), () -> vai(TELA));
        } else if (passo == TELA) {
            titulo = getString(R.string.home_titulo); detalhe = getString(R.string.home_det);
            boolean jaAndroid = pref(this).getBoolean("android_home", false);
            mais(getString(R.string.home_console), () -> { pref(this).edit().putBoolean("android_home", false).apply(); pede(this, "casa gbdroid.inicio"); vai(BEACON); });   // garante a GBHome como home mesmo se o Android ja tiver sido escolhido antes
            mais(getString(R.string.home_android), () -> { pref(this).edit().putBoolean("android_home", true).apply(); pede(this, "casa com.android.launcher3"); vai(BEACON); });   // aplica direto pela parte root, como as Configuracoes; nao abre o seletor do Android
            if (jaAndroid) mais(getString(R.string.avancar), () -> vai(BEACON));
        } else if (passo == BEACON) {
            titulo = getString(R.string.beacon_passo); detalhe = getString(R.string.beacon_passo_det);
            mais(getString(R.string.beacon_abrir), () -> abre(new Intent().setClassName("gbdroid.beacon", "gbdroid.beacon.Loja")));
            mais(getString(R.string.avancar), () -> vai(FIM));
        } else {
            titulo = getString(R.string.pronto); detalhe = getString(R.string.pronto_det);
            mais(getString(R.string.comecar), this::termina);
        }
        sel = Math.min(sel, nomes.size() - 1);
        tela.invalidate();
    }
    /** Montagem sem a credencial do ScreenScraper: o passo das artes nao existe. */
    private static int posicao(int p) { return p; }
    private void vai(int p) { if (p < 0) return; if (passo == IDIOMA && p == WIFI) palpite(); passo = p; pais = null; falhou = listando = false; pref(this).edit().putInt("passo", p).apply(); monta(true); }
    /** Desativa o proprio componente: a tela inicial so reabre o assistente enquanto ele estiver ativo. */
    private void desativa() { getPackageManager().setComponentEnabledSetting(new android.content.ComponentName(this, Assistente.class), android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP); }
    private void termina() { pref(this).edit().putBoolean("feito", true).remove("passo").apply();
        desativa();
        try { sendBroadcast(new Intent().setClassName("gbdroid.menu", "gbdroid.menu.Som").putExtra("som", "partida")); } catch (Exception x) { Log.w("GBDWizard", "som", x); }
        finish(); }
    private void abre(Intent i) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)); }
        catch (Exception x) { Log.w("GBDInicio", x); }
    }

    private void idioma(String tag) {
        if (tag.equals(Locale.getDefault().toLanguageTag())) { vai(WIFI); return; }
        pedido = tag; falhou = false; desde = android.os.SystemClock.elapsedRealtime(); insiste(); tela.invalidate();
    }
    /** Repete o pedido: ao ligar, a parte root apaga os que chegaram antes dela. */
    private void insiste() {
        if (pedido == null) return;
        if (android.os.SystemClock.elapsedRealtime() - desde > (desde < 120_000 ? LIMITE : 12_000)) {   // sem a parte root: a tela de idiomas do proprio Android
            pedido = null; falhou = true; monta(false); abre(new Intent(Settings.ACTION_LOCALE_SETTINGS)); return;
        }
        pede(this, "idioma " + pedido); h.postDelayed(this::insiste, 5000);
    }

    // ---- botoes e desenho

    private void move(int d) { if (!ocupado()) { sel = (sel + d + nomes.size()) % nomes.size(); tela.invalidate(); } }
    /** Lista comprida: esquerda/direita andam uma pagina; L1/R1 pulam para a letra vizinha. Param nas pontas. */
    private void salta(int d) { if (!ocupado()) { sel = Math.max(0, Math.min(nomes.size() - 1, sel + d)); tela.invalidate(); } }
    private boolean longa() { return passo == HORA && pais != null && pais.isEmpty(); }
    private static final java.text.Collator LETRA = java.text.Collator.getInstance(); static { LETRA.setStrength(java.text.Collator.PRIMARY); }   // A e Á sao a mesma
    private boolean mesma(int a, int b) { return LETRA.equals(nomes.get(a).substring(0, 1), nomes.get(b).substring(0, 1)); }
    private void letra(int d) {
        if (ocupado() || !longa()) return; int i = sel;
        if (d > 0) { while (i < nomes.size() - 1 && mesma(i, sel)) i++; } else { if (i > 0) i--; while (i > 0 && mesma(i, i - 1)) i--; }
        sel = i; tela.invalidate();
    }
    private void confirma() { if (!ocupado()) acoes.get(sel).run(); }
    private void volta() { if (ocupado()) return; if (listando) { listando = false; monta(true); return; }
        if (pais != null) { String p = meuPais(); if (!pais.equals(p) && !pais.isEmpty()) abreFusos(""); else if (pais.isEmpty() && !p.isEmpty()) abreFusos(p); else { pais = null; falhou = false; monta(true); } return; }
        if (passo > 0) vai(passo - 1); else if (feito(this)) { desativa(); finish(); } }   // reabertura manual: ao sair, nao deixa a tela inicial reabrir o assistente

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (senha != null) return senha.tecla(e) || super.dispatchKeyEvent(e);
        boolean desce = e.getAction() == KeyEvent.ACTION_DOWN, um = desce && e.getRepeatCount() == 0;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_BUTTON_L1: if (desce) letra(-1); return true;
            case KeyEvent.KEYCODE_BUTTON_R1: if (desce) letra(1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_LEFT: if (longa() && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT) { if (desce) salta(-Tela.MAX); return true; } if (desce) move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_RIGHT: if (longa() && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT) { if (desce) salta(Tela.MAX); return true; } if (desce) move(1); return true;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_BUTTON_START: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: if (um) confirma(); return true;
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: if (um) volta(); return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Mesmo visual da tela inicial: fundo macio, painel arredondado, destaque claro e dicas no rodape. So redesenha quando algo muda. */
    private class Tela extends View {
        private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF(); private final Path g = new Path();
        private final Typeface forte = Typeface.create("sans-serif-medium", Typeface.NORMAL), fina = Typeface.create("sans-serif-light", Typeface.NORMAL);
        private final Paint fundo = new Paint();
        private float u, w, topo, alt, desvio, entra = 1, barra, marca, xVolta = -1; private int rolo, toque = -1, visto = -1, lado = 1; private long antes;

        Tela() { super(Assistente.this); setFocusable(true); setFocusableInTouchMode(true); setDefaultFocusHighlightEnabled(false); }
        @Override protected void onSizeChanged(int a, int b, int c, int d) {
            w = a; u = Math.min(a, b) / 720f; desvio = (b - 720 * u) / 2;
            fundo.setShader(new ComposeShader(new LinearGradient(0, 0, 0, b, 0xFF131C2B, 0xFF090C12, Shader.TileMode.CLAMP),
                    new RadialGradient(a / 2f, 90 * u, 430 * u, 0x5A3E7FC0, 0x003E7FC0, Shader.TileMode.CLAMP), PorterDuff.Mode.SRC_OVER));
            fundo.setDither(true);
        }
        private void texto(Canvas c, String t, float x, float y, float tam, int cor, Paint.Align al, float max) {
            p.setTextSize(tam * u); p.setColor(cor); p.setTextAlign(al);
            c.drawText(TextUtils.ellipsize(t, p, max, TextUtils.TruncateAt.END).toString(), x, y, p);
        }

        @Override protected void onDraw(Canvas c) {
            long t = AnimationUtils.currentAnimationTimeMillis(); float dt = Math.min(40, antes == 0 ? 16 : t - antes); boolean anima = false;
            if (visto != passo) { if (visto >= 0) { entra = 0; lado = passo > visto ? 1 : -1; } else barra = posicao(passo); visto = passo; marca = sel; }
            if (entra < 1) { entra = Math.min(1, entra + dt / 230f); anima = true; }
            int lugar = posicao(passo), quantos = posicao(FIM) + 1; if (Math.abs(lugar - barra) > .01f) { barra += (lugar - barra) * (1 - (float) Math.exp(-dt / 70f)); anima = true; } else barra = lugar;
            if (Math.abs(sel - marca) > .01f && Math.abs(sel - marca) < 2) { marca += (sel - marca) * (1 - (float) Math.exp(-dt / 35f)); anima = true; } else marca = sel;
            antes = anima || ocupado() ? t : 0;
            c.drawPaint(fundo); c.translate(0, desvio);
            float x0 = w / 2 - 170 * u, seg = 340 * u / quantos;
            for (int i = 0; i < quantos; i++) {
                float a = x0 + i * seg + 5 * u, b = x0 + (i + 1) * seg - 5 * u, cheio = Math.max(0, Math.min(1, barra + 1 - i));
                r.set(a, 30 * u, b, 36 * u); p.setColor(0x33FFFFFF); c.drawRoundRect(r, 3 * u, 3 * u, p);
                if (cheio > 0) { r.right = a + (b - a) * cheio; p.setColor(0xFF6FB3E8); c.drawRoundRect(r, 3 * u, 3 * u, p); }
            }
            float f = 1 - (1 - entra) * (1 - entra); int camada = c.save();
            if (entra < 1) { c.saveLayerAlpha(0, 44 * u, w, 652 * u, (int) (255 * f)); c.translate(lado * (1 - f) * 70 * u, 0); }
            icone(c, w / 2, 106 * u, t);
            p.setTypeface(forte); texto(c, titulo, w / 2, 196 * u, 38, 0xFFFFFFFF, Paint.Align.CENTER, w - 80 * u); p.setTypeface(Typeface.DEFAULT);
            int n = Math.min(MAX, nomes.size()); alt = Math.min(68, 358f / n) * u; topo = 630 * u - n * alt;
            int novo = Math.max(0, Math.min(Math.max(sel - n + 1, Math.min(rolo, sel)), nomes.size() - n)); if (novo != rolo) { rolo = novo; marca = sel; }
            if (pedido != null || fuso != null) linha(c, getString(R.string.aplicando), 232);
            else if (tentando != null) linha(c, getString(R.string.redes_conecta, tentando.nome), 232);
            else if (passo == HORA && pais == null) {
                Date d = new Date(); p.setTypeface(fina);
                texto(c, DateFormat.getTimeFormat(Assistente.this).format(d), w / 2, 308 * u, 88, 0xFFFFFFFF, Paint.Align.CENTER, w - 60 * u); p.setTypeface(Typeface.DEFAULT);
                linha(c, DateFormat.getLongDateFormat(Assistente.this).format(d), 358); linha(c, buscando ? getString(R.string.fuso_busca) : android.icu.util.TimeZone.getTimeZone(TimeZone.getDefault().getID()).getDisplayName(false, android.icu.util.TimeZone.LONG_GENERIC, Locale.getDefault()), 392);
                postInvalidateDelayed(60_000 - System.currentTimeMillis() % 60_000);
            } else if (passo == FIM) guia(c, detalhe.split("\n"));
            else if (passo == TELA) telas(c, detalhe);
            else { float y = 232; for (String s : detalhe.split("\n")) { linha(c, s, y); y += 32; } }
            r.set(56 * u, topo - 10 * u, w - 56 * u, topo + n * alt + 10 * u); p.setColor(0xB3171D28); c.drawRoundRect(r, 26 * u, 26 * u, p);
            float m = topo + (marca - rolo) * alt; r.set(66 * u, m + 2 * u, w - 66 * u, m + alt - 2 * u); p.setColor(!ocupado() ? 0xFFEEF2F8 : 0xFF2A3548); c.drawRoundRect(r, 17 * u, 17 * u, p);
            for (int i = rolo; i < rolo + n; i++) {
                float y = topo + (i - rolo) * alt + alt / 2; boolean s = i == sel; int cor = ocupado() ? 0xFF7C8796 : s ? 0xFF10151E : 0xFFDDE3EC;
                boolean zona = passo == HORA && zonas != null && pais != null && !pais.isEmpty() && i < zonas.size(); float cabe = w - (zona ? 300 : 230) * u, tam = 27;
                if (zona) { p.setTextSize(27 * u); tam = Math.max(21, Math.min(27, 27 * cabe / p.measureText(nomes.get(i)) - .1f)); }   // nome comprido encolhe em vez de ser cortado
                texto(c, nomes.get(i), 92 * u, y + 9 * u, tam, cor, Paint.Align.LEFT, cabe);
                if (passo == HORA && pais != null && !pais.isEmpty() && zonas != null && i < zonas.size()) texto(c, zonas.get(i).hora, w - 92 * u, y + 8 * u, 23, ocupado() ? cor : s ? 0xFF3D4A5E : 0xFF8FA0B5, Paint.Align.RIGHT, 150 * u);
                if (passo == IDIOMA && i < LINGUAS.length && LINGUAS[i][0].equals(Locale.getDefault().toLanguageTag())) visto(c, w - 100 * u, y, 11 * u, cor, 3.5f);
                if (passo == WIFI && listando && redes != null && i < redes.size()) sinal(c, redes.get(i), w - 98 * u, y, cor);
            }
            if (rolo > 0) seta(c, topo - 22 * u, -1); if (rolo + n < nomes.size()) seta(c, 648 * u, 1);
            c.restoreToCount(camada);
            dicas(c, passo > 0 || feito(Assistente.this));
            if (anima || ocupado()) postInvalidateOnAnimation();
        }
        private static final int MAX = 7;   // linhas a vista; o resto rola
        private void seta(Canvas c, float y, int d) { float x = w / 2, k = 9 * u; g.reset(); g.moveTo(x - k, y - d * k / 2); g.lineTo(x, y + d * k / 2); g.lineTo(x + k, y - d * k / 2); risca(0xFF8FA0B5, 3); c.drawPath(g, p); p.setStyle(Paint.Style.FILL); }
        /** Forca do sinal e, a esquerda, cadeado (com senha) ou certo (a rede em uso). */
        private void sinal(Canvas c, Rede q, float x, float y, int cor) {
            for (int i = 0; i < 3; i++) { float k = (6 + i * 6) * u; r.set(x + (i * 9 - 9) * u, y + 9 * u - k, x + (i * 9 - 3) * u, y + 9 * u); p.setColor(i < q.barras() ? cor : cor & 0x00FFFFFF | 0x40000000); c.drawRoundRect(r, 2 * u, 2 * u, p); }
            float e = x - 36 * u; if (q.nome.equals(atual) && conectado) { visto(c, e, y, 9 * u, cor, 3.2f); return; } if (q.tipo == Rede.ABERTA || q.tipo == Rede.OWE) return;
            r.set(e - 8 * u, y - 2 * u, e + 8 * u, y + 10 * u); p.setColor(cor); c.drawRoundRect(r, 2.5f * u, 2.5f * u, p); r.set(e - 5 * u, y - 10 * u, e + 5 * u, y + 5 * u); risca(cor, 2.4f); c.drawArc(r, 180, 180, false, p); p.setStyle(Paint.Style.FILL);
        }
        private void linha(Canvas c, String s, float y) { texto(c, s, w / 2, y * u, 24, falhou ? 0xFFFF9A90 : 0xFFB6C1D0, Paint.Align.CENTER, w - 60 * u); }
        /** Ultimo passo: o essencial, um cartao por dica. */
        private void guia(Canvas c, String[] l) {
            String[] b = {"ROMS", "POWER", "Y"};
            for (int i = 0; i < l.length; i++) {
                float y = (232 + i * 96) * u; r.set(56 * u, y, w - 56 * u, y + 82 * u); p.setColor(0x80202A3A); c.drawRoundRect(r, 22 * u, 22 * u, p);
                r.set(74 * u, y + 21 * u, 164 * u, y + 61 * u); p.setColor(0x406FB3E8); c.drawRoundRect(r, 20 * u, 20 * u, p);
                p.setTypeface(forte); texto(c, b[i % b.length], 119 * u, y + 48 * u, 19, 0xFFDCEEFC, Paint.Align.CENTER, 90 * u); p.setTypeface(Typeface.DEFAULT);
                texto(c, l[i], 184 * u, y + 49 * u, 24, 0xFFE6ECF5, Paint.Align.LEFT, w - 262 * u);
            }
        }
        /** Duas miniaturas lado a lado: a estante do GBHome e a grade do Android, para a escolha ser intuitiva. */
        private android.graphics.Bitmap bmGb, bmAnd;
        /** Duas capturas reais lado a lado: a estante da GBHome e a tela do Android puro, para a escolha ser intuitiva. */
        private void telas(Canvas c, String cap) {
            linha(c, cap, 228);
            float ps = 150 * u, gap = 40 * u, py = 256 * u, lx = (w - ps * 2 - gap) / 2, rx = lx + ps + gap;   // dois quadrados, acima do painel de opcoes
            if (bmGb == null) bmGb = android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.home_gbhome);
            if (bmAnd == null) bmAnd = android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.home_android);
            foto(c, bmGb, lx, py, ps);
            foto(c, bmAnd, rx, py, ps);
        }
        private void foto(Canvas c, android.graphics.Bitmap b, float x, float y, float s) {
            int save = c.save();
            g.reset(); g.addRoundRect(x, y, x + s, y + s, 16 * u, 16 * u, Path.Direction.CW); c.clipPath(g);
            if (b != null) c.drawBitmap(b, null, new RectF(x, y, x + s, y + s), null); else { p.setColor(0xFF10151E); c.drawRect(x, y, x + s, y + s, p); }
            c.restoreToCount(save);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * u); p.setColor(0x33FFFFFF); r.set(x, y, x + s, y + s); c.drawRoundRect(r, 16 * u, 16 * u, p); p.setStyle(Paint.Style.FILL);
        }
        private void visto(Canvas c, float x, float y, float k, int cor, float traco) {
            g.reset(); g.moveTo(x - k, y); g.lineTo(x - k * .25f, y + k * .75f); g.lineTo(x + k, y - k * .7f); risca(cor, traco); c.drawPath(g, p); p.setStyle(Paint.Style.FILL);
        }
        private void risca(int cor, float traco) { p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeWidth(traco * u); p.setColor(cor); }
        /** Desenhados aqui: globo, Wi-Fi, relogio, pessoa e certo. Aplicando: o anel gira. */
        private void icone(Canvas c, float x, float y, long t) {
            float k = 46 * u, a = 21 * u; boolean ok = passo == FIM || passo == WIFI && conectado; int cor = ok ? 0xFF8FE3B0 : 0xFFDCEEFC;
            p.setColor(ok ? 0x4034A36A : 0x406FB3E8); c.drawCircle(x, y, k, p); risca(cor, 4);
            if (ocupado()) { r.set(x - k, y - k, x + k, y + k); risca(0xFF6FB3E8, 5); c.drawArc(r, t % 1000 * .36f, 100, false, p); risca(cor, 4); }
            if (passo == IDIOMA) { c.drawCircle(x, y, a, p); r.set(x - a * .45f, y - a, x + a * .45f, y + a); c.drawOval(r, p); c.drawLine(x - a, y, x + a, y, p); }
            else if (passo == WIFI) {
                for (int i = 1; i < 4; i++) { float q = i * 11 * u; r.set(x - q, y + 15 * u - q, x + q, y + 15 * u + q); if (i > 1) c.drawArc(r, 225, 90, false, p); }
                p.setStyle(Paint.Style.FILL); c.drawCircle(x, y + 12 * u, 4.5f * u, p);
            } else if (passo == HORA) { c.drawCircle(x, y, a, p); c.drawLine(x, y, x, y - a * .6f, p); c.drawLine(x, y, x + a * .45f, y + a * .25f, p); }
            else if (passo == CONTA) { c.drawCircle(x, y - 9 * u, 9 * u, p); r.set(x - 19 * u, y + 7 * u, x + 19 * u, y + 37 * u); c.drawArc(r, 180, 180, false, p); }
            else visto(c, x, y, a, cor, 5.5f);
            p.setStyle(Paint.Style.FILL);
        }
        private void dicas(Canvas c, boolean volta) {
            String[] t = longa() ? new String[]{"A", getString(R.string.selecionar), "L1", "A–Z", "B", getString(R.string.voltar)} : volta ? new String[]{"A", getString(R.string.selecionar), "B", getString(R.string.voltar)} : new String[]{"A", getString(R.string.selecionar)};
            p.setTextSize(21 * u); float tot = -30 * u; for (int k = 1; k < t.length; k += 2) tot += 71 * u + p.measureText(t[k]);
            float x = (w - tot) / 2, y = 688 * u; xVolta = -1;
            for (int k = 0; k < t.length; k += 2) {
                if (t[k].equals("B")) xVolta = x - 15 * u;
                r.set(x, y - 23 * u, x + 32 * u, y + 9 * u); p.setColor(0x33FFFFFF); c.drawRoundRect(r, 16 * u, 16 * u, p);
                p.setTypeface(forte); texto(c, t[k], x + 16 * u, y, 20, 0xFFF0F4FA, Paint.Align.CENTER, w); p.setTypeface(Typeface.DEFAULT);
                p.setTextSize(21 * u); float l = p.measureText(t[k + 1]); texto(c, t[k + 1], x + 41 * u, y, 21, 0xFFD5DAE2, Paint.Align.LEFT, w); x += 71 * u + l;
            }
        }

        private float yToque; private int roloToque; private boolean arrasta;
        /** Lista maior que a tela: o dedo a arrasta, e a escolha acompanha o que esta a vista. */
        private boolean arrastou(float y) {
            if (toque < 0 || ocupado() || nomes.size() <= MAX) return arrasta;
            if (!arrasta && Math.abs(y - yToque) < alt / 2) return false;
            arrasta = true; rolo = Math.max(0, Math.min(nomes.size() - MAX, roloToque + Math.round((yToque - y) / alt)));
            sel = Math.max(rolo, Math.min(rolo + MAX - 1, sel)); marca = sel; invalidate(); return true;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            float y = e.getY() - desvio; if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { yToque = y; roloToque = rolo; arrasta = false; }
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) { arrastou(y); return true; } if (e.getActionMasked() == MotionEvent.ACTION_UP && arrasta) return true;
            int i = (int) Math.floor((y - topo) / alt); i = i < 0 || i >= Math.min(MAX, nomes.size()) || ocupado() ? -1 : i + rolo;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { toque = i; if (i >= 0) sel = i; invalidate(); }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP) { if (i >= 0 && i == toque) confirma(); else if (y > 650 * u && xVolta > 0 && e.getX() > xVolta) volta(); }
            return true;
        }
    }
}
