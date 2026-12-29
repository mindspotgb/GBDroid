// Fala com um RG Rotate ligado ao PC (adb e fastboot) e diz se ele pode receber a imagem. So le; quem grava e Trabalho.cs.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Net.NetworkInformation;
using System.Reflection;
using System.Security.Cryptography;
using System.Linq;
using System.Text;
using System.Text.RegularExpressions;

/// Grave: ja comecou a gravar, entao o aparelho pode nao ligar.
class SemVersao : Falha { public SemVersao() : base(Textos.T("x_semversao")) { } }   // o arquivo nao esta na release
class Falha : Exception { public readonly bool Grave; public Falha(string m, bool grave = false) : base(m) { Grave = grave; } }

class Aparelho {
    const string Modelo = "RG_Rotate", Placa = "ums512_1h10", Firmware = ":12/SP1A.210812.016/24010:";   // impressao da V1.44, mantida pelo GBDroid
    public string Serie; public readonly string Adb, Fastboot; readonly bool servidorNosso;

    public Aparelho() {
        servidorNosso = !IPGlobalProperties.GetIPGlobalProperties().GetActiveTcpListeners().Any(x => x.Port == 5037);
        string d = Extrai(); Adb = Path.Combine(d, "adb.exe"); Fastboot = Path.Combine(d, "fastboot.exe");
    }
    /// adb e fastboot vao dentro do .exe; saem para uma pasta temporaria e sao conferidos a cada uso.
    static string Extrai() {
        string d = Path.Combine(Path.GetTempPath(), "GBDroid-platform-tools"); Directory.CreateDirectory(d); Assembly a = Assembly.GetExecutingAssembly();
        foreach (string n in a.GetManifestResourceNames().Where(x => x.StartsWith("ferramenta."))) {
            byte[] b; using (Stream s = a.GetManifestResourceStream(n)) using (MemoryStream m = new MemoryStream()) { s.CopyTo(m); b = m.ToArray(); }
            string f = Path.Combine(d, n.Substring(11));
            try { if (File.Exists(f) && File.ReadAllBytes(f).SequenceEqual(b)) continue; File.WriteAllBytes(f, b); }
            catch (IOException) { throw new Falha(Textos.T("x_ferramenta", n.Substring(11))); }
            catch (UnauthorizedAccessException) { throw new Falha(Textos.T("x_ferramenta", n.Substring(11))); }
        }
        return d;
    }
    public static ProcessStartInfo Inicio(string exe, string args) {
        return new ProcessStartInfo(exe, args) { UseShellExecute = false, CreateNoWindow = true, RedirectStandardInput = true, RedirectStandardOutput = true, RedirectStandardError = true, StandardOutputEncoding = Encoding.UTF8, StandardErrorEncoding = Encoding.UTF8 };
    }
    static string Roda(string exe, string args, int seg, bool erros) {
        StringBuilder o = new StringBuilder(); object t = new object();
        using (Process p = new Process { StartInfo = Inicio(exe, args) }) {
            p.OutputDataReceived += (s, e) => { if (e.Data != null) lock (t) o.AppendLine(e.Data); };
            p.ErrorDataReceived += (s, e) => { if (erros && e.Data != null) lock (t) o.AppendLine(e.Data); };
            p.Start(); p.StandardInput.Close(); p.BeginOutputReadLine(); p.BeginErrorReadLine();
            if (!p.WaitForExit(seg * 1000)) { try { p.Kill(); } catch (InvalidOperationException) { } return ""; }
            // o servidor do adb herda a saida e a manteria aberta: espera um pouco pelo resto, nunca para sempre
            System.Threading.Thread.Sleep(60); lock (t) return o.ToString();
        }
    }
    public string NoAdb(string args, int seg = 8) { return Serie == null ? "" : Roda(Adb, "-s " + Serie + " " + args, seg, false).Trim(); }
    public string Prop(string n) { return NoAdb("shell getprop " + n); }
    public string NoFastboot(string args, int seg = 60) { return Roda(Fastboot, "-s " + Serie + " " + args, seg, true); }
    public string Var(string n) { foreach (string l in Linhas(NoFastboot("getvar " + n))) if (l.StartsWith(n + ":")) return l.Substring(n.Length + 1).Trim(); return ""; }
    static string[] Linhas(string t) { return t.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries); }
    static bool SerieOk(string s) { return Regex.IsMatch(s, @"^[A-Za-z0-9._:-]+$"); }
    public Dictionary<string, string> Rotates() { return Lista(Roda(Adb, "devices -l", 15, false)); }
    /// Rotates em "adb devices -l": serie e estado. Outros aparelhos sao ignorados sem receber comando nenhum.
    public static Dictionary<string, string> Lista(string txt) {
        Dictionary<string, string> r = new Dictionary<string, string>();
        foreach (string l in Linhas(txt)) {
            string[] c = l.Split(new[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries); if (c.Length < 2 || !SerieOk(c[0])) continue;
            if (c.Contains("model:" + Modelo) || c[1] == "unauthorized" && c[0].StartsWith("ROTATE")) r[c[0]] = c[1];
        }
        return r;
    }
    /// No fastboot o Rotate nao informa o modelo: vale o ja reconhecido ou, sem ele, a serie da Anbernic.
    public bool EmFastboot() {
        List<string> l = Linhas(Roda(Fastboot, "devices", 10, false)).Select(x => x.Split(' ', '\t')[0]).ToList();
        if (Serie != null) return l.Contains(Serie);
        l = l.Where(x => Regex.IsMatch(x, @"^ROTATE\d+$")).ToList(); if (l.Count > 1) throw new Falha(Textos.T("x_varios"));
        if (l.Count == 1) Serie = l[0]; return l.Count == 1;
    }
    /// Motivo para nao instalar, ou nulo.
    public static string Recusa(Func<string, string> prop) {
        if (prop("ro.product.board") != Placa) return Textos.T("x_sumiu");
        if (!prop("ro.build.fingerprint").Contains(Firmware)) { string v = prop("ro.build.display.id"); return Textos.T("x_versao", v == "" ? "?" : v); }
        if (prop("ro.boot.slot_suffix") != "_b" && prop("ro.gbdroid.version") == "") return Textos.T("x_slot");   // o desbloqueio e a primeira instalacao sao do lado B; a atualizacao troca de lado
        return prop("ro.boot.vbmeta.device_state") != "unlocked" ? Textos.T("x_trancado") : null;
    }
    /// O Windows traz o driver do adb, mas nao o do fastboot: aparelho visto na USB, sem driver que funcione.
    public static bool FaltaDriver() {
        try { using (System.Management.ManagementObjectSearcher q = new System.Management.ManagementObjectSearcher("SELECT ConfigManagerErrorCode FROM Win32_PnPEntity WHERE DeviceID LIKE 'USB\\\\VID_18D1&PID_4EE0%'")) return q.Get().Cast<System.Management.ManagementObject>().Any(x => Convert.ToInt32(x["ConfigManagerErrorCode"]) != 0); }
        catch (System.Management.ManagementException) { return false; }
    }
    /// Rotate ligado e visto na USB (MTP, com ou sem adb). Serve para saber que a depuracao esta desligada.
    public static bool NaUsb() {
        try { using (System.Management.ManagementObjectSearcher q = new System.Management.ManagementObjectSearcher("SELECT DeviceID FROM Win32_PnPEntity WHERE DeviceID LIKE 'USB\\\\VID_1782&PID_40%'")) return q.Get().Cast<System.Management.ManagementObject>().Any(x => Regex.IsMatch((string)x["DeviceID"], @"PID_40\w\w\\ROTATE\d+$")); }
        catch (System.Management.ManagementException) { return false; }
    }
    public void Fecha() { if (servidorNosso) Roda(Adb, "kill-server", 5, false); }
}
