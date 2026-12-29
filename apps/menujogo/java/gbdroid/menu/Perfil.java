package gbdroid.menu;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;

/** Perfil por app: modo de desempenho e se o Google fica suspenso enquanto ele esta aberto.
 *  files/j/PACOTE guarda "suspende(0|1) eco|auto|max troca(0|1) analogico(0|1) jogo(0|1) filtro(0-4) tamanho(2-5)" para o menu.sh ler sem acordar o app. */
class Perfil {
    static final String[] MODOS = {"eco", "auto", "max"};
    /** Emuladores que nem sempre se declaram como jogo. */
    static final String[] EMULADORES = {"com.retroarch", "org.ppsspp.", "org.dolphinemu.", "me.magnum.melonds", "com.dsemu.drastic",
            "com.github.stenzek.duckstation", "xyz.aethersx2.", "com.flycast.", "com.reicast.", "io.recompiled.redream", "org.mupen64plusae.",
            "com.explusalpha.", "com.imagine.", "com.fastemulator.", "it.dbtecno.", "org.citra.", "io.github.lime3ds", "org.azahar_emu.",
            "org.scummvm.", "com.epsxe.", "com.seleuco.", "org.uoyabause.", "org.devmiyax.", "com.nostalgiaemulators.", "com.swordfish.lemuroid",
            "org.vita3k.", "com.johnemulators.", "com.androidemu.", "eu.kanade.dolphin", "com.sega.", "com.limelight", "gbdroid.jogo.", "app.gb"};
    /** Versoes de terceiros mudam o comeco do pacote (io.github.fulano.azahar): vale tambem o nome do emulador no meio. */
    private static final String[] NOMES = {"retroarch", "melonds", "melonadeds", "azahar", "citra", "lime3ds", "duckstation", "ppsspp", "aethersx2", "nethersx2", "dolphinemu", "flycast", "mupen64", "yabasanshiro"};

    static boolean doGoogle(String p) {
        return p.startsWith("com.google.") || p.equals("com.android.vending") || p.equals("com.android.chrome");
    }

    private static boolean emulador(String p) { for (String e : EMULADORES) if (p.startsWith(e)) return true; for (String n : NOMES) if (p.toLowerCase(java.util.Locale.ROOT).contains(n)) return true; return false; }
    private static boolean jogo(Context c, String p) {
        try {
            ApplicationInfo a = c.getPackageManager().getApplicationInfo(p, 0);
            return emulador(p) || a.category == ApplicationInfo.CATEGORY_GAME || (a.flags & ApplicationInfo.FLAG_IS_GAME) != 0;
        } catch (Exception x) { return false; }
    }

    /** Sem escolha do usuario: suspende so em jogo que nao usa nada do Google. Na duvida, mantem. */
    private static boolean padrao(Context c, String p) {
        try {
            PackageInfo i = c.getPackageManager().getPackageInfo(p, PackageManager.GET_META_DATA | PackageManager.GET_PERMISSIONS);
            ApplicationInfo a = i.applicationInfo;
            if ((a.flags & ApplicationInfo.FLAG_SYSTEM) != 0) return false;
            if (!jogo(c, p)) return false;
            boolean emu = emulador(p);
            if (a.metaData != null)
                for (String k : a.metaData.keySet()) if (k.startsWith("com.google.android.gms.")) return false;
            if (i.requestedPermissions != null)
                for (String k : i.requestedPermissions)
                    if (k.equals("com.android.vending.CHECK_LICENSE") || k.equals("com.google.android.c2dm.permission.RECEIVE")
                            || (!emu && k.equals("com.android.vending.BILLING"))) return false;
            return true;
        } catch (Exception x) { return false; }
    }

    private static SharedPreferences pref(Context c) { return c.getSharedPreferences("perfis", 0); }
    static int modo(Context c, String p) { return pref(c).getInt("modo " + p, 1); }
    static boolean suspende(Context c, String p) {
        if (doGoogle(p)) return false;
        int g = pref(c).getInt("google " + p, -1);
        return g < 0 ? padrao(c, p) : g == 1;
    }

    static void salva(Context c, String p, int modo, boolean suspende) {
        SharedPreferences.Editor e = pref(c).edit().putInt("modo " + p, modo);
        if (suspende != suspende(c, p)) e.putInt("google " + p, suspende ? 1 : 0);
        e.commit();
        publica(c, p);
    }

    static boolean troca(Context c, String p) { return pref(c).getBoolean("troca " + p, false); }
    static boolean analogico(Context c, String p) { return pref(c).getBoolean("analogico " + p, false); }
    static void controle(Context c, String p, boolean troca, boolean analogico) {
        pref(c).edit().putBoolean("troca " + p, troca).putBoolean("analogico " + p, analogico).commit();
        publica(c, p);
    }

    /** Filtro de imagem: 0 nenhum, 1 a 4 como em Filtro; tamanho = pontos da tela por pixel do jogo. */
    static int filtro(Context c, String p) { return pref(c).getInt("filtro " + p, 0); }
    static int tamanho(Context c, String p) { return pref(c).getInt("tamanho " + p, 3); }
    static void poeFiltro(Context c, String p, int filtro, int tamanho) {
        pref(c).edit().putInt("filtro " + p, filtro).putInt("tamanho " + p, tamanho).commit();
        publica(c, p);
    }

    /** Relogio ao fechar a tela: ligado, salvo se files/semrelogio existir (o menu.sh le). */
    static boolean relogio(Context c) { return !new File(c.getFilesDir(), "semrelogio").exists(); }
    /** Desligar o relogio nao pode deixar a tela acesa com a tampa fechada: passa a apagar. */
    static void poeRelogio(Context c, boolean s) { poeTampa(c, s ? 0 : 1); }
    /** Ao fechar a tampa: 0 relogio e depois apaga (sem arquivo), 1 apaga, 2 fica acesa. O menu.sh aplica no Android ("tampa"). */
    static int tampa(Context c) {
        try (java.io.FileInputStream i = new java.io.FileInputStream(new File(c.getFilesDir(), "semrelogio"))) { return i.read() == '2' ? 2 : 1; }
        catch (java.io.IOException x) { return 0; }
    }
    static void poeTampa(Context c, int n) {
        File f = new File(c.getFilesDir(), "semrelogio");
        if (n == 0) f.delete(); else grava(f, String.valueOf(n));
        pede(c, "tampa");
    }
    static void pede(Context c, String t) { grava(new File(c.getFilesDir(), "p" + android.os.SystemClock.elapsedRealtimeNanos()), t); }

    /** Sons do sistema: ligados, salvo se files/semsons existir (o menu.sh tambem le). */
    static boolean sons(Context c) { return !new File(c.getFilesDir(), "semsons").exists(); }
    static void poeSons(Context c, boolean s) { File f = new File(c.getFilesDir(), "semsons"); if (s) f.delete(); else grava(f, "1"); }
    /** Wi-Fi em repouso profundo: desligado, salvo se files/wifisempre existir (o menu.sh le). */
    static boolean wifi(Context c) { return new File(c.getFilesDir(), "wifisempre").exists(); }
    static void poeWifi(Context c, boolean s) {
        File f = new File(c.getFilesDir(), "wifisempre");
        if (s) grava(f, "1"); else f.delete();
    }

    /** Monitor sobre o jogo: 0 desligado, 1 FPS, 2 barra, 3 painel. O menu.sh le files/monitor no boot e a cada pedido;
     *  para ele barra e painel sao o mesmo 2 (completo). Os tres ultimos mostram no canto 0 a 3: cima e baixo, esquerda e direita; sem escolha, embaixo a direita. */
    static int monitor(Context c) {
        try (java.io.FileInputStream i = new java.io.FileInputStream(new File(c.getFilesDir(), "monitor"))) {
            int n = Math.max(0, Math.min(2, i.read() - '0'));
            return n == 2 && pref(c).getBoolean("monitor painel", false) ? 3 : n;
        } catch (Exception x) { return 0; }
    }
    static void poeMonitor(Context c, int n) {
        if (n >= 2) pref(c).edit().putBoolean("monitor painel", n == 3).commit();
        grava(new File(c.getFilesDir(), "monitor"), String.valueOf(Math.min(2, n)));
    }
    static int canto(Context c) { return Math.max(0, Math.min(3, pref(c).getInt("monitor canto", 3))); }
    static void poeCanto(Context c, int n) { pref(c).edit().putInt("monitor canto", n).commit(); }

    static void publica(Context c, String p) {
        File d = new File(c.getFilesDir(), "j");
        d.mkdirs();
        grava(new File(d, p), (suspende(c, p) ? "1 " : "0 ") + MODOS[modo(c, p)] + (troca(c, p) ? " 1" : " 0") + (analogico(c, p) ? " 1" : " 0") + (jogo(c, p) || p.startsWith("app.gb") ? " 1" : " 0") + " " + filtro(c, p) + " " + tamanho(c, p));
    }

    /** Grava ao lado e troca o nome, para quem le nunca ver o arquivo pela metade. */
    static void grava(File f, String texto) {
        File t = new File(f.getParentFile(), "tmp");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write((texto + "\n").getBytes("UTF-8")); }
        catch (Exception x) { Log.w("GBDMenu", x); return; }
        if (!t.renameTo(f)) Log.w("GBDMenu", "nao gravado: " + f);
    }
}
