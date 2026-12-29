// Driver do modo de atualizacao (fastboot). O Windows traz o do adb, mas nao este; o do Google serve e tem assinatura da Microsoft.
using System;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Linq;

static class Driver {
    public const string Pagina = "https://developer.android.com/studio/run/win-usb", Id = "VID_18D1&PID_4EE0";
    /// Ha algum driver instalado que declare o aparelho em fastboot? Le os .inf do Windows, sem precisar de administrador.
    public static bool Tem(string id = Id) {
        string d = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows), "INF");
        foreach (string f in Directory.EnumerateFiles(d, "oem*.inf")) try { if (File.ReadAllText(f).IndexOf(id, StringComparison.OrdinalIgnoreCase) >= 0) return true; } catch (IOException) { } catch (UnauthorizedAccessException) { }
        return false;
    }
    /// Tira o driver do ZIP do Google para uma pasta propria e devolve o .inf; nulo se nao for ele.
    public static string Abre(string zip, string pasta) {
        try {
            using (ZipArchive z = ZipFile.OpenRead(zip)) {
                ZipArchiveEntry inf = z.Entries.FirstOrDefault(e => e.Name.Equals("android_winusb.inf", StringComparison.OrdinalIgnoreCase)); if (inf == null) return null;
                string raiz = inf.FullName.Substring(0, inf.FullName.Length - inf.Name.Length), b = Path.GetFullPath(pasta) + Path.DirectorySeparatorChar;
                foreach (ZipArchiveEntry e in z.Entries.Where(e => e.Name != "" && e.FullName.StartsWith(raiz))) {
                    string f = Path.GetFullPath(Path.Combine(b, e.FullName.Substring(raiz.Length))); if (!f.StartsWith(b, StringComparison.OrdinalIgnoreCase) || e.Length > 64 << 20) return null;
                    Directory.CreateDirectory(Path.GetDirectoryName(f)); e.ExtractToFile(f, true);
                }
                string r = Path.Combine(b, inf.Name); return File.ReadAllText(r).IndexOf(Id, StringComparison.OrdinalIgnoreCase) >= 0 ? r : null;
            }
        } catch (InvalidDataException) { return null; } catch (IOException) { return null; }
    }
    // UnisocTools oficial (Gamma): tem o driver COM da Unisoc (sprdvcom), assinado pela Microsoft.
    public const string UnisocTools = "https://github.com/TheGammaSqueeze/GammaOSNext/releases/download/v1.4.1-ANBERNICRGROTATE/UnisocTools_RG_ROTATE.zip";

    /// Garante o driver do modo FDL: baixa o UnisocTools, extrai o pacote do sprdvcom e o instala pelo
    /// pnputil. Nada e redistribuido no nosso .exe; o driver vem da fonte oficial e e assinado pela MS.
    public static bool TemFdl() { return Tem("VID_1782&PID_4D00"); }
    public static void PoeDriverFdl() {
        string pasta = Path.Combine(Path.GetTempPath(), "GBDroid-fdl-" + Guid.NewGuid().ToString("N"));
        try {
            Directory.CreateDirectory(pasta); string zip = Path.Combine(pasta, "unisoc.zip");
            using (System.Net.WebClient w = new System.Net.WebClient()) { w.Headers.Add("User-Agent", "GBDroid-Installer"); w.DownloadFile(UnisocTools, zip); }
            string inf = null;
            using (ZipArchive z = ZipFile.OpenRead(zip)) {
                ZipArchiveEntry e = z.Entries.FirstOrDefault(x => x.Name.Equals("sprdvcom.inf", StringComparison.OrdinalIgnoreCase));
                if (e == null) throw new Falha(Textos.T("x_ferramenta", "sprdvcom.inf"));
                string raiz = e.FullName.Substring(0, e.FullName.Length - e.Name.Length), b = Path.Combine(pasta, "drv"); Directory.CreateDirectory(b);
                foreach (ZipArchiveEntry x in z.Entries.Where(x => x.Name != "" && x.FullName.StartsWith(raiz) && x.Length < 32 << 20)) {
                    string f = Path.GetFullPath(Path.Combine(b, x.FullName.Substring(raiz.Length))); if (!f.StartsWith(Path.GetFullPath(b))) continue;
                    Directory.CreateDirectory(Path.GetDirectoryName(f)); x.ExtractToFile(f, true);
                }
                inf = Path.Combine(b, "sprdvcom.inf"); if (!File.Exists(inf)) throw new Falha(Textos.T("x_ferramenta", "sprdvcom.inf"));
            }
            using (Process p = Process.Start(new ProcessStartInfo(Path.Combine(Environment.SystemDirectory, "pnputil.exe"), "/add-driver \"" + inf + "\" /install") { UseShellExecute = true, Verb = "runas", WindowStyle = ProcessWindowStyle.Hidden })) p.WaitForExit(120000);
        } catch (System.Net.WebException) { throw new Falha(Textos.T("x_baixa")); }
        catch (Win32Exception) { }   // permissao recusada: a conferencia abaixo avisa
        catch (InvalidDataException) { throw new Falha(Textos.T("x_ferramenta", "UnisocTools")); }
        finally { try { if (Directory.Exists(pasta)) Directory.Delete(pasta, true); } catch (IOException) { } catch (UnauthorizedAccessException) { } }
        if (!TemFdl()) throw new Falha(Textos.T("x_instdriver"));
    }

    /// Quem confere a assinatura e instala e o proprio Windows (pnputil), depois de pedir permissao.
    public static bool Instala(string zip) {
        string pasta = Path.Combine(Path.GetTempPath(), "GBDroid-driver-" + Guid.NewGuid().ToString("N"));
        try {
            string inf = Abre(zip, pasta); if (inf == null) throw new Falha(Textos.T("x_zip"));
            using (Process p = Process.Start(new ProcessStartInfo(Path.Combine(Environment.SystemDirectory, "pnputil.exe"), "/add-driver \"" + inf + "\" /install") { UseShellExecute = true, Verb = "runas", WindowStyle = ProcessWindowStyle.Hidden })) p.WaitForExit(120000);
            return Tem();
        } catch (Win32Exception) { return false; }   // permissao recusada
        finally { try { if (Directory.Exists(pasta)) Directory.Delete(pasta, true); } catch (IOException) { } catch (UnauthorizedAccessException) { } }
    }
}
