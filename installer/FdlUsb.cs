// Cano WinUSB real para o modo FDL (1782:4D00). Usa o winusb.sys do Windows (via o nosso INF), sem
// driver de terceiros. Acha o aparelho pela interface declarada no INF, abre e fala pelos endpoints
// bulk. NAO testavel sem o aparelho em modo FDL: so entra em uso no fluxo real de desbloqueio/volta.
using System;
using System.Runtime.InteropServices;

class FdlUsb : ICano, IDisposable {
    // a mesma GUID de interface do gbdroid_winusb.inf
    static readonly Guid IFACE = new Guid("B9E0A1C4-7F3D-45A6-9C21-6E8D4F2B1A70");
    IntPtr arquivo = (IntPtr)(-1), winusb = IntPtr.Zero; byte epIn, epOut;

    public static bool Presente() { string p = Caminho(); return p != null; }

    /// Abre o aparelho em FDL. Lanca Falha se nao aparecer no tempo dado.
    public FdlUsb(int esperaMs) {
        string caminho = null; DateTime fim = DateTime.UtcNow.AddMilliseconds(esperaMs);
        while (caminho == null && DateTime.UtcNow < fim) { caminho = Caminho(); if (caminho == null) System.Threading.Thread.Sleep(150); }
        if (caminho == null) throw new Falha(Textos.T("x_sumiu"));
        arquivo = CreateFile(caminho, 0xC0000000, 3, IntPtr.Zero, 3, 0x40000000, IntPtr.Zero);
        if (arquivo == (IntPtr)(-1)) throw new Falha(Textos.T("x_sumiu"));
        if (!WinUsb_Initialize(arquivo, out winusb)) throw new Falha(Textos.T("x_sumiu"));
        AchaEndpoints();
        uint tmo = 8000; WinUsb_SetPipePolicy(winusb, epIn, 0x03, 4, ref tmo);   // PIPE_TRANSFER_TIMEOUT na leitura
    }

    void AchaEndpoints() {
        USB_INTERFACE_DESCRIPTOR d; if (!WinUsb_QueryInterfaceSettings(winusb, 0, out d)) throw new Falha(Textos.T("x_sumiu"));
        bool achouIn = false, achouOut = false;
        for (byte i = 0; i < d.bNumEndpoints; i++) {
            WINUSB_PIPE_INFORMATION pi; if (!WinUsb_QueryPipe(winusb, 0, i, out pi)) continue;
            if (pi.PipeType != 2) continue;                        // 2 = bulk
            if ((pi.PipeId & 0x80) != 0) { epIn = pi.PipeId; achouIn = true; } else { epOut = pi.PipeId; achouOut = true; }
        }
        if (!achouIn || !achouOut) throw new Falha(Textos.T("x_sumiu"));
    }

    public void Escreve(byte[] b) {
        int enviado = 0; while (enviado < b.Length) { uint fez; byte[] p = b; if (enviado > 0) { p = new byte[b.Length - enviado]; Array.Copy(b, enviado, p, 0, p.Length); }
            if (!WinUsb_WritePipe(winusb, epOut, p, (uint)p.Length, out fez, IntPtr.Zero)) throw new Falha(Textos.T("x_sumiu")); enviado += (int)fez; }
    }
    public int Le(byte[] buf, int off, int n, int ms) {
        byte[] tmp = new byte[n]; uint fez;
        if (!WinUsb_ReadPipe(winusb, epIn, tmp, (uint)n, out fez, IntPtr.Zero)) return 0;
        Array.Copy(tmp, 0, buf, off, (int)fez); return (int)fez;
    }

    static string Caminho() {
        Guid g = IFACE; IntPtr set = SetupDiGetClassDevs(ref g, IntPtr.Zero, IntPtr.Zero, 0x12);   // PRESENT|DEVICEINTERFACE
        if (set == (IntPtr)(-1)) return null;
        try {
            SP_DEVICE_INTERFACE_DATA ia = new SP_DEVICE_INTERFACE_DATA(); ia.cbSize = (uint)Marshal.SizeOf(ia);
            if (!SetupDiEnumDeviceInterfaces(set, IntPtr.Zero, ref g, 0, ref ia)) return null;
            uint need = 0; SetupDiGetDeviceInterfaceDetail(set, ref ia, IntPtr.Zero, 0, out need, IntPtr.Zero);
            IntPtr det = Marshal.AllocHGlobal((int)need);
            try {
                Marshal.WriteInt32(det, IntPtr.Size == 8 ? 8 : 6);   // cbSize do SP_DEVICE_INTERFACE_DETAIL_DATA
                if (!SetupDiGetDeviceInterfaceDetail(set, ref ia, det, need, out need, IntPtr.Zero)) return null;
                return Marshal.PtrToStringAuto((IntPtr)((long)det + 4));
            } finally { Marshal.FreeHGlobal(det); }
        } finally { SetupDiDestroyDeviceInfoList(set); }
    }

    public void Dispose() {
        if (winusb != IntPtr.Zero) { WinUsb_Free(winusb); winusb = IntPtr.Zero; }
        if (arquivo != (IntPtr)(-1)) { CloseHandle(arquivo); arquivo = (IntPtr)(-1); }
    }

    // ---- P/Invoke ----
    [StructLayout(LayoutKind.Sequential)] struct SP_DEVICE_INTERFACE_DATA { public uint cbSize; public Guid InterfaceClassGuid; public uint Flags; public IntPtr Reserved; }
    [StructLayout(LayoutKind.Sequential)] struct USB_INTERFACE_DESCRIPTOR { public byte bLength, bDescriptorType, bInterfaceNumber, bAlternateSetting, bNumEndpoints, bInterfaceClass, bInterfaceSubClass, bInterfaceProtocol, iInterface; }
    [StructLayout(LayoutKind.Sequential)] struct WINUSB_PIPE_INFORMATION { public int PipeType; public byte PipeId; public ushort MaximumPacketSize; public byte Interval; }

    [DllImport("setupapi.dll", CharSet = CharSet.Auto)] static extern IntPtr SetupDiGetClassDevs(ref Guid g, IntPtr enumerator, IntPtr hwnd, uint flags);
    [DllImport("setupapi.dll")] static extern bool SetupDiEnumDeviceInterfaces(IntPtr set, IntPtr dev, ref Guid g, uint i, ref SP_DEVICE_INTERFACE_DATA ia);
    [DllImport("setupapi.dll", CharSet = CharSet.Auto)] static extern bool SetupDiGetDeviceInterfaceDetail(IntPtr set, ref SP_DEVICE_INTERFACE_DATA ia, IntPtr det, uint size, out uint need, IntPtr dev);
    [DllImport("setupapi.dll")] static extern bool SetupDiDestroyDeviceInfoList(IntPtr set);
    [DllImport("kernel32.dll", CharSet = CharSet.Auto)] static extern IntPtr CreateFile(string n, uint acesso, uint share, IntPtr sec, uint cria, uint flags, IntPtr tmpl);
    [DllImport("kernel32.dll")] static extern bool CloseHandle(IntPtr h);
    [DllImport("winusb.dll")] static extern bool WinUsb_Initialize(IntPtr dev, out IntPtr h);
    [DllImport("winusb.dll")] static extern bool WinUsb_Free(IntPtr h);
    [DllImport("winusb.dll")] static extern bool WinUsb_QueryInterfaceSettings(IntPtr h, byte alt, out USB_INTERFACE_DESCRIPTOR d);
    [DllImport("winusb.dll")] static extern bool WinUsb_QueryPipe(IntPtr h, byte alt, byte idx, out WINUSB_PIPE_INFORMATION pi);
    [DllImport("winusb.dll")] static extern bool WinUsb_SetPipePolicy(IntPtr h, byte pipe, uint tipo, uint tam, ref uint valor);
    [DllImport("winusb.dll")] static extern bool WinUsb_ReadPipe(IntPtr h, byte pipe, byte[] buf, uint tam, out uint fez, IntPtr ov);
    [DllImport("winusb.dll")] static extern bool WinUsb_WritePipe(IntPtr h, byte pipe, byte[] buf, uint tam, out uint fez, IntPtr ov);
}
