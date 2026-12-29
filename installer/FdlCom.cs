// Cano FDL pelo driver COM da Unisoc (sprdvcom), assinado pela Microsoft. O PC o obtem do UnisocTools
// oficial (nada e redistribuido no nosso .exe). Provado no aparelho em 24/12 (leitura do SPL/U-Boot).
// O protocolo e o mesmo do FdlUsb; muda so o transporte (SerialPort em vez de WinUSB).
using System;
using System.IO;
using System.IO.Ports;
using System.Management;
using System.Text.RegularExpressions;
using System.Threading;

class FdlCom : ICano, IDisposable {
    SerialPort sp;

    /// A porta COM do aparelho em modo FDL (1782:4D00), ou nulo se o driver nao estiver presente.
    public static string Porta() {
        try {
            using (ManagementObjectSearcher s = new ManagementObjectSearcher("SELECT Name FROM Win32_PnPEntity WHERE DeviceID LIKE 'USB\\\\VID_1782&PID_4D00%'"))
                foreach (ManagementObject o in s.Get()) { string n = (string)o["Name"]; Match m = Regex.Match(n ?? "", @"\((COM\d+)\)"); if (m.Success) return m.Groups[1].Value; }
        } catch (ManagementException) { }
        return null;
    }

    public FdlCom(int esperaMs) {
        string p = null; DateTime fim = DateTime.UtcNow.AddMilliseconds(esperaMs);
        while (p == null && DateTime.UtcNow < fim) { p = Porta(); if (p == null) Thread.Sleep(200); }
        if (p == null) throw new Falha(Textos.T("x_sumiu"));
        sp = new SerialPort(p, 115200) { ReadTimeout = 200, WriteTimeout = 4000, ReadBufferSize = 1 << 20 };
        sp.Open(); try { sp.DiscardInBuffer(); sp.DiscardOutBuffer(); } catch (Exception) { } Thread.Sleep(120);
    }

    public void Escreve(byte[] b) { sp.Write(b, 0, b.Length); }
    // o SerialPort do .NET sinaliza o timeout de leitura com varias excecoes; todas valem "sem dados agora"
    public int Le(byte[] buf, int off, int n, int ms) { sp.ReadTimeout = Math.Max(1, ms); try { return sp.Read(buf, off, n); } catch (TimeoutException) { return 0; } catch (IOException) { return 0; } catch (InvalidOperationException) { return 0; } }
    public void Dispose() { try { if (sp != null) sp.Close(); } catch (Exception) { } }
}
