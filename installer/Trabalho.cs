// Conferencia e gravacao. Roda fora da janela e so fala com ela por mensagens: { tipo, valor... }.
using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;

class Trabalho {
    public readonly ConcurrentQueue<object[]> Fila = new ConcurrentQueue<object[]>();
    public volatile bool Gravou; public readonly string Imagem, Versao = "GBDroid", Emergencia; readonly Dictionary<string, object> pacote; Aparelho a; long total;
    List<KeyValuePair<string, FileInfo>> plano;
    [DllImport("kernel32.dll")] static extern uint SetThreadExecutionState(uint f);

    public Trabalho() {
        string b = AppDomain.CurrentDomain.BaseDirectory; Imagem = Path.Combine(b, "imagem"); if (!Directory.Exists(Imagem) && !Grava(b)) Imagem = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "GBDroid", "imagem");
        using (StreamReader r = new StreamReader(System.Reflection.Assembly.GetExecutingAssembly().GetManifestResourceStream("pacote"))) pacote = new JavaScriptSerializer().Deserialize<Dictionary<string, object>>(r.ReadToEnd());
        Versao = "GBDroid " + pacote["versao"]; ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12;
        string raiz = Path.GetFullPath(Path.Combine(b, "..", "..", "..")), e = Path.Combine(raiz, "src", "imagem", "emergencia.py");   // so no PC que guarda a copia do aparelho
        if (File.Exists(e) && File.Exists(Path.Combine(raiz, "recuperacao", "volta-20261222", "manifesto.json"))) Emergencia = e;
    }
    void Diz(params object[] m) { Fila.Enqueue(m); }
    static string T(string k, params object[] v) { return Textos.T(k, v); }

    static bool Grava(string pasta) { try { using (File.Create(Path.Combine(pasta, Path.GetRandomFileName()), 1, FileOptions.DeleteOnClose)) return true; } catch (UnauthorizedAccessException) { return false; } catch (IOException) { return false; } }
    class Peca { public string Particao, Nome, Sha, Hash, MetaHash; public long Bytes, MetaBytes; public FileInfo Arq; }   // Hash e Meta*: so no pacote de atualizacao
    static long Tam(string f, long max) { FileInfo i = new FileInfo(f); return i.Exists ? Math.Min(i.Length, max) : 0; }
    IEnumerable<Dictionary<string, object>> Lista(string n) { return pacote.ContainsKey(n) ? ((System.Collections.ArrayList)pacote[n]).Cast<Dictionary<string, object>>() : new Dictionary<string, object>[0]; }
    Peca Le(Dictionary<string, object> x) { return new Peca { Nome = (string)x["arquivo"], Bytes = Convert.ToInt64(x["bytes"]), Sha = (string)x["sha256"], Arq = new FileInfo(Path.Combine(Imagem, (string)x["arquivo"])) }; }
    /// O que gravar, na ordem; a lista vai dentro do .exe.
    List<Peca> Pecas() { return Lista("gravar").Select(x => { Peca p = Le(x); p.Particao = (string)x["particao"]; return p; }).ToList(); }
    /// O pacote para a versao que esta no Rotate: so o que mudou desde ela ou, sem isso, o completo. Nulo: ele ainda nao se atualiza sozinho.
    Peca Pacote() {
        if (!temOta) return null; List<Dictionary<string, object>> l = Lista("ota").ToList(); Dictionary<string, object> x = l.FirstOrDefault(d => (string)d["de"] == instalada) ?? l.FirstOrDefault(d => (string)d["de"] == ""); if (x == null) return null;
        Peca p = Le(x); p.Hash = (string)x["hash"]; p.MetaHash = (string)x["meta_hash"]; p.MetaBytes = Convert.ToInt64(x["meta_bytes"]); return p;
    }
    static bool Confere(string f, string certo, Action<long> anda = null) {
        using (FileStream s = new FileStream(f, FileMode.Open, FileAccess.Read, FileShare.Read, 1 << 20, FileOptions.SequentialScan)) using (SHA256 h = new SHA256Cng()) {
            byte[] b = new byte[4 << 20]; long lido = 0; DateTime ult = DateTime.MinValue;
            for (int n; (n = s.Read(b, 0, b.Length)) > 0; ) { h.TransformBlock(b, 0, n, null, 0); lido += n; if (anda != null && (DateTime.Now - ult).TotalMilliseconds > 200) { ult = DateTime.Now; anda(lido); } }
            h.TransformFinalBlock(b, 0, 0); return BitConverter.ToString(h.Hash).Replace("-", "").ToLowerInvariant() == certo;
        }
    }
    static bool Vale(Peca p) { p.Arq.Refresh(); return p.Arq.Exists && p.Arq.Length == p.Bytes && Confere(p.Arq.FullName, p.Sha); }
    static long Parte(Peca p) { return Tam(p.Arq.FullName + ".parte", p.Bytes); }
    List<Peca> faltam = new List<Peca>(); string instalada = ""; bool temOta, nova; Peca ota;   // instalada: versao do GBDroid no Rotate, vazia sem ele, nula se ele ja esta no fastboot
    public bool Nova { get { return nova; } } public bool Leve { get { return ota != null; } }
    public void BaixaTudo() {
        SetThreadExecutionState(0x80000001); Diz("baixando"); Directory.CreateDirectory(Imagem);
        long tudo = faltam.Sum(p => p.Bytes), ja = 0, inicio = faltam.Sum(p => Parte(p)); Espaco(tudo - inicio + (ota == null ? Pecas().Sum(p => p.Bytes) : 0));   // e o lugar das imagens depois de abertas
        string origem = Programa.Valor("--origem"); if (origem == null || !origem.StartsWith("http://127.0.0.1:")) origem = Baixa.Origem + pacote["versao"];   // outra origem, so deste PC, para testes
        Diz("anda", inicio, tudo, inicio);
        foreach (Peca p in faltam) {
            DateTime ult = DateTime.MinValue; long antes = ja;
            Baixa.Arquivo(origem + "/" + p.Nome, p.Arq, p.Bytes, n => { if ((DateTime.Now - ult).TotalMilliseconds > 200) { ult = DateTime.Now; Diz("anda", antes + n, tudo, inicio); } });
            string parte = p.Arq.FullName + ".parte"; Diz("anda", ja + p.Bytes, tudo, inicio); bool grande = p.Bytes > 200 << 20; if (grande) Diz("titulo", "conferindo"); bool certo = Confere(parte, p.Sha); if (grande) Diz("titulo", "baixando"); if (!certo) { File.Delete(parte); throw new Falha(T("x_arquivo", p.Nome)); }
            if (p.Arq.Exists) p.Arq.Delete(); File.Move(parte, p.Arq.FullName); ja += p.Bytes; Diz("anda", ja, tudo, inicio);
        }
        Segue();
    }
    public void PoeDriver(string zip) { Diz("instdriver"); if (!Driver.Instala(zip)) throw new Falha(Textos.T("x_instdriver")); Segue(); }
    /// Acha o Rotate, ve o que ha nele e pergunta o que fazer.
    public void Prepara() {
        if (a == null) a = new Aparelho(); instalada = null; temOta = nova = false; ota = null;
        Diz("passo", 0); int dica = desbloqueou ? 4 : 0, semAdb = 0; if (dica == 4) Diz("depura", "desb_ok", "desb_ok_d"); Stopwatch t = Stopwatch.StartNew();   // dica: 0 procura, 1 falta autorizar, 2 na USB sem depuracao, 3 nem na USB, 4 acabou de desbloquear
        while (true) {
            if (t.Elapsed.TotalMinutes > (desbloqueou ? 30 : 10)) throw new Falha(T("x_sumiu"));
            Dictionary<string, string> l = a.Rotates(); if (l.Count > 1) throw new Falha(T("x_varios"));
            string bom = l.Where(x => x.Value == "device").Select(x => x.Key).FirstOrDefault();
            if (bom != null) {
                a.Serie = bom;
                if (a.Prop("sys.boot_completed") == "1") {
                    string m = Aparelho.Recusa(a.Prop); bool trancado = m == T("x_trancado"); if (m != null && !trancado) throw new Falha(m);
                    Match n = Regex.Match(a.NoAdb("shell dumpsys battery"), @"level: (\d+)"); if (n.Success && int.Parse(n.Groups[1].Value) < 40) throw new Falha(T("x_bateria", n.Groups[1].Value));
                    if (trancado && desbloqueou) { Desbloqueando = true; throw new Falha(T("x_aindatrancado")); } if (trancado) { Diz("desbloquear"); return; }
                    desbloqueou = false; string e = a.Prop("debug.gbdroid.ota").Split(' ')[0]; if (Regex.IsMatch(e, "^(prepara|baixa|espera|confere|pronto|junta)$")) throw new Falha(T(e == "pronto" ? "x_reinicie" : "x_andamento"));   // uma atualizacao em curso usa os dois lados do sistema
                    instalada = a.Prop("ro.gbdroid.version"); temOta = a.Prop("ro.gbdroid.ota") == "1"; break;
                }
            } else if (a.EmFastboot()) break;
            semAdb = l.Count == 0 ? semAdb + 1 : 0;   // o adb demora um pouco a ver o aparelho: so avisa depois de 4 vezes seguidas
            int ve = l.ContainsValue("unauthorized") ? 1 : desbloqueou ? 4 : semAdb >= 4 ? (Aparelho.NaUsb() ? 2 : 3) : semAdb > 0 ? dica : 0;
            if (ve != dica) { if (dica < 2 || ve < 2) t.Restart(); dica = ve; if (dica == 4) Diz("depura", "desb_ok", "desb_ok_d"); else if (dica >= 2) Diz("depura", dica == 2 ? "depura" : "procura", dica == 2 ? "depura_d" : "depura_x"); else { Diz("passo", 0); Diz("dica", T(dica == 1 ? "autoriza" : "procura_d")); } }
            Thread.Sleep(1000);
        }
        Pergunta();
    }
    /// O que faz sentido para o que esta no Rotate: atualizar so de uma versao anterior; sem o GBDroid, so instalar.
    void Pergunta() {
        string v = (string)pacote["versao"]; int c = string.IsNullOrEmpty(instalada) ? 0 : Compara(instalada, v);
        Diz("escolha", instalada == null ? T("e_fast") : instalada == "" ? T("e_nada", v) : T(c < 0 ? "e_antes" : c == 0 ? "e_igual" : "e_depois", instalada, v), instalada == null || instalada != "" && c < 0, instalada != "");
    }
    internal static int Compara(string a, string b) { Version x, y; return Version.TryParse(a, out x) && Version.TryParse(b, out y) ? x.CompareTo(y) : -1; }
    /// So para --prova, que nunca grava: um Rotate de mentira.
    public void Finge(string v, bool sabe) { instalada = v; temOta = sabe; Pergunta(); }
    /// Depois da escolha: baixa o que falta e pede a confirmacao final.
    public void Escolhe(bool zerado) { nova = zerado; ota = nova ? null : Pacote(); Segue(); }
    void Segue() {
        Diz("passo", 1); List<Peca> l = ota != null ? new List<Peca> { ota } : Pecas();
        if (ota == null && !Driver.Tem()) { Diz("driver"); return; }   // so o fastboot precisa dele
        faltam = l.Where(p => !Vale(p)).ToList();
        if (ota == null && faltam.Count > 0) { Peca z = Le((Dictionary<string, object>)pacote["junto"]); if (Vale(z)) { Abre(z, faltam); faltam.Clear(); } else faltam = new List<Peca> { z }; }   // as imagens vem num arquivo so
        if (faltam.Count > 0) { Diz("baixar", Baixa.Tamanho(faltam.Sum(p => p.Bytes - Parte(p)))); return; }
        plano = l.Select(p => new KeyValuePair<string, FileInfo>(p.Particao, p.Arq)).ToList(); total = plano.Sum(x => x.Value.Length); Diz("pronto", nova ? "pronto_nova" : ota != null ? "pronto_ota" : "pronto_d", nova ? "b_apagar" : instalada == "" ? "b_instalar" : "b_atualizar");
    }
    /// Tira do arquivo unico as imagens da lista; cada uma so vale depois de conferida. No fim ele sai: ja nao serve.
    void Abre(Peca z, List<Peca> l) {
        long tudo = l.Sum(p => p.Bytes), ja = 0; Diz("baixando"); Diz("titulo", "abrindo"); Diz("anda", 0L, tudo, 0L); DateTime ult = DateTime.MinValue; Espaco(tudo);
        using (System.IO.Compression.ZipArchive q = System.IO.Compression.ZipFile.OpenRead(z.Arq.FullName)) foreach (Peca p in l) {
            string novo = p.Arq.FullName + ".novo"; System.IO.Compression.ZipArchiveEntry e = q.GetEntry(p.Nome); if (e == null || e.Length != p.Bytes) throw new Falha(T("x_arquivo", p.Nome));
            try {
                using (Stream s = e.Open()) using (FileStream o = new FileStream(novo, FileMode.Create, FileAccess.Write, FileShare.None, 1 << 20)) { byte[] b = new byte[1 << 20]; for (int n; (n = s.Read(b, 0, b.Length)) > 0; ) { o.Write(b, 0, n); ja += n; if ((DateTime.Now - ult).TotalMilliseconds > 200) { ult = DateTime.Now; Diz("anda", ja, tudo, 0L); } } }
                if (!Confere(novo, p.Sha)) throw new Falha(T("x_arquivo", p.Nome)); if (p.Arq.Exists) p.Arq.Delete(); File.Move(novo, p.Arq.FullName); p.Arq.Refresh();
            } finally { File.Delete(novo); }
        }
        z.Arq.Delete(); Diz("passo", 1);
    }
    void Espaco(long precisa) { long livre = new DriveInfo(Path.GetPathRoot(Path.GetFullPath(Imagem))).AvailableFreeSpace; precisa += 200L << 20; if (livre < precisa) throw new Falha(T("x_espaco", Baixa.Tamanho(precisa - livre))); }
    /// O Android grava no lado que nao esta em uso: o Rotate continua funcionando, e se a versao nova nao ligar, a atual volta.
    void Atualiza() {
        SetThreadExecutionState(0x80000001); Diz("passo", 2); Diz("relogio"); string v = (string)pacote["versao"];
        using (Servidor s = new Servidor(ota.Arq.FullName)) {
            string porta = "tcp:" + s.Porta, pedido = v + " http://127.0.0.1:" + s.Porta + "/" + ota.Nome + " " + ota.Bytes + " " + ota.MetaHash + " " + ota.MetaBytes + " " + ota.Hash;
            a.NoAdb("reverse " + porta + " " + porta); a.NoAdb("shell \"am broadcast -n gbdroid.menu/.Aviso --es ota '" + pedido + "'\"", 20); bool comecou = false; int k = 2; Stopwatch t = Stopwatch.StartNew(), sumiu = null;
            while (true) {
                Thread.Sleep(1000); string[] e = (a.Prop("debug.gbdroid.ota") + "   ").Split(' ');
                if (!a.Rotates().ContainsKey(a.Serie)) { if (sumiu == null) sumiu = Stopwatch.StartNew(); if (sumiu.Elapsed.TotalMinutes > 5) throw new Falha(T("x_sumiu")); continue; }
                if (sumiu != null) { sumiu = null; a.NoAdb("reverse " + porta + " " + porta); }   // o cabo saiu e voltou
                bool minha = e[2] == v; if (minha && Regex.IsMatch(e[0], "^(prepara|baixa|espera|confere)$")) comecou = true;
                if (!comecou && t.Elapsed.TotalSeconds > 40) throw new Falha(T("x_ota", "0"));
                if (e[0] == "pronto" && minha) break; if (comecou && e[0] == "erro") throw new Falha(T("x_ota", e[3])); if (comecou && e[0] == "nada") throw new Falha(T("x_ota", "-"));
                int p; if (comecou && int.TryParse(e[1], out p)) Diz("barra", p / 100.0); if (e[0] == "confere" && k == 2) { k = 3; Diz("passo", 3); }
            }
            a.NoAdb("reverse --remove " + porta);
        }
        a.NoAdb("reboot"); Liga(v, false); try { ota.Arq.Delete(); } catch (IOException) { }
        Diz("fim", Versao, "solte");
    }
    /// Espera o Android abrir com a versao certa.
    void Liga(string v, bool grave) {
        Diz("passo", 4); Thread.Sleep(8000); Stopwatch t = Stopwatch.StartNew();
        while (t.Elapsed.TotalMinutes < 5) { if (a.Prop("sys.boot_completed") == "1") { string q = a.Prop("ro.gbdroid.version"); if (q == v) return; if (q != "") throw new Falha(T("x_desfeita", q)); } Thread.Sleep(2000); }
        throw new Falha(T("x_naoligou"), grave);
    }
    /// Nova instalacao: com o sistema novo ligado, o proprio Android apaga os dados e reinicia limpo.
    void Zera(string v) {
        Thread.Sleep(5000); a.NoAdb("shell am broadcast -n gbdroid.menu/.Aviso --es zera " + v, 20); Stopwatch t = Stopwatch.StartNew();
        while (a.Rotates().ContainsKey(a.Serie)) { if (t.Elapsed.TotalSeconds > 60) throw new Falha(T("x_zera")); Thread.Sleep(1000); }
    }
    void Espera(bool volta) { Stopwatch t = Stopwatch.StartNew(); while (!a.EmFastboot()) { if (t.Elapsed.TotalSeconds > 45) throw new Falha(T(Aparelho.FaltaDriver() ? "x_driver" : volta ? "x_voltou" : "x_entrou")); Thread.Sleep(1000); } }
    /// Acompanha a saida do fastboot; super vai em partes ("sparse i/n").
    void Grava(string part, FileInfo f, long feito) {
        List<string> saida = new List<string>(); double i = 0; int n = 0; object t = new object();
        DataReceivedEventHandler le = (s, e) => {
            if (e.Data == null) return;
            lock (t) {
                saida.Add(e.Data); Match m = Regex.Match(e.Data, @"Sending sparse '\S+' (\d+)/(\d+)");
                if (m.Success) { i = int.Parse(m.Groups[1].Value) - 1; n = int.Parse(m.Groups[2].Value); } else if (e.Data.StartsWith("Writing") && n > 0) i += .5;
                if (n > 0) Diz("barra", (feito + f.Length * Math.Min(1, i / n)) / total);
            }
        };
        using (Process p = new Process { StartInfo = Aparelho.Inicio(a.Fastboot, "-s " + a.Serie + " flash " + part + " \"" + f.FullName + "\"") }) {
            p.OutputDataReceived += le; p.ErrorDataReceived += le; p.Start(); p.StandardInput.Close(); p.BeginOutputReadLine(); p.BeginErrorReadLine();
            bool fim = p.WaitForExit(part == "super" ? 900000 : 60000); if (!fim) try { p.Kill(); } catch (InvalidOperationException) { }   // recusa de assinatura trava o bootloader
            p.WaitForExit();
            if (!fim || p.ExitCode != 0) { string q; lock (t) q = string.Join("\n", saida); throw new Falha(T("x_recusou", part) + "\n" + q.Substring(Math.Max(0, q.Length - 200)).Trim(), true); }
        }
        Diz("barra", (double)(feito + f.Length) / total);
    }
    public void Instala() {
        if (ota != null) { Atualiza(); return; }
        SetThreadExecutionState(0x80000001);   // o PC nao suspende durante a gravacao
        Diz("passo", 1); if (!a.EmFastboot()) { a.NoAdb("reboot bootloader"); Espera(false); }
        if (a.Var("current-slot") != "b") {   // as imagens sao do lado B; nada foi gravado ainda
            a.NoFastboot("set_active b"); if (a.Var("current-slot") != "b") { a.NoFastboot("set_active a"); throw new Falha(T("x_slot")); }
        }
        Diz("passo", 2); Diz("relogio"); long feito = 0; Gravou = true;
        foreach (KeyValuePair<string, FileInfo> x in plano) {
            if (x.Key.Contains("vbmeta") || x.Key == "boot_b") Diz("passo", 3);
            Grava(x.Key, x.Value, feito); feito += x.Value.Length;
            if (x.Key == "fbootlogo") { a.NoFastboot("reboot-bootloader"); Thread.Sleep(6000); Espera(true); }   // volta ao fastboot ja com a tela nova
        }
        string v = (string)pacote["versao"]; a.NoFastboot("reboot"); Liga(v, true); Gravou = false; if (nova) Zera(v);
        Diz("fim", Versao, nova ? "solte_nova" : "solte");
    }
    /// Emergencia (FDL), so neste PC: volta ao conjunto guardado em recuperacao.
    public void Restaura() {
        string ult = "";
        using (Process p = new Process { StartInfo = Aparelho.Inicio("py", "-u \"" + Emergencia + "\" volta --confirmo") }) {
            p.ErrorDataReceived += (s, e) => { if (!string.IsNullOrWhiteSpace(e.Data)) ult = e.Data.Trim(); }; p.Start(); p.StandardInput.Close(); p.BeginErrorReadLine();
            for (string l; (l = p.StandardOutput.ReadLine()) != null; ) {
                if (l.Trim() != "") ult = l.Trim(); Match m = Regex.Match(l, @"super (\d+)%");
                if (l.Contains("BOOTROM")) { Diz("texto", T("r_achou"), T("r_achou_d")); Diz("relogio"); }
                if (m.Success) Diz("barra", int.Parse(m.Groups[1].Value) / 100.0 * .7);
                if (l.Contains("gravado super")) Diz("barra", .7);
                if (l.Contains("gravado vbmeta_product_b") || l.Contains("gravado boot_b")) { Diz("barra", .72); Diz("texto", T("r_conf"), T("r_conf_d")); }
            }
            p.WaitForExit(); if (p.ExitCode != 0) throw new Falha(T("x_restaura", ult.Substring(Math.Max(0, ult.Length - 160))), true);
        }
        Diz("fim", T("r_fim"), "solte");
    }

    const int SPL = 4194304, UBOOT = 3145728;
    static bool Igual(byte[] a, byte[] b) { if (a.Length != b.Length) return false; for (int i = 0; i < a.Length; i++) if (a[i] != b[i]) return false; return true; }

    /// Desbloqueio (aparelho de fabrica). Baixa so o FDL1/FDL2 (~1 MB) do stock oficial; le o SPL e o
    /// U-Boot DO PROPRIO APARELHO, aplica os patches e grava de volta. Nenhum binario de terceiros viaja.
    const string FDL1_SHA = "367f85f177e17b5568677f18da047e6f9bf320804591dd5e5ab32f9bee03ec43", FDL2_SHA = "8ee9dde679aeb0e6b3cf065bcc790364aa6b2b53535124716c56a0bef777ce7c";
    const string SPL_PRONTO = "8228762b753083f190e73a3e02f02f2ce2d4e3aa7a5ae434863702c1b9d01ad0", UBOOT_PRONTO = "011e3a6e3f88ba9d087b16a8cb378a8203b03858544f75e7effda2e806974a49";
    public volatile bool Desbloqueando; bool desbloqueou;
    public void Desbloqueia() {
        SetThreadExecutionState(0x80000001); Desbloqueando = true; Gravou = false; desbloqueou = false;
        const long MB = 2155432; Diz("baixando"); Diz("anda", 0L, MB, 0L);
        byte[] cab = Baixa.Trecho(Baixa.DrivePac, 0, 1200000 - 1); Diz("anda", 1200000L, MB, 0L); List<Pac.Item> itens = Pac.Tabela(cab);
        Pac.Item i1 = Pac.Acha(itens, "FDL"), i2 = Pac.Acha(itens, "FDL2"); if (i1 == null || i2 == null) throw new Falha(T("x_pac"));
        byte[] fdl1 = Baixa.Trecho(Baixa.DrivePac, i1.Offset, i1.Offset + i1.Bytes - 1);
        byte[] fdl2 = Baixa.Trecho(Baixa.DrivePac, i2.Offset, i2.Offset + i2.Bytes - 1); Diz("anda", MB, MB, 0L);
        if (Desbloqueio.Sha(fdl1) != FDL1_SHA || Desbloqueio.Sha(fdl2) != FDL2_SHA) throw new Falha(T("x_pac"));
        PreparaFdl();                                 // mostra o passo a passo e espera o aparelho em FDL
        using (FdlCom usb = new FdlCom(600000)) {
            Fdl f = new Fdl(usb); Diz("relogio"); Diz("texto", T("desb_grava"), T("r_achou_d")); Diz("barra", .05);
            f.Ola(); f.Carrega(0x5500, fdl1); f.Modo(false); f.Ola(); f.Carrega(0x9EFFFE00, fdl2); Diz("barra", .1);
            TrocaBootloader(f, Path.Combine(Imagem, "original"), () => Gravou = true, x => Diz("barra", x)); f.Reinicia();
        }
        Diz("barra", 1); Gravou = false; Desbloqueando = false; desbloqueou = true; Prepara();   // continua: espera o Android ligar zerado e segue para a instalacao
    }
    /// Driver primeiro (so baixa se faltar), depois as instrucoes: o aparelho so deve ser ligado com tudo pronto.
    void PreparaFdl() { if (!Driver.TemFdl()) { Diz("instdriver"); Driver.PoeDriverFdl(); } Diz("fdl"); }
    /// Le, guarda uma copia do original, corrige e grava. Pode ser repetido: o que ja estiver pronto fica como esta.
    internal static void TrocaBootloader(Fdl f, string copia, Action vaiGravar, Action<double> anda) {
        byte[] s0 = f.Le("splloader", SPL); anda(.3); byte[] u0 = f.Le("uboot_b", UBOOT); anda(.45);
        bool sOk = Desbloqueio.Sha(s0) == SPL_PRONTO, uOk = Desbloqueio.Sha(u0) == UBOOT_PRONTO;
        bool sFab = false, uFab = false;   // veio inteiro de fabrica: vale guardar a copia. Outro firmware: para aqui, sem gravar
        byte[] spl = sOk ? s0 : Corrige(s0, x => Desbloqueio.Spl(x), SPL_PRONTO, copia, "splloader-", () => f.Le("splloader_bak", SPL), null, out sFab);
        byte[] ub = uOk ? u0 : Corrige(u0, x => Desbloqueio.Uboot(x), UBOOT_PRONTO, copia, "uboot_b-", null, () => Desbloqueio.Uboot(u0, true), out uFab);
        Directory.CreateDirectory(copia);
        if (sFab) File.WriteAllBytes(Path.Combine(copia, "splloader-" + Desbloqueio.Sha(s0).Substring(0, 8) + ".img"), s0);
        if (uFab) File.WriteAllBytes(Path.Combine(copia, "uboot_b-" + Desbloqueio.Sha(u0).Substring(0, 8) + ".img"), u0);
        vaiGravar(); try { GravaDesbloqueio(f, spl, ub, anda); } catch (Falha x) { throw new Falha(T("x_desbloqueio", x.Message), true); }
    }

    /// O que veio do aparelho, corrigido. Se nao servir, so ha saida quando foi uma gravacao nossa que parou no meio: parte entao da outra
    /// fonte ou da copia guardada na primeira vez, e o resultado tem de ser exatamente o ja provado. Outro firmware continua recusado.
    static byte[] Corrige(byte[] lido, Func<byte[], byte[]> corrige, string pronto, string copia, string nome, Func<byte[]> outra, Func<byte[]> termina, out bool fabrica) {
        fabrica = true; try { return corrige(lido); } catch (Falha x) {
            fabrica = false; if (termina != null) try { byte[] d = termina(); if (Desbloqueio.Sha(d) == pronto) return d; } catch (Falha) { }   // so faltava o resto dos trechos
            List<Func<byte[]>> l = new List<Func<byte[]>>(); if (outra != null) l.Add(outra);
            if (Directory.Exists(copia)) foreach (string q in Directory.GetFiles(copia, nome + "*.img")) { string g = q; l.Add(() => File.ReadAllBytes(g)); }
            foreach (Func<byte[]> t in l) try { byte[] o = t(), d = corrige(o); if (Desbloqueio.Sha(d) == pronto && Cortado(lido, o, d)) return d; } catch (Falha) { }
            throw x;
        }
    }
    /// Cada pedaco gravado (4096 bytes) e o de fabrica, o novo, ou esta apagado.
    static bool Cortado(byte[] lido, byte[] fabrica, byte[] novo) {
        if (lido.Length != fabrica.Length || lido.Length != novo.Length) return false;
        for (int p = 0; p < lido.Length; p += 4096) {
            bool a = true, b = true, c = lido[p] == 0 || lido[p] == 255; for (int i = p; i < Math.Min(p + 4096, lido.Length); i++) { a &= lido[i] == fabrica[i]; b &= lido[i] == novo[i]; c &= lido[i] == lido[p]; }
            if (!a && !b && !c) return false;
        }
        return true;
    }

    /// Cada peca e lida de volta antes da seguinte; se nao bater, grava mais uma vez. O U-Boot so muda com os dois SPL certos.
    internal static void GravaDesbloqueio(Fdl f, byte[] spl, byte[] ub, Action<double> anda) {
        string[] n = { "splloader", "splloader_bak", "uboot_b" }; byte[][] d = { spl, spl, ub };
        for (int i = 0; i < n.Length; i++) {
            f.Grava(n[i], d[i]); if (!Igual(f.Le(n[i], d[i].Length), d[i])) { f.Grava(n[i], d[i]); if (!Igual(f.Le(n[i], d[i].Length), d[i])) throw new Falha(T("x_recusou", n[i])); }
            anda(.45 + .5 * (i + 1) / n.Length);
        }
    }

    /// Volta ao Android original. Baixa o .pac stock inteiro, confere e regrava as particoes pelo FDL.
    const long PAC_BYTES = 6674491170L; const string PAC_SHA = "e86c9fc1ee76b884a9ce2a9c7d14624cd1ac2e2af241b3f2b6e35a705ff75382";   // V1.44 oficial
    public void VoltaStock() {
        SetThreadExecutionState(0x80000001); Gravou = Desbloqueando = false; Directory.CreateDirectory(Imagem);
        FileInfo pac = new FileInfo(Path.Combine(Imagem, "stock.pac")); string parte = pac.FullName + ".parte";
        Diz("baixando"); Action<long> confere = n => Diz("anda", n, PAC_BYTES, 0L); bool cheio = pac.Exists && pac.Length == PAC_BYTES; if (cheio) Diz("titulo", "conferindo");
        if (!(cheio && Confere(pac.FullName, PAC_SHA, confere))) {   // ja baixado e certo: nao baixa de novo
            if (pac.Exists) pac.Delete(); long tem = File.Exists(parte) ? new FileInfo(parte).Length : 0;
            long livre = new DriveInfo(Path.GetPathRoot(Path.GetFullPath(Imagem))).AvailableFreeSpace, precisa = PAC_BYTES - Math.Min(tem, PAC_BYTES) + (200L << 20); if (livre < precisa) throw new Falha(T("x_espaco", Baixa.Tamanho(precisa - livre)));
            Diz("baixando"); Diz("anda", tem, PAC_BYTES, tem); DateTime ult = DateTime.MinValue;
            Baixa.Arquivo(Baixa.DrivePac, pac, PAC_BYTES, n => { if ((DateTime.Now - ult).TotalMilliseconds > 200) { ult = DateTime.Now; Diz("anda", n, PAC_BYTES, tem); } });
            Diz("baixando"); Diz("titulo", "conferindo"); if (!Confere(parte, PAC_SHA, confere)) { File.Delete(parte); throw new Falha(T("x_pac")); }
            File.Move(parte, pac.FullName);
        }
        List<Pac.Item> itens = Pac.Ler(pac.FullName); foreach (string[] par in STOCK) if (Pac.Acha(itens, par[0]) == null) throw new Falha(T("x_pac"));
        byte[] fdl1 = Pac.Bytes(pac.FullName, Pac.Acha(itens, "FDL")), fdl2 = Pac.Bytes(pac.FullName, Pac.Acha(itens, "FDL2"));
        PreparaFdl();
        using (FdlCom usb = new FdlCom(600000)) {
            Fdl f = new Fdl(usb); f.Ola(); f.Carrega(0x5500, fdl1); f.Modo(false); f.Ola(); f.Carrega(0x9EFFFE00, fdl2);
            Diz("relogio"); Diz("texto", T("stock_grava"), T("r_achou_d")); Gravou = true;
            try { GravaStock(f, pac.FullName, itens, x => Diz("barra", x)); }
            catch (Falha x) { throw new Falha(x.Message, true); }   // no meio da gravacao: o aparelho pode nao ligar
        }
        Diz("barra", 1); Diz("fim", T("stock"), "solte");
    }
    /// Grava e confere o conjunto do stock; por ultimo pede ao recovery para apagar os dados e reinicia.
    internal static void GravaStock(Fdl f, string pac, List<Pac.Item> itens, Action<double> anda) {
        long soma = STOCK.Sum(p => Pac.Acha(itens, p[0]).Bytes), escrito = 0; DateTime ult = DateTime.MinValue;
        using (FileStream fs = new FileStream(pac, FileMode.Open, FileAccess.Read, FileShare.Read)) {
            foreach (string[] par in STOCK) {
                Pac.Item it = Pac.Acha(itens, par[0]); long antes = escrito;
                f.GravaFluxo(par[1], it.Bytes, Pac.Blocos(fs, it), n => { if ((DateTime.Now - ult).TotalMilliseconds > 200) { ult = DateTime.Now; anda(.97 * (antes + n) / soma); } }); escrito += it.Bytes;
            }
            foreach (string[] par in STOCK) {   // leitura de volta; das grandes so o primeiro MB, que a leitura por aqui e lenta
                Pac.Item it = Pac.Acha(itens, par[0]); int n = (int)Math.Min(it.Bytes, 1 << 20); byte[] certo = new byte[n]; int lido = 0; fs.Seek(it.Offset, SeekOrigin.Begin);
                while (lido < n) { int k = fs.Read(certo, lido, n - lido); if (k <= 0) throw new Falha(T("x_pac")); lido += k; }
                if (!Igual(f.Le(par[1], n), certo)) throw new Falha(T("x_recusou", par[1]));
            }
        }
        byte[] misc = PedeLimpeza(Pac.Bytes(pac, Pac.Acha(itens, "misc"))); f.Grava("misc", misc);
        if (!Igual(f.Le("misc", misc.Length), misc)) throw new Falha(T("x_recusou", "misc"));
        anda(1); f.Reinicia();
    }
    /// misc do stock (ja aponta para o slot B) com o pedido padrao do Android para o recovery apagar /data.
    internal static byte[] PedeLimpeza(byte[] misc) {
        byte[] c = System.Text.Encoding.ASCII.GetBytes("boot-recovery"), r = System.Text.Encoding.ASCII.GetBytes("recovery\n--wipe_data\n");
        Array.Clear(misc, 0, 832); Array.Copy(c, 0, misc, 0, c.Length); Array.Copy(r, 0, misc, 64, r.Length); return misc;   // bootloader_message: comando em 0, recovery em 64
    }
    // id no .pac -> nome da particao no aparelho
    static readonly string[][] STOCK = {   // aparelho A/B no slot B: entradas _B do .pac -> particoes _b; super e as telas sao unicas
        new[]{"Super","super"}, new[]{"VBMETA_B","vbmeta_b"}, new[]{"VBMETA_SYSTEM_B","vbmeta_system_b"}, new[]{"VBMETA_VENDOR_B","vbmeta_vendor_b"},
        new[]{"VBMETA_PRODUCT_B","vbmeta_product_b"}, new[]{"VBMETA_SYSTEM_EXT_B","vbmeta_system_ext_b"}, new[]{"BOOT_B","boot_b"}, new[]{"DTBO_B","dtbo_b"}, new[]{"VENDORBOOT_B","vendor_boot_b"},
        new[]{"BootLogo","logo"}, new[]{"Fastboot_Logo","fbootlogo"},
    };
    public void Demo() {
        if (Gravou) return;
        if (Programa.Tem("--desbloquear") && !demoDesb) { demoDesb = true; Thread.Sleep(400); Diz("desbloquear"); return; }
        if (Programa.Tem("--stock") && !demoDesb) { demoDesb = true; Thread.Sleep(400); Diz("stock"); return; }
        Diz("passo", 0); Thread.Sleep(800); if (Programa.Tem("--desbloqueado")) { Diz("relogio"); Diz("texto", T("desb_grava"), T("r_achou_d")); Diz("barra", .6); Thread.Sleep(1500); Diz("depura", "desb_ok", "desb_ok_d"); Thread.Sleep(1500); } if (Programa.Tem("--depurar")) { Diz("depura", "procura", "depura_x"); Thread.Sleep(1500); Diz("depura", "depura", "depura_d"); Thread.Sleep(1500); Diz("passo", 0); Diz("dica", T("autoriza")); Thread.Sleep(800); } Finge(Programa.Valor("--aparelho") ?? "1.0", Programa.Tem("--sabe")); }
    public void DemoEscolhe(bool zerado) {
        nova = zerado; ota = nova ? null : Pacote(); Diz("passo", 1); Thread.Sleep(400); if (Programa.Tem("--driver") && !demoDriver) { demoDriver = true; Diz("driver"); return; }
        if (Programa.Tem("--baixar") && !demoBaixou) { Diz("baixar", Baixa.Tamanho(ota != null ? ota.Bytes : 1927471264)); return; } Diz("pronto", nova ? "pronto_nova" : ota != null ? "pronto_ota" : "pronto_d", nova ? "b_apagar" : instalada == "" ? "b_instalar" : "b_atualizar");
    }
    bool demoBaixou, demoDriver, demoDesb;
    public void DemoBaixar() { demoBaixou = true; Diz("baixando"); for (long i = 0; i <= 60; i++) { Diz("anda", i * 32000000, 1927471264L, 0L); Thread.Sleep(70); } DemoEscolhe(nova); }
    public void DemoInstala() {
        Gravou = ota == null; Diz("passo", 2); Diz("relogio"); for (int i = 0; i <= 100; i++) { Diz("barra", i / 100.0); Diz("passo", i < 95 ? 2 : 3); Thread.Sleep(70); }
        Diz("passo", 4); Thread.Sleep(2000); if (Programa.Tem("--falha")) throw new Falha(T("x_naoligou"), true); Diz("fim", "GBDroid (demo)", nova ? "solte_nova" : "solte");
    }
    public void Fecha() { if (a != null) a.Fecha(); }
}
