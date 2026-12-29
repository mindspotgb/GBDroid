// Baixa da release do GitHub os arquivos que faltam. A lista e os SHA-256 vao dentro do .exe: nada baixado vale sem conferir.
using System;
using System.IO;
using System.Net;
using System.Threading;

static class Baixa {
    public const string Origem = "https://github.com/mindspotgb/GBDroid/releases/download/v";
    // firmware stock oficial da Anbernic (link do Gamma). confirm=t pula o aviso de virus do Drive; aceita Range.
    public const string DrivePac = "https://drive.usercontent.google.com/download?export=download&confirm=t&id=1dPmJk1nY9gvTtups1CF1hXQ-WHGoiF3P";

    /// Baixa um trecho [ini, fim] para a memoria (cabecalho do .pac, FDL1/FDL2). Para itens pequenos.
    public static byte[] Trecho(string url, long ini, long fim) {
        if (fim - ini + 1 > 8L << 20) throw new Falha(Textos.T("x_baixa"));
        for (int falhas = 0; ; ) {
            try {
                HttpWebRequest q = (HttpWebRequest)WebRequest.Create(url); q.UserAgent = "GBDroid-Installer"; q.Timeout = 20000; q.ReadWriteTimeout = 30000; q.AutomaticDecompression = DecompressionMethods.None; q.AddRange(ini, fim);
                using (HttpWebResponse r = (HttpWebResponse)q.GetResponse()) using (Stream e = r.GetResponseStream()) using (MemoryStream m = new MemoryStream()) {
                    byte[] b = new byte[65536]; int n; while ((n = e.Read(b, 0, b.Length)) > 0) m.Write(b, 0, n);
                    byte[] d = m.ToArray(); if (d.Length != fim - ini + 1) throw new IOException("curto"); return d;
                }
            } catch (WebException) { if (++falhas >= 4) throw new Falha(Textos.T("x_baixa")); Thread.Sleep(1500 * falhas); }
            catch (IOException) { if (++falhas >= 4) throw new Falha(Textos.T("x_baixa")); Thread.Sleep(1500 * falhas); }
        }
    }
    /// Continua de onde parou (.parte). anda recebe os bytes ja guardados deste arquivo.
    public static void Arquivo(string url, FileInfo f, long tam, Action<long> anda) {
        string parte = f.FullName + ".parte"; long tem = File.Exists(parte) ? new FileInfo(parte).Length : 0; if (tem > tam) { File.Delete(parte); tem = 0; }
        for (int falhas = 0; tem < tam; ) {
            long antes = tem;
            try {
                HttpWebRequest q = (HttpWebRequest)WebRequest.Create(url); q.UserAgent = "GBDroid-Installer"; q.Timeout = 20000; q.ReadWriteTimeout = 30000; q.AutomaticDecompression = DecompressionMethods.None; if (tem > 0) q.AddRange(tem);
                using (HttpWebResponse r = (HttpWebResponse)q.GetResponse()) {
                    string faixa = r.Headers["Content-Range"] ?? ""; bool segue = tem > 0 && r.StatusCode == HttpStatusCode.PartialContent && faixa.StartsWith("bytes " + tem + "-"); long vem = segue ? tam - tem : tam;
                    bool pagina = (r.ContentType ?? "").StartsWith("text/html", StringComparison.OrdinalIgnoreCase); if (!pagina && r.ContentLength > vem) throw new Falha(Textos.T("x_semversao"));
                    if (pagina || r.ContentLength >= 0 && r.ContentLength != vem) throw new WebException("resposta");   // pagina de erro (cota do Drive): nao encosta no que ja foi baixado
                    if (!segue) tem = 0;   // o servidor recomecou do zero
                    using (Stream e = r.GetResponseStream()) using (FileStream s = new FileStream(parte, segue ? FileMode.Append : FileMode.Create, FileAccess.Write, FileShare.Read, 1 << 20)) {
                        byte[] b = new byte[1 << 17]; for (int n; (n = e.Read(b, 0, b.Length)) > 0; ) { if (tem + n > tam) throw new Falha(Textos.T("x_semversao")); s.Write(b, 0, n); tem += n; anda(tem); }
                    }
                }
            } catch (WebException x) {
                HttpWebResponse r = x.Response as HttpWebResponse; if (r != null && r.StatusCode == HttpStatusCode.NotFound) throw new Falha(Textos.T("x_semversao"));
            } catch (IOException) { if (!File.Exists(parte)) throw; }   // rede caiu no meio
            tem = File.Exists(parte) ? new FileInfo(parte).Length : 0; falhas = tem > antes ? 0 : falhas + 1;
            if (tem < tam) { if (falhas >= 4) throw new Falha(Textos.T("x_baixa")); Thread.Sleep(1500 * (falhas + 1)); }
        }
        if (tam == 0 && !File.Exists(parte)) File.WriteAllBytes(parte, new byte[0]);
    }
    public static string Tamanho(double b) { string v = Textos.T("virgula"); return b >= 1e9 ? (b / 1e9).ToString("0.0", System.Globalization.CultureInfo.InvariantCulture).Replace(".", v) + " GB" : Math.Ceiling(b / 1e6).ToString("0") + " MB"; }
}
