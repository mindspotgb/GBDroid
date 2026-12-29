package gbdroid.beacon;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Lista do GameBeacon para o controle. Mostra a ultima copia na hora e busca a nova em segundo plano. So usa links https.
 *  Baixa o APK do repositorio do autor e entrega ao Android, que sempre pede a confirmacao do usuario. */
public class Loja extends Activity {
    private static final String LOG = "GBDLoja", FONTE = "https://gamebeacon.dev/api/public/apps.json";
    private static final int LIMITE = 2 << 20, LINHAS = 5;
    private static final long VALE = 15 * DateUtils.MINUTE_IN_MILLIS;

    /** Disfarcados de jogo ou teste para ganhar desempenho: nao provam que o app da lista esta instalado. */
    private static final Set<String> FALSOS = new HashSet<>(Arrays.asList("com.antutu.ABenchMark", "com.antutu.benchmark.full", "com.ludashi.benchmark", "com.ludashi.aibench", "com.tencent.ig", "com.miHoYo.Yuanshen"));
    static WeakReference<Loja> viva = new WeakReference<>(null);

    private static final class Apk { String url, nome, pacote, versao, sha; long codigo; int minimo; }
    private static final class App { String nome, plataforma, versao, link, pacote, instalado; long data; boolean nova, emDia, dividido; final List<Apk> apks = new ArrayList<>(); final Set<String> pacotes = new HashSet<>(); }
    private static final class Lista { final String titulo, detalhe; final List<String> nomes = new ArrayList<>(); final List<Runnable> acoes = new ArrayList<>(); int sel; Lista(String t, String d) { titulo = t; detalhe = d; } Lista mais(String n, Runnable r) { nomes.add(n); acoes.add(r); return this; } }
    private static final class Aba { final String nome; boolean instalados; final List<App> apps = new ArrayList<>(); Aba(String n) { nome = n; } }

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService rede = Executors.newSingleThreadExecutor(), baixador = Executors.newSingleThreadExecutor();
    private Lista lista;
    private String baixando;          // nome do app; null = nada em andamento
    private volatile boolean cancela; private int pct;
    private volatile int sessao = -1; private boolean entregue, frente; private Intent pendente;   // confirmacao do Android, que so pode abrir com a loja na frente
    private App permApp; private Apk permApk;   // instalacao a retomar quando o usuario voltar com a permissao liberada
    private List<Aba> abas = new ArrayList<>();
    private int aba, sel, topo;
    private boolean primeira = true;   // na primeira montagem, abre direto em "Instalados"
    private String alvo;   // sistema pedido pela tela inicial: abre ja nessa aba
    private boolean buscando, falhou;
    private long quando;
    private String aviso;
    private Tela tela;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        viva = new WeakReference<>(this);
        alvo = pedido(getIntent());
        limpa();
        tela = new Tela(); setContentView(tela); tela.requestFocus();
        busca(false);
    }
    @Override protected void onNewIntent(Intent in) {
        super.onNewIntent(in); setIntent(in); alvo = pedido(in);
        if (alvo != null && !abas.isEmpty()) { int t = achaAba(abas); if (t >= 0) { aba = t; poe(0); } }
    }
    /** Sistema da tela inicial (id) -> aba do site. Os que nao tem aba propria vao para Multi, onde esta o RetroArch. */
    private static final Map<String, String> ABAS = new HashMap<>();
    static {
        String[] a = {"gba", "GBA", "n64", "N64", "nds", "DS", "n3ds", "3DS", "gc", "GC Wii", "wii", "GC Wii", "saturn", "Saturn", "dreamcast", "Dreamcast", "naomi", "Dreamcast", "psx", "PSX", "ps2", "PS2", "psp", "PSP", "arcade", "Arcade"};
        for (int i = 0; i < a.length; i += 2) ABAS.put(a[i], a[i + 1]);
    }
    private static String pedido(Intent i) { String id = i.getStringExtra("id"); return id == null ? i.getStringExtra("sistema") : ABAS.getOrDefault(id, "Multi"); }   // so o nome: tela inicial ate a 0.68
    /** Aba do sistema pedido; -1 se nenhuma. */
    private int achaAba(List<Aba> l) {
        if (alvo == null) return -1;
        for (int i = 0; i < l.size(); i++) if (alvo.equalsIgnoreCase(l.get(i).nome)) return i;
        return -1;
    }
    @SuppressWarnings("deprecation")
    @Override protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        frente = true; if (pendente != null) confirmacao();
        if (permApp != null && getPackageManager().canRequestPackageInstalls()) { App a = permApp; Apk k = permApk; permApp = null; permApk = null; lista = null; instala(a, k); return; }   // permissao recem-liberada: retoma a instalacao
        if (!abas.isEmpty()) confere();
        if (quando > 0 && System.currentTimeMillis() - quando > VALE) busca(true);
    }
    @Override protected void onPause() { super.onPause(); frente = false; }
    @Override protected void onDestroy() { cancela = true; rede.shutdownNow(); baixador.shutdown(); h.removeCallbacksAndMessages(null); super.onDestroy(); }

    // ---- dados

    private void busca(boolean forca) {
        if (buscando || rede.isShutdown()) return;
        buscando = true; falhou = false; tela.invalidate();
        boolean vazia = abas.isEmpty();
        rede.execute(() -> {
            File f = new File(getFilesDir(), "gamebeacon.json");
            if (vazia && f.isFile()) try { mostra(le(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)), f.lastModified()); } catch (Exception x) { Log.w(LOG, "copia", x); }
            long idade = System.currentTimeMillis() - f.lastModified();
            boolean ruim = false;
            if (forca || idade < 0 || idade > VALE) try {
                byte[] d = baixa(); List<Aba> l = le(new String(d, StandardCharsets.UTF_8));
                File t = new File(getFilesDir(), "gamebeacon.tmp"); Files.write(t.toPath(), d); Files.move(t.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
                mostra(l, System.currentTimeMillis());
            } catch (Exception x) { Log.w(LOG, "rede", x); ruim = true; }
            boolean r = ruim;
            h.post(() -> { buscando = false; falhou = r; tela.invalidate(); });
        });
    }
    private static byte[] baixa() throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(FONTE).openConnection();
        try {
            c.setConnectTimeout(10000); c.setReadTimeout(15000); c.setRequestProperty("User-Agent", "GBDroid"); c.setRequestProperty("Accept", "application/json");
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream e = c.getInputStream()) {
                ByteArrayOutputStream s = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
                while ((n = e.read(b)) > 0) { s.write(b, 0, n); if (s.size() > LIMITE) throw new IOException("grande demais"); }
                return s.toByteArray();
            }
        } finally { c.disconnect(); }
    }
    private static String campo(JSONObject o, String k) { return o.isNull(k) ? "" : o.optString(k).replaceAll("\\s+", " ").trim(); }
    private List<Aba> le(String s) throws Exception {
        JSONArray v = new JSONArray(s); Aba todos = new Aba(null); Map<String, Aba> m = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (int i = 0; i < v.length(); i++) {
            JSONObject o = v.optJSONObject(i); if (o == null) continue;
            App a = new App(); a.pacote = campo(o, "packageName"); a.nome = campo(o, "name"); a.versao = campo(o, "version"); a.link = campo(o, "link"); a.plataforma = campo(o, "platform");
            if (a.nome.isEmpty() || !a.link.startsWith("https://")) continue;
            if (a.plataforma.equalsIgnoreCase("DC")) a.plataforma = "Dreamcast";   // o site usa os dois nomes
            if (a.plataforma.equalsIgnoreCase("Android")) a.plataforma = "Frontend";   // no JSON; na pagina do site ja e Frontend
            if (a.plataforma.isEmpty()) a.plataforma = "Multi";
            try { a.data = Instant.parse(campo(o, "date")).toEpochMilli(); } catch (Exception x) { a.data = 0; }
            apks(a, o.optJSONArray("apks"), campo(o, "apkUrl")); todos.apps.add(a);
        }
        if (todos.apps.isEmpty()) throw new IOException("lista vazia");
        todos.apps.sort((x, y) -> x.data != y.data ? Long.compare(y.data, x.data) : x.nome.compareToIgnoreCase(y.nome));
        for (App a : todos.apps) m.computeIfAbsent(a.plataforma, Aba::new).apps.add(a);
        repetidos(todos.apps); marca(todos.apps);
        List<Aba> l = new ArrayList<>(); l.add(todos); l.addAll(m.values()); return l;
    }
    /** Troca a lista mantendo a aba e o item escolhidos. */
    private void mostra(List<Aba> l, long t) {
        h.post(() -> {
            String n = abas.isEmpty() ? null : abas.get(aba).nome; App a = atual();
            boolean ins = !abas.isEmpty() && abas.get(aba).instalados;
            abas = l; aba = Math.min(1, l.size() - 1); quando = t; instalados();
            for (int i = 1; i < abas.size(); i++) if (ins ? abas.get(i).instalados : n != null && n.equals(abas.get(i).nome)) aba = i;
            if (primeira) { primeira = false; int ta = achaAba(l); if (ta >= 0) aba = ta; else for (int i = 1; i < l.size(); i++) if (l.get(i).instalados) { aba = i; break; } }
            int k = 0; List<App> v = l.get(aba).apps;
            if (a != null) for (int i = 0; i < v.size(); i++) if (v.get(i).nome.equals(a.nome) && v.get(i).plataforma.equals(a.plataforma)) { k = i; break; }
            poe(k); avisaBadge();
        });
    }

    /** Dados de cada APK: do site, quando ele publica; senao, da lista que veio com o GBDroid. */
    private Map<String, JSONArray> semente; private final Map<String, Set<String>> porNome = new HashMap<>();
    private void apks(App a, JSONArray v, String unico) {
        if (semente == null) {
            semente = new HashMap<>();
            try (InputStream e = getResources().openRawResource(R.raw.pacotes)) {
                ByteArrayOutputStream s = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n; while ((n = e.read(b)) > 0) s.write(b, 0, n);
                JSONArray t = new JSONArray(new String(s.toByteArray(), StandardCharsets.UTF_8));
                for (int i = 0; i < t.length(); i++) { JSONArray x = t.getJSONArray(i); semente.put(x.getString(1), x); porNome.computeIfAbsent(x.getString(0), k -> new HashSet<>()).add(x.getString(2)); }
            } catch (Exception x) { Log.w(LOG, "semente", x); }
        }
        for (int i = 0; v != null && i < v.length(); i++) { JSONObject o = v.optJSONObject(i); if (o != null) apk(a, campo(o, "url"), campo(o, "name"), o); }
        if (a.apks.isEmpty() && !unico.isEmpty()) apk(a, unico, Uri.parse(unico).getLastPathSegment(), new JSONObject());
        if (!a.pacote.isEmpty()) a.pacotes.add(a.pacote);
        for (Apk k : a.apks) if (!k.pacote.isEmpty()) a.pacotes.add(k.pacote);
        if (a.pacotes.isEmpty() && porNome.containsKey(a.nome)) a.pacotes.addAll(porNome.get(a.nome));
        a.pacotes.removeAll(FALSOS);
    }
    private void apk(App a, String url, String nome, JSONObject o) {
        if (!url.startsWith("https://")) return;
        Apk k = new Apk(); k.url = url; k.nome = nome == null ? "" : nome; k.pacote = campo(o, "packageName"); k.versao = campo(o, "versionName"); k.codigo = o.optLong("versionCode"); k.minimo = o.optInt("minSdk"); k.sha = campo(o, "sha256").replace("sha256:", "").toLowerCase(Locale.ROOT);
        JSONArray s = semente.get(url);
        if (k.pacote.isEmpty() && s != null) { k.pacote = s.optString(2); k.versao = s.optString(3); k.codigo = s.optLong(4); k.minimo = s.optInt(5); }
        if (k.minimo == 0) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("sdk(\\d\\d)").matcher(k.nome); if (m.find()) k.minimo = Integer.parseInt(m.group(1)); }
        String n = k.nome.toLowerCase(Locale.ROOT);
        if (k.minimo <= Build.VERSION.SDK_INT && !n.contains("v7a") && !n.contains("x86") && !n.contains("chromeos") && !n.contains("8elite")) a.apks.add(k);   // o que nao serve no aparelho nem aparece
    }
    /** Dois apps da lista com o mesmo pacote (copias): nao da para comparar as versoes. */
    private static void repetidos(List<App> l) {
        Map<String, App> m = new HashMap<>();
        for (App a : l) for (String p : a.pacotes) { App o = m.put(p, a); if (o != null) o.dividido = a.dividido = true; }
    }
    private SharedPreferences pref() { return getSharedPreferences("loja", 0); }
    private void marca(List<App> l) {
        for (App a : l) {
            a.instalado = null; a.nova = a.emDia = false;
            for (String p : a.pacotes) try {
                PackageInfo i = getPackageManager().getPackageInfo(p, 0); String dono = pref().getString(p, "");
                if (a.dividido && !dono.isEmpty() && !dono.equals(a.nome)) continue;   // instalado por aqui, mas e o outro
                a.instalado = p; long menor = Long.MAX_VALUE;
                for (Apk k : a.apks) if (k.pacote.equals(p) && k.codigo > 0) menor = Math.min(menor, k.codigo);
                int r = a.dividido && dono.isEmpty() ? -1 : menor != Long.MAX_VALUE ? i.getLongVersionCode() < menor ? 1 : 0 : compara(a.versao, i.versionName);
                a.nova = r == 1; a.emDia = r == 0;
                break;
            } catch (android.content.pm.PackageManager.NameNotFoundException x) { }
        }
    }
    private static final java.util.regex.Pattern NUMEROS = java.util.regex.Pattern.compile("^[vV]?(\\d+(?:\\.\\d+)+)(?![\\w])"), BUILD = java.util.regex.Pattern.compile("(?i)\\bbuild\\s*(\\d+)");
    /** 1 = a da lista e mais nova, 0 = em dia, -1 = nao da para saber (nomes como nightly, ou mesmo numero com textos diferentes). */
    static int compara(String nova, String atual) {
        if (nova == null || atual == null || nova.isEmpty()) return -1;
        if (nova.replaceFirst("^[vV]", "").equals(atual.replaceFirst("^[vV]", ""))) return 0;
        java.util.regex.Matcher a = NUMEROS.matcher(nova), b = NUMEROS.matcher(atual); if (!a.find() || !b.find()) return -1;
        String[] x = a.group(1).split("\\."), y = b.group(1).split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) { long p = i < x.length ? n(x[i]) : 0, q = i < y.length ? n(y[i]) : 0; if (p != q) return p > q ? 1 : 0; }
        a = BUILD.matcher(nova); b = BUILD.matcher(atual);
        return a.find() && b.find() ? n(a.group(1)) > n(b.group(1)) ? 1 : 0 : -1;
    }
    private static long n(String s) { return s.length() > 15 ? 0 : Long.parseLong(s); }
    /** Aba "Instalados", logo depois de "Todos"; versoes novas primeiro. */
    private void instalados() {
        Aba t = null; if (abas.size() > 1 && abas.get(1).instalados) abas.remove(1);
        for (App a : abas.get(0).apps) if (a.instalado != null) { if (t == null) { t = new Aba(null); t.instalados = true; } t.apps.add(a); }
        if (t != null) { t.apps.sort((x, y) -> Boolean.compare(y.nova, x.nova)); abas.add(1, t); }
    }
    /** Diz a tela inicial (mesma assinatura) quantos apps instalados tem versao nova, para o badge do menu. */
    private int badgeAnterior = -1;
    private void avisaBadge() {
        if (abas.isEmpty()) return;
        int n = 0; for (App a : abas.get(0).apps) if (a.instalado != null && a.nova) n++;
        if (n == badgeAnterior) return; badgeAnterior = n;
        try { sendBroadcast(new Intent().setClassName("gbdroid.inicio", "gbdroid.inicio.Badge").putExtra("n", n)); } catch (Exception x) { Log.w(LOG, "badge", x); }
    }
    private void confere() {
        Aba v = abas.get(aba); App a = atual(); marca(abas.get(0).apps); instalados();
        aba = Math.min(1, abas.size() - 1); for (int i = 1; i < abas.size(); i++) if (abas.get(i) == v || v.instalados && abas.get(i).instalados) aba = i;
        int k = a == null ? 0 : abas.get(aba).apps.indexOf(a); String s = aviso; poe(Math.max(0, k)); aviso = s;
        avisaBadge();
    }

    // ---- baixar e instalar

    private File pasta() { return new File(getCacheDir(), "loja"); }
    private void limpa() { File[] f = pasta().listFiles(); if (f != null) for (File x : f) x.delete(); }
    private void diz(String t, String d) { lista = new Lista(t, d).mais(getString(R.string.entendi), () -> { }); tela.invalidate(); }
    private void opcoes() {
        App a = atual(); if (a == null) { busca(true); return; }
        boolean play = a.link.startsWith("https://play.google.com/");
        Lista l = new Lista(a.nome, a.versao.isEmpty() ? a.plataforma : a.plataforma + "  ·  " + a.versao);
        String ins = getString(a.nova ? R.string.loja_atualiza : a.instalado != null ? R.string.loja_de_novo : R.string.loja_instalar);
        Intent i = a.instalado == null ? null : getPackageManager().getLaunchIntentForPackage(a.instalado);
        Runnable r = () -> { if (a.apks.size() == 1) instala(a, a.apks.get(0)); else escolhe(a); };
        if (!a.apks.isEmpty() && (a.nova || i == null)) l.mais(ins, r);
        if (play && a.nova) l.mais(getString(R.string.loja_play), this::pagina);
        if (i != null) l.mais(getString(R.string.abrir), () -> { try { startActivity(i); } catch (Exception x) { diz(getString(R.string.nao_abriu, a.nome), null); } });
        if (!a.apks.isEmpty() && !a.nova && i != null) l.mais(ins, r);
        if (!play || !a.nova) l.mais(getString(play ? R.string.loja_play : R.string.loja_pagina), this::pagina);
        lista = l; tela.invalidate();
    }
    private void escolhe(App a) {
        List<Apk> v = new ArrayList<>(a.apks); v.sort((x, y) -> peso(x, a) != peso(y, a) ? peso(x, a) - peso(y, a) : y.minimo != x.minimo ? y.minimo - x.minimo : x.nome.compareToIgnoreCase(y.nome));
        Lista l = new Lista(getString(R.string.loja_arquivo), a.nome); for (Apk k : v) l.mais(k.nome, () -> instala(a, k));
        lista = l; tela.invalidate();
    }
    private static int peso(Apk k, App a) { return (k.pacote.equals(a.instalado) ? 0 : 2) + (FALSOS.contains(k.pacote) || k.nome.toLowerCase(Locale.ROOT).matches(".*(antutu|ludashi|pubg|spoof|parallel|companion|legacy|[_-]vr\\b|-xr\\b|ra32|armv7).*") ? 1 : 0); }
    private void instala(App a, Apk k) {
        if (baixando != null) return;
        if (!getPackageManager().canRequestPackageInstalls()) {
            permApp = a; permApk = k;   // ao voltar com a permissao liberada, o onResume retoma a instalacao
            lista = new Lista(getString(R.string.loja_permite), getString(R.string.loja_permite_det)).mais(getString(R.string.loja_abrir_ajuste), () -> {
                try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); } catch (Exception x) { Log.w(LOG, x); }
            }).mais(getString(R.string.cancelar), () -> { permApp = null; permApk = null; });
            tela.invalidate(); return;
        }
        baixando = a.nome; pct = 0; cancela = entregue = false; sessao = -1; pendente = null; getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); tela.invalidate();
        baixador.execute(() -> {
            File f = new File(pasta(), "app.apk"); int erro = 0;
            try {
                pasta().mkdirs(); traz(k, f);
                PackageInfo i = cancela ? null : getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
                if (!cancela) {
                    if (i == null) throw new IOException("nao e um APK");
                    if (i.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT) erro = R.string.loja_antigo; else entrega(f, a, i.packageName);
                }
            } catch (Exception x) { Log.w(LOG, "baixar", x); erro = f.getParentFile().getUsableSpace() < 50 << 20 || "espaco".equals(x.getMessage()) ? R.string.loja_espaco : -1; }
            f.delete(); int e = erro;
            h.post(() -> { boolean c = cancela; if (c) desiste(); if (e != 0 || c) acabou(); else entregue = true; if (e != 0 && !c) diz(getString(R.string.loja_nao_baixou), e > 0 ? getString(e) : a.nome); });
        });
    }
    /** Larga a instalacao ja entregue ao Android. Se ele ja estiver instalando, ela termina sozinha. */
    private void desiste() {
        int s = sessao; sessao = -1; pendente = null;
        if (s >= 0) try { getPackageManager().getPackageInstaller().abandonSession(s); } catch (Exception x) { Log.w(LOG, "abandonar", x); }
    }
    private void confirmacao() {
        Intent i = pendente; pendente = null;
        try { startActivity(i); } catch (Exception x) { Log.w(LOG, x); desiste(); acabou(); }
    }
    private void acabou() { baixando = null; pendente = null; getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); tela.invalidate(); }
    private void traz(Apk k, File f) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(k.url).openConnection();
        try {
            c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setRequestProperty("User-Agent", "GBDroid"); c.setRequestProperty("Accept-Encoding", "identity");
            if (c.getResponseCode() != 200 || !"https".equals(c.getURL().getProtocol())) throw new IOException("HTTP " + c.getResponseCode());
            long tot = c.getContentLengthLong(), ja = 0; if (tot > 0 && f.getParentFile().getUsableSpace() < tot * 5 / 2) throw new IOException("espaco");
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            try (InputStream e = c.getInputStream(); OutputStream s = Files.newOutputStream(f.toPath())) {
                byte[] b = new byte[1 << 16]; int n;
                while (!cancela && (n = e.read(b)) > 0) { s.write(b, 0, n); d.update(b, 0, n); ja += n; int p = tot > 0 ? (int) (ja * 100 / tot) : 0; if (p != pct) { pct = p; tela.postInvalidate(); } }
            }
            if (cancela) return;
            if (tot > 0 && ja != tot) throw new IOException("incompleto");
            if (!k.sha.isEmpty()) { StringBuilder s = new StringBuilder(); for (byte x : d.digest()) s.append(String.format("%02x", x)); if (!s.toString().equals(k.sha)) throw new IOException("SHA-256 diferente"); }
        } finally { c.disconnect(); }
    }
    private void entrega(File f, App a, String pacote) throws Exception {
        pct = 101; tela.postInvalidate();
        PackageInstaller pi = getPackageManager().getPackageInstaller();
        for (PackageInstaller.SessionInfo s : pi.getMySessions()) try { pi.abandonSession(s.getSessionId()); } catch (Exception x) { }
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL); p.setAppPackageName(pacote); p.setSize(f.length());
        int id = pi.createSession(p); sessao = id;
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream e = new FileInputStream(f); OutputStream o = s.openWrite("app", 0, f.length())) { byte[] b = new byte[1 << 16]; int n; while ((n = e.read(b)) > 0) o.write(b, 0, n); s.fsync(o); }
            if (cancela) return;
            Intent r = new Intent(this, Instalou.class).putExtra("nome", a.nome).putExtra("pacote", pacote);
            s.commit(PendingIntent.getBroadcast(this, id, r, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender());
        }
    }
    void resposta(Intent i) {
        int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE); String nome = i.getStringExtra("nome");
        boolean minha = baixando != null && i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) == sessao;   // resposta de uma que o usuario largou nao mexe na atual
        if (!minha && s != PackageInstaller.STATUS_SUCCESS) return;
        if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            pendente = i.getParcelableExtra(Intent.EXTRA_INTENT); if (pendente == null) { desiste(); acabou(); return; }
            pendente.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); if (frente) confirmacao();   // em segundo plano o Android barraria sem erro: fica para o onResume
            return;
        }
        if (minha) acabou(); Log.i(LOG, "instalador " + s + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        if (s == PackageInstaller.STATUS_SUCCESS) { try { sendBroadcast(new Intent().setClassName("gbdroid.menu", "gbdroid.menu.Som").putExtra("som", "pronto")); } catch (Exception x) { Log.w(LOG, "som", x); }
            pref().edit().putString(i.getStringExtra("pacote"), nome).apply(); if (!abas.isEmpty()) confere(); if (baixando == null) diz(getString(R.string.loja_feito, nome), null);
            if (!frente) try { startActivity(new Intent(this, Loja.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception x) { Log.w(LOG, x); } }   // apos a tela de instalar do Android, volta ao GameBeacon (nao a home/wizard)
        else if (s != PackageInstaller.STATUS_FAILURE_ABORTED) {
            String m = String.valueOf(i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            diz(getString(R.string.loja_nao_instalou), s == PackageInstaller.STATUS_FAILURE_STORAGE ? getString(R.string.loja_espaco) : s == PackageInstaller.STATUS_FAILURE_CONFLICT || m.contains("UPDATE_INCOMPATIBLE") || m.contains("DOWNGRADE") ? getString(R.string.loja_conflito) : nome);
        }
    }

    // ---- botoes

    private App atual() { return abas.isEmpty() || sel >= abas.get(aba).apps.size() ? null : abas.get(aba).apps.get(sel); }
    private void poe(int k) {
        int n = abas.isEmpty() ? 0 : abas.get(aba).apps.size();
        sel = Math.max(0, Math.min(k, n - 1));
        if (sel < topo) topo = sel; if (sel >= topo + LINHAS) topo = sel - LINHAS + 1;
        topo = Math.max(0, Math.min(topo, n - LINHAS)); aviso = null; tela.invalidate();
    }
    private void anda(int d, boolean novo) {
        if (abas.isEmpty()) return;
        int n = abas.get(aba).apps.size(), k = sel + d;
        if (Math.abs(d) == 1 && novo) k = (k + n) % n;   // da a volta so com um novo aperto
        poe(k);
    }
    private void troca(int d) { int m = abas.size() - 1; if (m < 1) return; aba = 1 + (((aba - 1 + d) % m) + m) % m; topo = 0; tela.desliza(d); poe(0); }   // indice 0 e a lista-mestre (oculta): gira so entre as visiveis
    private void pagina() {
        App a = atual(); if (a == null) return;
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(a.link)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (a.link.startsWith("https://play.google.com/")) try { startActivity(new Intent(i).setPackage("com.android.vending")); return; } catch (Exception x) { Log.w(LOG, "play", x); }   // sem perguntar com qual app
        try { startActivity(i); }
        catch (Exception x) { Log.w(LOG, x); aviso = getString(R.string.nao_abriu, a.nome); tela.invalidate(); }
    }

    private void confirma() { Lista l = lista; if (l == null) { opcoes(); return; } lista = null; tela.invalidate(); l.acoes.get(l.sel).run(); }
    private void volta() { if (baixando != null) { cancela = true; if (entregue) { desiste(); acabou(); } } else if (lista != null) { lista = null; tela.invalidate(); } else finish(); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        boolean desce = e.getAction() == KeyEvent.ACTION_DOWN, um = desce && e.getRepeatCount() == 0; int t = e.getKeyCode();
        boolean b = t == KeyEvent.KEYCODE_BUTTON_B || t == KeyEvent.KEYCODE_BACK, ok = t == KeyEvent.KEYCODE_BUTTON_A || t == KeyEvent.KEYCODE_DPAD_CENTER || t == KeyEvent.KEYCODE_ENTER;
        if (b) { if (um) volta(); return true; }
        if ((baixando != null || lista != null) && (ok || KeyEvent.isGamepadButton(t) || t >= KeyEvent.KEYCODE_DPAD_UP && t <= KeyEvent.KEYCODE_DPAD_RIGHT || t == KeyEvent.KEYCODE_MENU)) {
            if (baixando != null || !desce) return true;
            if (ok) { if (um) confirma(); }
            else if (t == KeyEvent.KEYCODE_DPAD_UP || t == KeyEvent.KEYCODE_DPAD_DOWN) { int n = lista.nomes.size(); lista.sel = (lista.sel + (t == KeyEvent.KEYCODE_DPAD_UP ? n - 1 : 1)) % n; tela.invalidate(); }
            return true;
        }
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP: if (desce) anda(-1, um); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (desce) anda(1, um); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_BUTTON_L1: if (um) troca(-1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_BUTTON_R1: if (um) troca(1); return true;
            case KeyEvent.KEYCODE_BUTTON_L2: if (desce) anda(-LINHAS, false); return true;
            case KeyEvent.KEYCODE_BUTTON_R2: if (desce) anda(LINHAS, false); return true;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: if (um) confirma(); return true;
            case KeyEvent.KEYCODE_BUTTON_Y: case KeyEvent.KEYCODE_MENU: if (um) busca(true); return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---- desenho

    /** O visual da GBDroid Settings: fundo com brilho azul, cartoes arredondados, item em foco claro e abas a vista. Medidas em 1/720 da tela. */
    private class Tela extends View {
        private static final int AZUL = 0xFF4A90CD, VERDE = 0xFF7FD0A0, AMBAR = 0xFFE5B567, VERMELHO = 0xFFE0655C, BRANCO = 0xFFF0F4FA, CINZA = 0xFF96A2B4, CARTAO = 0xFF141A25, CLARO = 0xFFE9F0F9, TINTA = 0xFF101722;
        private static final float TOPO = 176, ALT = 96, RODAPE = 660;
        private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Map<String, Bitmap> icones = new HashMap<>();
        private final RectF r = new RectF();
        private final Typeface forte = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private final List<RectF> alvos = new ArrayList<>(); private final List<Runnable> toques = new ArrayList<>();
        private Bitmap marca; private Shader ceu; private int ceuAlt;
        private float x0, y0, resto; private boolean arrasta; private long virou; private int lado;

        Tela() { super(Loja.this); setFocusable(true); setFocusableInTouchMode(true); setDefaultFocusHighlightEnabled(false); }
        void desliza(int d) { lado = d; virou = android.animation.ValueAnimator.areAnimatorsEnabled() ? System.nanoTime() / 1000000 : 0; }
        private void alvo(float e, float c, float d, float b, Runnable q) { alvos.add(new RectF(e, c, d, b)); toques.add(q); }
        private void caixa(Canvas c, float e, float t, float d, float b, float raio, int cor) { r.set(e, t, d, b); p.setColor(cor); c.drawRoundRect(r, raio, raio, p); }
        private float larg(String t, float tam, boolean f) { p.setTypeface(f ? forte : Typeface.DEFAULT); p.setTextSize(tam); return p.measureText(t); }
        private void texto(Canvas c, String t, float x, float y, float tam, int cor, boolean f, Paint.Align al, float max) {
            p.setTypeface(f ? forte : Typeface.DEFAULT); p.setTextSize(tam); p.setColor(cor); p.setTextAlign(al);
            c.drawText(max > 0 ? TextUtils.ellipsize(t, p, max, TextUtils.TruncateAt.END).toString() : t, x, y, p);
        }
        private String nome(int i) { Aba b = abas.get(i); String n = b.nome; return b.instalados ? getString(R.string.loja_instalados) : n == null ? getString(R.string.loja_todos) : n; }
        private String dia(long t) { return t == 0 ? "" : DateUtils.getRelativeTimeSpanString(Math.min(t, System.currentTimeMillis()), System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString(); }
        /** Icone do site para o sistema; nome novo, ainda sem desenho, fica so com o texto. */
        private Bitmap icone(String n) {
            if (n == null) return null;
            String k = n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            if (!icones.containsKey(k)) { int id = getResources().getIdentifier("sis_" + k, "drawable", getPackageName()); icones.put(k, id == 0 ? null : BitmapFactory.decodeResource(getResources(), id)); }
            return icones.get(k);
        }
        private void figura(Canvas c, Bitmap b, float x, float y, float l, float h) {
            float f = Math.min(l / b.getWidth(), h / b.getHeight()), bl = b.getWidth() * f / 2, bh = b.getHeight() * f / 2; r.set(x - bl, y - bh, x + bl, y + bh); p.setColor(0xFFFFFFFF); c.drawBitmap(b, null, r, p);
        }

        @Override protected void onDraw(Canvas c) {
            float u = Math.min(getWidth(), getHeight()) / 720f; alvos.clear(); toques.clear();
            if (ceu == null || ceuAlt != getHeight()) { ceuAlt = getHeight(); ceu = new LinearGradient(0, 0, 0, ceuAlt, new int[]{0xFF14233A, 0xFF0D131D, 0xFF0B0E14}, null, Shader.TileMode.CLAMP); }
            p.setColor(0xFFFFFFFF); p.setShader(ceu); c.drawRect(0, 0, getWidth(), getHeight(), p); p.setShader(null);
            c.translate((getWidth() - 720 * u) / 2, (getHeight() - 720 * u) / 2); c.scale(u, u);
            topo(c);
            if (abas.isEmpty()) vazia(c); else { abas(c); apps(c); }
            boolean sobre = baixando != null || lista != null;
            if (sobre) { alvos.clear(); toques.clear(); p.setColor(0xB3000000); c.drawRect(-getWidth(), -getHeight(), 2 * getWidth(), 2 * getHeight(), p); if (baixando != null) baixa(c); else lista(c); }
            p.setColor(0xFF0E131C); c.drawRect(-getWidth(), RODAPE + 4, 2 * getWidth(), 2 * getHeight(), p);
            if (baixando != null) dicas(c, "B", getString(R.string.cancelar), (Runnable) Loja.this::volta);
            else if (abas.isEmpty() && !sobre) dicas(c, "Y", getString(R.string.loja_atualizar), (Runnable) () -> busca(true), "B", getString(R.string.voltar), (Runnable) Loja.this::volta);
            else if (sobre) dicas(c, "A", getString(R.string.selecionar), (Runnable) Loja.this::confirma, "B", getString(R.string.voltar), (Runnable) Loja.this::volta);
            else dicas(c, "A", getString(R.string.selecionar), (Runnable) Loja.this::confirma, "B", getString(R.string.voltar), (Runnable) Loja.this::volta, "Y", getString(R.string.loja_atualizar), (Runnable) () -> busca(true));
        }
        private void topo(Canvas c) {
            if (marca == null) { Bitmap b = BitmapFactory.decodeResource(getResources(), R.drawable.icone_frente); int l = b.getWidth(), h = b.getHeight(); marca = Bitmap.createBitmap(b, l * 26 / 100, h * 23 / 100, l * 48 / 100, h * 53 / 100); }   // sem a folga do icone adaptavel
            caixa(c, 34, 22, 98, 86, 18, 0xFF1A2C40); figura(c, marca, 66, 54, 50, 50);
            texto(c, "GameBeacon", 116, 52, 34, BRANCO, true, Paint.Align.LEFT, 0);
            boolean mal = aviso != null || falhou && !buscando;
            String st = aviso != null ? aviso : buscando ? getString(R.string.loja_buscando) : falhou ? getString(R.string.loja_falhou) : abas.isEmpty() ? "" : getString(R.string.n_de_n, sel + 1, abas.get(aba).apps.size());
            texto(c, st, 116, 81, 20, mal ? VERMELHO : 0xFF8FB8DC, false, Paint.Align.LEFT, 570);
        }
        private void vazia(Canvas c) {
            if (buscando) return;
            caixa(c, 28, 300, 692, 392, 20, CARTAO); texto(c, getString(R.string.loja_sem), 360, 354, 24, BRANCO, true, Paint.Align.CENTER, 620);
        }
        private float cheia(int i) { return larg(nome(i), 21, true) + 36 + (icone(abas.get(i).nome) == null ? 0 : 42); }
        /** A aba atual no meio e as vizinhas dos dois lados, em roda. */
        private void abas(Canvas c) {
            float y = 104, b = 160; caixa(c, 28, y, 692, b, 16, 0xFF0C111A);
            texto(c, "L1", 54, 139, 17, 0xFF6C7A8E, true, Paint.Align.CENTER, 0); texto(c, "R1", 666, 139, 17, 0xFF6C7A8E, true, Paint.Align.CENTER, 0);
            int vis = abas.size() - 1, cur = aba - 1; float m = cheia(aba), dir = 360 + m / 2, esq = 360 - m / 2, anda = passo() * 60 * lado;   // vis = abas visiveis (sem o mestre 0); cur = posicao do atual entre elas
            c.save(); c.clipRect(80, y, 640, b); c.translate(anda, 0);
            chip(c, aba, esq, dir, true);
            for (int k = 1; k <= vis / 2; k++) { int i = 1 + (cur + k) % vis; float l = cheia(i); if (dir > 640) break; chip(c, i, dir + 4, dir + 4 + l, false); dir += 4 + l; }
            for (int k = 1; k <= (vis - 1) / 2; k++) { int i = 1 + ((cur - k) % vis + vis) % vis; float l = cheia(i); if (esq < 80) break; chip(c, i, esq - 4 - l, esq - 4, false); esq -= 4 + l; }
            c.restore();
            for (int k = 0; k < 2; k++) { float a = k == 0 ? 80 : 640, z = k == 0 ? 120 : 600; p.setColor(0xFFFFFFFF); p.setShader(new LinearGradient(a, 0, z, 0, 0xFF0C111A, 0x000C111A, Shader.TileMode.CLAMP)); c.drawRect(Math.min(a, z), y, Math.max(a, z), b, p); p.setShader(null); }   // some aos poucos nas pontas
            alvo(28, y, 80, b, () -> troca(-1)); alvo(640, y, 692, b, () -> troca(1));
        }
        private void chip(Canvas c, int i, float e, float d, boolean s) {
            if (s) caixa(c, e, 109, d, 155, 12, 0xFF2F6FAE);
            Bitmap b = icone(abas.get(i).nome); float x = e + 18; if (b != null) { figura(c, b, x + 17, 132, 34, 32); x += 42; }
            texto(c, nome(i), x, 139, 21, s ? 0xFFFFFFFF : 0xFFB4BFCE, true, Paint.Align.LEFT, 0);
            int v = (i - aba + abas.size()) % abas.size(), q = v > abas.size() / 2 ? v - abas.size() : v; if (!s && d > 80 && e < 640) alvo(Math.max(80, e), 104, Math.min(640, d), 160, () -> troca(q));
        }
        /** 1 -> 0 enquanto a aba nova entra. */
        private float passo() { float k = virou == 0 ? 1 : (System.nanoTime() / 1000000 - virou) / 170f; if (k >= 1) { virou = 0; return 0; } postInvalidateOnAnimation(); return (1 - k) * (1 - k); }
        private void apps(Canvas c) {
            Aba b = abas.get(aba); List<App> l = b.apps; boolean mista = b.instalados || b.nome == null; float f = passo();
            int s = c.saveLayerAlpha(0, TOPO - 8, 720, RODAPE + 4, (int) (255 * (1 - f))); c.translate(f * 46 * lado, 0);
            for (int k = 0; k < LINHAS && topo + k < l.size(); k++) { int q = topo + k; float y = TOPO + k * ALT; cartao(c, l.get(q), y, q == sel, mista, b.instalados); alvo(20, y, 700, y + ALT, () -> { boolean ja = q == sel; poe(q); if (ja) confirma(); }); }
            c.restoreToCount(s);
            if (l.size() > LINHAS) { float t = LINHAS * ALT - 8, h = Math.max(30, t * LINHAS / l.size()), y = TOPO + (t - h) * topo / (l.size() - LINHAS); caixa(c, 704, y, 709, y + h, 2.5f, 0xFF3A4656); }
        }
        private void cartao(Canvas c, App i, float y, boolean s, boolean mista, boolean inst) {
            float b = y + ALT - 9, m = (y + b) / 2; caixa(c, 28, y, 692, b, 20, s ? CLARO : CARTAO);
            Bitmap g = icone(i.plataforma); caixa(c, 44, m - 26, 96, m + 26, 15, s ? 0x334A90CD : 0x474A90CD);
            if (g != null) figura(c, g, 70, m, 40, 38); else texto(c, i.nome.substring(0, 1).toUpperCase(Locale.ROOT), 70, m + 9, 25, s ? TINTA : AZUL, true, Paint.Align.CENTER, 0);
            texto(c, "\u203A", 672, m + 10, 34, s ? TINTA : 0xFF6C7A8E, false, Paint.Align.CENTER, 0);
            float fim = 650; String e = i.nova ? getString(R.string.loja_nova) : i.instalado != null ? getString(inst && i.emDia ? R.string.loja_em_dia : R.string.loja_instalado) : null;
            if (e != null) {
                int cor = i.nova ? AMBAR : VERDE, tinta = !s ? cor : i.nova ? 0xFF7A5410 : 0xFF1F6B45; float l = larg(e, 17, true) + 24;
                caixa(c, fim - l, m - 16, fim, m + 16, 16, cor & 0xFFFFFF | (s ? 0x55000000 : 0x2B000000)); texto(c, e, fim - l / 2, m + 6, 17, tinta, true, Paint.Align.CENTER, 0); fim -= l + 14;
            }
            StringBuilder d = new StringBuilder(); for (String x : new String[]{mista ? i.plataforma : "", i.versao, dia(i.data)}) if (!x.isEmpty()) d.append(d.length() == 0 ? "" : "  \u00B7  ").append(x);
            texto(c, i.nome, 112, m - 4, 24, s ? TINTA : BRANCO, true, Paint.Align.LEFT, fim - 112); texto(c, d.toString(), 112, m + 23, 18, s ? 0xFF45546A : CINZA, false, Paint.Align.LEFT, fim - 112);
        }

        // ---- janelas sobre a lista

        private void janela(Canvas c, float t, float b) { caixa(c, 60, t, 660, b, 26, 0xFF182131); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(0xFF2C3A50); c.drawRoundRect(r, 26, 26, p); p.setStyle(Paint.Style.FILL); }
        private void botao(Canvas c, String t, float y, boolean s, TextUtils.TruncateAt onde) {
            caixa(c, 90, y, 630, y + 62, 16, s ? CLARO : 0xFF27344A); float g = Math.max(17, Math.min(22, 22 * 500 / Math.max(1, larg(t, 22, true)))); p.setTextSize(g);
            texto(c, TextUtils.ellipsize(t, p, 500, onde).toString(), 360, y + 39, g, s ? TINTA : BRANCO, true, Paint.Align.CENTER, 0);
        }
        private void baixa(Canvas c) {
            boolean fim = pct > 100; janela(c, 212, 470);
            texto(c, baixando, 90, 268, 28, BRANCO, true, Paint.Align.LEFT, 540);
            texto(c, getString(fim ? R.string.loja_preparando : R.string.loja_baixando), 90, 306, 21, 0xFFC4CCD8, false, Paint.Align.LEFT, 0); if (!fim) texto(c, pct + "%", 630, 306, 21, 0xFF8FB8DC, true, Paint.Align.RIGHT, 0);
            caixa(c, 90, 330, 630, 344, 7, 0xFF0C111A); caixa(c, 90, 330, 90 + Math.max(14, 540 * Math.min(100, pct) / 100f), 344, 7, AZUL);
            botao(c, getString(R.string.cancelar), 376, true, TextUtils.TruncateAt.END); alvo(90, 376, 630, 438, Loja.this::volta);
        }
        private void lista(Canvas c) {
            Lista l = lista; int n = l.nomes.size(); StaticLayout d = null;
            if (l.detalhe != null) { p.setTypeface(Typeface.DEFAULT); p.setTextSize(21); p.setTextAlign(Paint.Align.LEFT); d = StaticLayout.Builder.obtain(l.detalhe, 0, l.detalhe.length(), new TextPaint(p), 540).setLineSpacing(0, 1.2f).setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).build(); }
            float extra = d == null ? 0 : d.getHeight() + 12; int cabem = Math.min(n, 5), ini = Math.max(0, Math.min(l.sel - 2, n - cabem)); float h = 62 + extra + 22 + cabem * 72 - 10 + 28, y = Math.max(16, (RODAPE - h) / 2);
            alvo(-9999, -9999, 9999, 9999, Loja.this::volta); janela(c, y, y + h); alvo(60, y, 660, y + h, () -> { });
            texto(c, l.titulo, 90, y + 54, 28, BRANCO, true, Paint.Align.LEFT, 540);
            if (d != null) { d.getPaint().setColor(0xFFC4CCD8); c.save(); c.translate(90, y + 72); d.draw(c); c.restore(); }
            float t = y + 62 + extra + 22;
            for (int k = 0; k < cabem; k++) { int q = ini + k; float z = t + k * 72; botao(c, l.nomes.get(q), z, q == l.sel, TextUtils.TruncateAt.MIDDLE); alvo(90, z, 630, z + 67, () -> { l.sel = q; confirma(); }); }
            if (n > cabem) { float a = cabem * 72 - 10, b = a * cabem / n, z = t + (a - b) * ini / (n - cabem); caixa(c, 642, z, 647, z + b, 2.5f, 0xFF4A5A72); }
        }
        private void dicas(Canvas c, Object... t) {
            float x = 40; for (int i = 0; i < t.length; i += 3) {
                float l = larg((String) t[i + 1], 20, false); p.setColor(0xFF2A3342); c.drawCircle(x + 14, 692, 14, p); texto(c, (String) t[i], x + 14, 698, 17, BRANCO, true, Paint.Align.CENTER, 0);
                texto(c, (String) t[i + 1], x + 36, 699, 20, 0xFFC4CCD8, false, Paint.Align.LEFT, 0); alvo(x - 17, RODAPE + 4, x + 36 + l + 17, 720, (Runnable) t[i + 2]); x += 36 + l + 34;
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float u = Math.min(getWidth(), getHeight()) / 720f, x = (e.getX() - (getWidth() - 720 * u) / 2) / u, y = (e.getY() - (getHeight() - 720 * u) / 2) / u, dx = x - x0; boolean livre = lista == null && baixando == null && !abas.isEmpty();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = x; y0 = resto = y; arrasta = false; return true;
                case MotionEvent.ACTION_MOVE:
                    if (!livre || !arrasta && (Math.abs(y - y0) < 24 || Math.abs(dx) > Math.abs(y - y0))) return true;
                    arrasta = true; int k = (int) ((resto - y) / ALT);
                    if (k != 0) { resto -= k * ALT; int n = abas.get(aba).apps.size(); topo = Math.max(0, Math.min(topo + k, n - LINHAS)); sel = Math.max(topo, Math.min(sel, topo + LINHAS - 1)); invalidate(); }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (arrasta) return true;
                    if (livre && Math.abs(dx) > 90) { troca(dx < 0 ? 1 : -1); return true; }
                    for (int i = alvos.size() - 1; i >= 0; i--) if (alvos.get(i).contains(x, y)) { Runnable q = toques.get(i); q.run(); return true; }   // o ultimo desenhado esta por cima
                    return true;
            }
            return true;
        }
    }
}
