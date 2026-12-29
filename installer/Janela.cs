// Janela do instalador: tudo e desenhado numa imagem so, no visual da GBHome. Parada, nao redesenha.
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Drawing.Text;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;

[assembly: AssemblyTitle("GBDroid installer")]
[assembly: AssemblyProduct("GBDroid")]

static class Programa {
    static string[] args = new string[0];
    public static bool Tem(string n) { return args.Contains(n); }
    public static string Valor(string n) { int i = Array.IndexOf(args, n); return i >= 0 && i + 1 < args.Length ? args[i + 1] : null; }
    [DllImport("shell32.dll", CharSet = CharSet.Unicode)] static extern int SetCurrentProcessExplicitAppUserModelID(string s);
    /// --demo: telas sem tocar em aparelho (--falha: erro no fim). --fotos PASTA: sem janela, uma foto por tela. --idioma en|pt|es|fr|de|it.
    /// --prova ARQUIVO: confere aparelho e arquivos, escreve o resultado e sai; nunca grava. --aparelho VERSAO|nada (--sabe: atualiza-se sozinho) finge um Rotate; --escolhe e --nova respondem a pergunta; --baixar baixa.
    [STAThread] static void Main(string[] a) {
        args = a; Textos.Escolhe(Valor("--idioma"));
        if (Valor("--prova") != null) { Prova(Valor("--prova")); return; }
        SetCurrentProcessExplicitAppUserModelID("GBDroid.Instalador"); Application.EnableVisualStyles();
        Janela j = new Janela(Tem("--demo"), Valor("--fotos")); if (Valor("--fotos") == null) Application.Run(j); else { j.Comeca(); Application.Run(); }
    }
    static void Prova(string arq) {
        Trabalho t = new Trabalho(); List<string> o = new List<string>(); try { if (Valor("--aparelho") != null) t.Finge(Valor("--aparelho") == "nada" ? "" : Valor("--aparelho"), Tem("--sabe")); else t.Prepara(); if (Tem("--escolhe") || Tem("--baixar")) t.Escolhe(Tem("--nova")); if (Tem("--baixar")) t.BaixaTudo(); } catch (Falha x) { o.Add("FALHA " + x.Message); }
        object[] ant = null; foreach (object[] m in t.Fila) { if ((string)m[0] != "anda") { if (ant != null) o.Add(string.Join(" ", ant)); ant = null; o.Add(string.Join(" ", m)); } else ant = m; } o.Add("gravou " + t.Gravou + " | volta neste PC " + (t.Emergencia != null) + " | " + t.Versao);
        string s = "List of devices attached\nfabfe574 device product:kalama model:AYN_Thor\nROTATE1 unauthorized transport_id:3\nROTATE2 device product:x model:RG_Rotate\nabc unauthorized\n";
        o.Add("lista " + string.Join(",", Aparelho.Lista(s).Select(x => x.Key + "=" + x.Value)));
        Dictionary<string, string> bom = new Dictionary<string, string> { { "ro.gbdroid.version", "" }, { "ro.product.board", "ums512_1h10" }, { "ro.build.fingerprint", "UNISOC/x/x:12/SP1A.210812.016/24010:user/release-keys" }, { "ro.build.display.id", "V1.44" }, { "ro.boot.vbmeta.device_state", "unlocked" }, { "ro.boot.slot_suffix", "_b" } };
        o.Add("aceita -> " + (Aparelho.Recusa(k => bom[k]) ?? "sim"));
        foreach (string[] q in new[] { new[] { "ro.boot.vbmeta.device_state", "locked" }, new[] { "ro.boot.slot_suffix", "_a" }, new[] { "ro.build.fingerprint", "outra" }, new[] { "ro.product.board", "kalama" } }) o.Add(q[1] + " -> " + (Aparelho.Recusa(k => k == q[0] ? q[1] : bom[k]) ?? "ACEITO"));
        o.Add("falta driver -> " + Aparelho.FaltaDriver() + " | driver do fastboot instalado: " + Driver.Tem() + " | id inventado: " + Driver.Tem("VID_FFFF&PID_0001")); t.Fecha(); File.WriteAllLines(arq, o);
    }
}

class Janela : Form {
    const int L = 720, A = 720;   // medidas do desenho; a janela acompanha a escala do Windows
    static readonly Color Az = Color.FromArgb(111, 179, 232), Br = Color.White, Cz = Color.FromArgb(182, 193, 208), Vd = Color.FromArgb(143, 227, 176), Vm = Color.FromArgb(255, 154, 144), Am = Color.FromArgb(255, 209, 128), Esc = Color.FromArgb(16, 21, 30), Fraco = Color.FromArgb(124, 135, 150), Claro = Color.FromArgb(221, 227, 236);
    class Botao { public string T; public Action F; public RectangleF R; }
    bool verifica; double veloc; long marca; DateTime marcaEm; readonly bool demo; readonly string fotos; readonly float u; readonly Trabalho t = new Trabalho(); readonly System.Windows.Forms.Timer relogio = new System.Windows.Forms.Timer { Interval = 33 };
    readonly Dictionary<string, Font> fontes = new Dictionary<string, Font>(); readonly Bitmap fundo, logo; readonly string[] passos = Enumerable.Range(0, 5).Select(i => Textos.T("p" + i)).ToArray();
    Bitmap ultima, velha; Graphics g; string fase = "procura", tit = Textos.T("procura"), sub = Textos.T("procura_d"), aviso = "", chave = "", foto = "", basee = ""; double frac, mostra, barra, troca; long baixado, tudo, retomou; int k = -1, foco; bool ocupado, mudou = true, nossa; DateTime? inicio; DateTime avisoAte; List<Botao> bts = new List<Botao>();
    [DllImport("dwmapi.dll")] static extern int DwmSetWindowAttribute(IntPtr h, int a, ref int v, int n);

    public Janela(bool demo, string fotos) {
        this.demo = demo; this.fotos = fotos; Rectangle area = Screen.PrimaryScreen.WorkingArea; float dpi; using (Graphics x = Graphics.FromHwnd(IntPtr.Zero)) dpi = x.DpiX / 96;
        u = fotos != null ? 1 : Math.Min(dpi, (area.Height - 50f) / A); AutoScaleMode = AutoScaleMode.None; ClientSize = new Size((int)Math.Round(L * u), (int)Math.Round(A * u));
        Text = Textos.T("janela"); FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false; StartPosition = FormStartPosition.CenterScreen; BackColor = Color.FromArgb(11, 14, 20); KeyPreview = true; Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.Opaque, true);
        fundo = PintaFundo(); logo = PintaLogo(); relogio.Tick += (s, e) => Passa();
    }
    protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); int v = 1; try { DwmSetWindowAttribute(Handle, 20, ref v, 4); } catch (Exception) { } }   // barra de titulo escura
    protected override void OnLoad(EventArgs e) { base.OnLoad(e); Comeca(); }
    public void Comeca() { if (demo) Roda(t.Demo); else Roda(t.Prepara); relogio.Start(); Passa(); }
    protected override void OnPaint(PaintEventArgs e) { if (ultima != null) e.Graphics.DrawImageUnscaled(ultima, 0, 0); }

    // ---- pecas do desenho (medidas em 720 x 720)
    Bitmap PintaFundo() {
        Bitmap b = new Bitmap(ClientSize.Width, ClientSize.Height, PixelFormat.Format32bppPArgb); Rectangle r = new Rectangle(0, 0, b.Width, b.Height);
        using (Graphics x = Graphics.FromImage(b)) {
            using (LinearGradientBrush q = new LinearGradientBrush(r, Color.FromArgb(19, 28, 43), Color.FromArgb(9, 12, 18), 90f)) { q.WrapMode = WrapMode.TileFlipXY; x.FillRectangle(q, r); }
            float d = b.Width * 1.16f; RectangleF o = new RectangleF((b.Width - d) / 2, b.Height * .17f - d / 2, d, d);
            using (GraphicsPath p = new GraphicsPath()) { p.AddEllipse(o); using (PathGradientBrush q = new PathGradientBrush(p)) { q.CenterColor = Color.FromArgb(90, 62, 127, 192); q.SurroundColors = new[] { Color.FromArgb(0, 62, 127, 192) }; x.FillPath(q, p); } }
        }
        return b;
    }
    static Image Recurso(string n) { using (Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream(n)) using (Image i = Image.FromStream(s)) return new Bitmap(i); }
    Bitmap PintaLogo() {
        int n = (int)Math.Round(108 * u); Bitmap b = new Bitmap(n, n, PixelFormat.Format32bppPArgb);
        using (Bitmap m = new Bitmap(n, n, PixelFormat.Format32bppPArgb)) {   // so o miolo visivel do icone adaptavel
            using (Graphics x = Graphics.FromImage(m)) { x.InterpolationMode = InterpolationMode.HighQualityBicubic; foreach (string q in new[] { "arte.fundo", "arte.frente" }) using (Image i = Recurso(q)) { float c = i.Width / 6f; x.DrawImage(i, new RectangleF(0, 0, n, n), new RectangleF(c, c, i.Width - 2 * c, i.Height - 2 * c), GraphicsUnit.Pixel); } }
            using (Graphics x = Graphics.FromImage(b)) using (TextureBrush q = new TextureBrush(m)) using (GraphicsPath p = Redondo(new RectangleF(0, 0, n, n), n * .26f)) { x.SmoothingMode = SmoothingMode.AntiAlias; x.FillPath(q, p); }
        }
        return b;
    }
    static GraphicsPath Redondo(RectangleF r, float raio) { float d = Math.Min(raio * 2, Math.Min(r.Width, r.Height)); GraphicsPath p = new GraphicsPath(); p.AddArc(r.X, r.Y, d, d, 180, 90); p.AddArc(r.Right - d, r.Y, d, d, 270, 90); p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90); p.AddArc(r.X, r.Bottom - d, d, d, 90, 90); p.CloseFigure(); return p; }
    static Color Alfa(Color c, double a) { return Color.FromArgb((int)Math.Round(255 * a), c); }
    Font Fonte(float tam, string peso = "") { string c = tam + peso; Font f; if (!fontes.TryGetValue(c, out f)) fontes[c] = f = new Font("Segoe UI" + peso, tam, GraphicsUnit.Pixel); return f; }
    void Caixa(double x, double y, double w, double h, double r, Color c, double a = 1) { if (w < 1 || h < 1) return; using (GraphicsPath p = Redondo(new RectangleF((float)x, (float)y, (float)w, (float)h), (float)r)) using (SolidBrush q = new SolidBrush(Alfa(c, a))) g.FillPath(q, p); }
    float Largura(string s, Font f) { return g.MeasureString(s, f, 9999, StringFormat.GenericTypographic).Width; }
    void Texto(double x, double y, string s, float tam, Color c, string peso = "", bool esquerda = false) {
        Font f = Fonte(tam, peso); FontFamily q = f.FontFamily; float em = q.GetEmHeight(FontStyle.Regular), sobe = tam * q.GetCellAscent(FontStyle.Regular) / em, meio = tam * .36f;   // centro das maiusculas na altura pedida
        using (SolidBrush b = new SolidBrush(c)) g.DrawString(s, f, b, (float)x - (esquerda ? 0 : Largura(s, f) / 2), (float)y - sobe + meio, StringFormat.GenericTypographic);
    }
    List<string> Quebra(string s, float tam, float larg) {
        List<string> o = new List<string>(); Font f = Fonte(tam);
        foreach (string p in s.Split('\n')) { string l = ""; foreach (string w in p.Split(new[] { ' ' }, StringSplitOptions.RemoveEmptyEntries)) { string n = (l + " " + w).Trim(); if (l != "" && Largura(n, f) > larg) { o.Add(l); l = w; } else l = n; } o.Add(l); }
        return o;
    }
    void Traco(Color c, double larg, params double[] p) { using (Pen q = new Pen(c, (float)larg) { StartCap = LineCap.Round, EndCap = LineCap.Round, LineJoin = LineJoin.Round }) g.DrawLines(q, Enumerable.Range(0, p.Length / 2).Select(i => new PointF((float)p[2 * i], (float)p[2 * i + 1])).ToArray()); }
    void Certo(double x, double y, double z, Color c, double e) { Traco(c, e, x - z, y, x - .25 * z, y + .75 * z, x + z, y - .7 * z); }
    void Xis(double x, double y, double z, Color c, double e) { Traco(c, e, x - z, y - z, x + z, y + z); Traco(c, e, x - z, y + z, x + z, y - z); }
    void Anel(double x, double y, double r, double e, double de, double giro, Color c, double a = 1) { using (Pen q = new Pen(Alfa(c, a), (float)e)) g.DrawArc(q, (float)(x - r), (float)(y - r), (float)(2 * r), (float)(2 * r), (float)de, (float)giro); }

    // ---- a tela
    Bitmap Desenha() {
        Bitmap im = (Bitmap)fundo.Clone(); bool fim = fase == "fim", erro = fase == "erro", emerg = fase == "emergencia" || fase == "restaura", grava = fase == "grava" || fase == "restaura" || fase == "baixando", fdl = fase == "fdl", avisa = fase == "desbloquear" || fase == "stock"; double cx = L / 2.0, cy = 134;
        using (g = Graphics.FromImage(im)) {
            g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.AntiAlias; g.PixelOffsetMode = PixelOffsetMode.HighQuality; g.ScaleTransform(u, u);
            if (!emerg && !fdl && !avisa) for (int i = 0; i < 5; i++) { double x = 195 + i * 68, c = Math.Max(0, Math.Min(1, barra + 1 - i)); Caixa(x, 30, 58, 6, 3, Br, .2); if (c > 0) Caixa(x, 30, Math.Max(6, 58 * c), 6, 3, erro && i == k ? Vm : fim ? Vd : Az); }
            if (grava && inicio != null) { Anel(cx, cy, 62, 9, 0, 360, Br, .12); if (mostra > .002) Anel(cx, cy, 62, 9, -90, 360 * mostra, Az); Texto(cx, cy, Math.Round(mostra * 100) + "%", 36, Br, " Light"); }
            else if (fase == "driver" || avisa) { Caixa(cx - 60, cy - 60, 120, 120, 60, Am, .16); Traco(Am, 9, cx, cy - 26, cx, cy + 8); Traco(Am, 9, cx, cy + 26, cx, cy + 26.1); }
            else if (fim || erro) { Caixa(cx - 60, cy - 60, 120, 120, 60, fim ? Color.FromArgb(52, 163, 106) : Color.FromArgb(190, 70, 60), .28); if (fim) Certo(cx, cy, 24, Vd, 8); else Xis(cx, cy, 19, Vm, 8); }
            else { g.DrawImage(logo, (float)(cx - 54), (float)(cy - 54), 108, 108); if (ocupado) { Anel(cx, cy, 80, 5, 0, 360, Br, .08); Anel(cx, cy, 80, 5, Environment.TickCount * .33 % 360, 90, Az); } }
            Texto(cx, 246, tit, 29, Br, " Semibold");
            List<string> ls = Quebra(sub, 17, 580); float tam = ls.Count <= 3 ? 17 : 14, alt = ls.Count <= 3 ? 27 : 21; ls = Quebra(sub, tam, 600);
            for (int i = 0; i < ls.Count && i < 5; i++) Texto(cx, 287 + i * alt, ls[i], tam, erro ? Vm : Cz);
            if (fase == "baixando") { Caixa(120, 332, 480, 12, 6, Br, .12); if (mostra > .002) Caixa(120, 332, Math.Max(12, 480 * mostra), 12, 6, Az); }
            bool dep = fase == "depura", junto = fdl || dep;
            if (dep || (fase == "emergencia" || fdl) && inicio == null) for (int i = 0, n = fdl ? 5 : dep ? 4 : 3; i < n; i++) {
                double h = junto ? 54 : 72, y = junto ? (dep ? 346 : 318) + i * 62 : 362 + i * 82, m = y + h / 2; Caixa(56, y, 608, h, 20, Color.FromArgb(32, 42, 58), .75); Caixa(76, m - 19, 38, 38, 19, Az, .28); Texto(95, m, (i + 1).ToString(), 18, Br, " Semibold");
                List<string> q = Quebra(Textos.T((fdl ? "f" : dep ? "d" : "e") + (i + 1)), 17, 510); for (int j = 0; j < q.Count; j++) Texto(134, m + 1 + (j - (q.Count - 1) / 2.0) * 22, q[j], 17, Color.FromArgb(230, 236, 245), "", true);
            } else if (fase != "restaura" && !avisa) {
                Caixa(56, 376, 608, 238, 26, Color.FromArgb(23, 29, 40), .72);
                for (int i = 0; i < 5; i++) {
                    double y = 408 + i * 43.5; bool feito = i < k || fim, agora = i == k && !fim && fase != "pronto";
                    if (agora) Caixa(66, y - 20, 588, 40, 14, erro ? Vm : Az, .16);
                    if (feito) { Caixa(84, y - 11, 22, 22, 11, Vd, .22); Certo(95, y, 5.5, Vd, 2.4); } else if (agora && erro) Xis(95, y, 5.5, Vm, 2.6); else if (agora) Caixa(89, y - 6, 12, 12, 6, Az); else Caixa(91, y - 4, 8, 8, 4, Br, .28);
                    Texto(124, y, passos[i], 17, agora ? Br : feito ? Claro : Fraco, agora ? " Semibold" : "", true);
                }
            }
            string av = aviso != "" ? aviso : t.Gravou && ocupado ? Textos.T("nao_mexa") : "";
            if (av != "" && bts.Count == 0) { double w = Largura(av, Fonte(16, " Semibold")) + 44; Caixa(cx - w / 2, 641, w, 40, 20, Am, .16); Texto(cx, 661, av, 16, Am, " Semibold"); }
            double[] ws = bts.Select(b => (double)Math.Max(150, Largura(b.T, Fonte(17, " Semibold")) + 56)).ToArray(); double bx = cx - (ws.Sum() + 14 * (ws.Length - 1)) / 2;
            for (int i = 0; i < bts.Count; i++) { bool f = i == foco; bts[i].R = new RectangleF((float)bx, 637, (float)ws[i], 50); Caixa(bx, 637, ws[i], 50, 17, f ? Color.FromArgb(238, 242, 248) : Br, f ? 1 : .1); Texto(bx + ws[i] / 2, 662, bts[i].T, 17, f ? Esc : Claro, " Semibold"); bx += ws[i] + 14; }
            if (bts.Count == 0 && av == "") Texto(cx, 662, t.Versao, 15, Fraco);
        }
        return im;
    }
    void Passa() {
        object[] m; while (t.Fila.TryDequeue(out m)) Trata(m);
        if (aviso != "" && DateTime.Now > avisoAte) { aviso = ""; mudou = true; }
        double a = frac - mostra, b = Math.Max(0, k) - barra; mostra = Math.Abs(a) < .001 ? frac : mostra + a * .18; barra = Math.Abs(b) < .01 ? Math.Max(0, k) : barra + b * .2;
        if (inicio != null && (fase == "grava" || fase == "restaura")) {
            string s = fase == "restaura" ? basee : Textos.T(t.Leve ? "g_ota" : k < 3 ? "g_sistema" : "g_kernel");
            if (frac > .03 && frac < 1) { double r = (DateTime.Now - inicio.Value).TotalSeconds * (1 - frac) / frac; s += r >= 90 ? Textos.T("faltam", Math.Round(r / 60)) : Textos.T("faltam2"); }
            if (s != sub) { sub = s; mudou = true; }
        }
        if (fase == "baixando" && baixado > 0) {
            double dt = (DateTime.Now - marcaEm).TotalSeconds; if (dt >= 1) { double v = Math.Max(0, baixado - marca) / dt; if (marca > 0) veloc = veloc <= 0 ? v : veloc * .7 + v * .3; marca = baixado; marcaEm = DateTime.Now; }
            string s = Textos.T("de", Baixa.Tamanho(baixado), Baixa.Tamanho(tudo)); if (!verifica && veloc > 0 && baixado < tudo) s += " " + (veloc / 1e6).ToString("0.0", System.Globalization.CultureInfo.InvariantCulture).Replace(".", Textos.T("virgula")) + " MB/s."; double seg = inicio == null ? 0 : (DateTime.Now - inicio.Value).TotalSeconds; long veio = baixado - retomou;
            if (!verifica && seg > 5 && veio > 0 && baixado < tudo) { double r = seg * (tudo - baixado) / veio; s += r >= 90 ? Textos.T("faltam", Math.Round(r / 60)) : Textos.T("faltam2"); }
            if (s != sub) { sub = s; mudou = true; }
        }
        if (mudou || ocupado || a != 0 || b != 0 || troca > 0) {
            string c = fase + tit + bts.Count; if (c != chave && ultima != null) { if (velha != null) velha.Dispose(); velha = ultima; ultima = null; troca = 1; } chave = c; Bitmap im = Desenha(); mudou = false;
            if (troca > 0) {
                troca = Math.Max(0, troca - .16);
                if (troca > 0) using (Graphics x = Graphics.FromImage(im)) using (ImageAttributes q = new ImageAttributes()) { q.SetColorMatrix(new ColorMatrix { Matrix33 = (float)troca }); x.DrawImage(velha, new Rectangle(0, 0, im.Width, im.Height), 0, 0, im.Width, im.Height, GraphicsUnit.Pixel, q); }
            }
            if (ultima != null) ultima.Dispose(); ultima = im; if (fotos == null) Invalidate();
        }
        if (fotos != null) Fotografa();
    }
    /// Teste sem janela: uma foto por tela, apertando sempre o botao principal.
    void Fotografa() {
        string c = fase + tit + bts.Count + (int)(frac * 2); if (troca > 0 || c == foto) return; foto = c; string n = DateTime.Now.ToString("HHmmssff") + "-" + fase;
        ultima.Save(Path.Combine(fotos, n + ".png"), ImageFormat.Png); File.AppendAllText(Path.Combine(fotos, "telas.txt"), fase + " | " + tit + " | " + sub.Replace("\n", " / ") + " | " + string.Join(", ", bts.Select(b => b.T)) + "\r\n");
        if (fase == "fim" || fase == "emergencia") { relogio.Stop(); Application.Exit(); } else if (bts.Count > 0) { if (fase == "driver") Roda(() => t.DemoEscolhe(t.Nova)); else { if (fase == "escolha" && Programa.Tem("--nova")) foco = bts.Count - 2; Aciona(); } }
    }

    // ---- botoes
    void Botoes(params object[] b) { bts = Enumerable.Range(0, b.Length / 2).Select(i => new Botao { T = Textos.T((string)b[2 * i]), F = (Action)b[2 * i + 1] }).ToList(); foco = 0; mudou = true; }
    void Aciona() { if (bts.Count > 0) bts[foco].F(); }
    int Sobre(Point p) { return bts.FindIndex(b => b.R.Contains(p.X / u, p.Y / u)); }
    protected override void OnMouseMove(MouseEventArgs e) { int i = Sobre(e.Location); Cursor = i < 0 ? Cursors.Default : Cursors.Hand; if (i >= 0 && i != foco) { foco = i; mudou = true; } }
    protected override void OnMouseClick(MouseEventArgs e) { int i = Sobre(e.Location); if (e.Button == MouseButtons.Left && i >= 0) { foco = i; Aciona(); } }
    protected override bool ProcessCmdKey(ref Message m, Keys q) {
        if (q == Keys.Enter || q == Keys.Space) Aciona(); else if (q == Keys.Escape) Close(); else if (bts.Count > 0 && (q == Keys.Left || q == Keys.Right || q == Keys.Tab || q == (Keys.Tab | Keys.Shift))) { foco = (foco + (q == Keys.Left || q == (Keys.Tab | Keys.Shift) ? bts.Count - 1 : 1)) % bts.Count; mudou = true; } else return base.ProcessCmdKey(ref m, q);
        return true;
    }
    protected override void OnFormClosing(FormClosingEventArgs e) {
        if (ocupado && t.Gravou && !demo) { e.Cancel = true; aviso = Textos.T("espere"); avisoAte = DateTime.Now.AddSeconds(5); mudou = true; }
        else if (!nossa) { nossa = true; relogio.Stop(); Hide(); t.Fecha(); }
        base.OnFormClosing(e);
    }

    // ---- recados do trabalho
    void Roda(Action f) {
        ocupado = true; Botoes();
        new Thread(() => { try { f(); } catch (Falha x) { t.Fila.Enqueue(new object[] { "erro", x.Message, x.Grave }); } catch (Exception x) { t.Fila.Enqueue(new object[] { "erro", x.GetType().Name + ": " + x.Message, t.Gravou }); } t.Fila.Enqueue(new object[] { "livre" }); }) { IsBackground = true }.Start();
    }
    void Poe(string f, string a = null, string b = null) { fase = f; tit = a ?? Textos.T(f); sub = b ?? (f == "grava" ? "" : Textos.T(f + "_d")); mudou = true; }
    void Trata(object[] v) {
        switch ((string)v[0]) {
            case "passo": k = (int)v[1]; string f = new[] { "procura", "confere", "grava", "grava", "liga" }[k]; if (f != fase) Poe(f); if (k == 4) inicio = null; mudou = true; break;
            case "escolha": {
                k = 1; inicio = null; Poe("escolha", Textos.T("escolha"), (string)v[1]); List<object> o = new List<object>(); Action<bool> vai = z => { if (demo) Roda(() => t.DemoEscolhe(z)); else Roda(() => t.Escolhe(z)); };
                if ((bool)v[2]) { o.Add("b_atualizar"); o.Add((Action)(() => vai(false))); } o.Add((bool)v[3] ? "b_nova" : "b_instalar"); o.Add((Action)(() => vai(true)));
                if ((bool)v[3]) { o.Add("b_stock"); o.Add((Action)(() => Trata(new object[] { "stock" }))); } else { o.Add("b_cancelar"); o.Add((Action)Close); } Botoes(o.ToArray()); break;
            }
            case "pronto": k = 2; Poe("pronto", null, Textos.T((string)v[1])); Botoes((string)v[2], (Action)(() => { if (demo) Roda(t.DemoInstala); else Roda(t.Instala); }), "b_cancelar", (Action)Close); break;
            case "baixar": k = 1; Poe("baixar", Textos.T("baixar"), Textos.T("baixar_d", v[1])); Botoes("b_baixar", (Action)(() => { if (demo) Roda(t.DemoBaixar); else Roda(t.BaixaTudo); }), "b_cancelar", (Action)Close); break;
            case "baixando": inicio = DateTime.Now; frac = mostra = 0; baixado = tudo = retomou = marca = 0; veloc = 0; marcaEm = DateTime.Now; verifica = false; Poe("baixando", null, ""); break;
            case "titulo": verifica = (string)v[1] != "baixando"; tit = Textos.T((string)v[1]); marca = 0; veloc = 0; marcaEm = DateTime.Now; mudou = true; break;
            case "anda": baixado = (long)v[1]; tudo = (long)v[2]; retomou = (long)v[3]; frac = tudo > 0 ? (double)baixado / tudo : 0; break;
            case "driver": k = 1; inicio = null; Poe("driver"); Botoes("b_pagina", (Action)(() => { try { System.Diagnostics.Process.Start(Driver.Pagina).Dispose(); } catch (Exception) { } foco = 1; mudou = true; }), "b_arquivo", (Action)EscolheDriver); break;
            case "instdriver": Poe("driver_inst"); break;
            case "desbloquear": inicio = null; Poe("desbloquear"); Botoes("b_desbloquear", (Action)(() => { if (demo) Trata(new object[] { "fdl" }); else Roda(t.Desbloqueia); }), "b_cancelar", (Action)Close); break;
            case "stock": inicio = null; Poe("stock"); Botoes("b_stock", (Action)(() => { if (demo) Trata(new object[] { "fdl" }); else Roda(t.VoltaStock); }), "b_cancelar", (Action)Close); break;
            case "fdl": inicio = null; Poe("fdl", Textos.T("fdl"), Textos.T("fdl_d")); Botoes("b_fechar", (Action)Close); break;
            case "relogio": inicio = DateTime.Now; frac = mostra = 0; break;
            case "barra": frac = Convert.ToDouble(v[1]); break;
            case "texto": basee = ((string)v[2]).Split('.')[0] + "."; Poe("restaura", (string)v[1], (string)v[2]); break;
            case "depura": k = 0; inicio = null; Poe("depura", Textos.T((string)v[1]), Textos.T((string)v[2])); break;
            case "dica": sub = (string)v[1]; mudou = true; break;
            case "livre": ocupado = false; mudou = true; break;
            case "fim": k = 4; inicio = null; t.Gravou = false; Poe("fim", Textos.T("fim"), v[1] + "\n" + Textos.T((string)v[2])); Botoes("b_concluir", (Action)Close); break;
            case "erro": inicio = null; k = Math.Max(0, k); Poe("erro", Textos.T("parou"), (string)v[1]); if (t.Desbloqueando) Botoes("b_denovo", (Action)(() => Roda(t.Desbloqueia)), "b_fechar", (Action)Close); else if ((bool)v[2] && (demo || t.Emergencia != null)) Botoes("b_restaurar", (Action)Emergencia, "b_fechar", (Action)Close); else if ((bool)v[2]) Botoes("b_stock", (Action)(() => { if (demo) Trata(new object[] { "stock" }); else Roda(t.VoltaStock); }), "b_fechar", (Action)Close); else Botoes("b_denovo", (Action)(() => { if (demo) Roda(t.Demo); else Roda(t.Prepara); }), "b_fechar", (Action)Close); break;
        }
    }
    void EscolheDriver() {
        using (OpenFileDialog d = new OpenFileDialog { Filter = "ZIP|*.zip", Title = "Google USB Driver", InitialDirectory = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads") }) if (d.ShowDialog(this) == DialogResult.OK) { string z = d.FileName; Roda(() => t.PoeDriver(z)); }
    }
    void Emergencia() { frac = mostra = 0; Poe("emergencia", Textos.T("emerg"), Textos.T("emerg_d")); if (demo) Botoes("b_fechar", (Action)Close); else Roda(t.Restaura); }
}
