// Entrega um arquivo so, deste PC para o Rotate, pelo cabo (adb reverse). Aceita Range: o Android continua de onde parou.
using System;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;

class Servidor : IDisposable {
    readonly TcpListener l = new TcpListener(IPAddress.Loopback, 0); readonly string arq, nome; volatile bool fim;
    public int Porta { get { return ((IPEndPoint)l.LocalEndpoint).Port; } }
    public Servidor(string arquivo) { arq = arquivo; nome = "/" + Path.GetFileName(arquivo); l.Start(); new Thread(Ouve) { IsBackground = true }.Start(); }
    void Ouve() { while (!fim) try { TcpClient c = l.AcceptTcpClient(); new Thread(() => { try { using (c) Atende(c); } catch (IOException) { } catch (SocketException) { } }) { IsBackground = true }.Start(); } catch (SocketException) { if (fim) return; } catch (ObjectDisposedException) { return; } }
    void Atende(TcpClient c) {
        c.ReceiveTimeout = 30000; c.SendTimeout = 0; NetworkStream s = c.GetStream(); StringBuilder p = new StringBuilder();   // sem prazo no envio: durante um jogo o Rotate pausa
        while (!p.ToString().EndsWith("\r\n\r\n")) { int b = s.ReadByte(); if (b < 0 || p.Length > 16384) return; p.Append((char)b); }
        string t = p.ToString(); bool so = t.StartsWith("HEAD "); long n = new FileInfo(arq).Length, i = 0, f = n - 1;
        if (!so && !t.StartsWith("GET ") || t.Split(' ')[1] != nome) { Manda(s, "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"); return; }
        Match r = Regex.Match(t, @"\r\nRange: *bytes=(\d+)-(\d*)", RegexOptions.IgnoreCase); if (r.Success) { i = long.Parse(r.Groups[1].Value); if (r.Groups[2].Value != "") f = Math.Min(f, long.Parse(r.Groups[2].Value)); }
        if (i > f) { Manda(s, "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + n + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"); return; }
        Manda(s, (r.Success ? "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes " + i + "-" + f + "/" + n : "HTTP/1.1 200 OK") + "\r\nContent-Type: application/octet-stream\r\nAccept-Ranges: bytes\r\nContent-Length: " + (f - i + 1) + "\r\nConnection: close\r\n\r\n"); if (so) return;
        using (FileStream a = new FileStream(arq, FileMode.Open, FileAccess.Read, FileShare.Read, 1 << 16)) { a.Position = i; byte[] b = new byte[1 << 16]; for (long falta = f - i + 1; falta > 0; ) { int k = a.Read(b, 0, (int)Math.Min(b.Length, falta)); if (k <= 0) return; s.Write(b, 0, k); falta -= k; } }
    }
    static void Manda(Stream s, string t) { byte[] b = Encoding.ASCII.GetBytes(t); s.Write(b, 0, b.Length); }
    public void Dispose() { fim = true; l.Stop(); }
}
