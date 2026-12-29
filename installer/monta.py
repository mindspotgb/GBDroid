"""Compila o instalador: um .exe so, com adb e fastboot dentro, usando o compilador do proprio Windows (.NET Framework 4). Uso: monta.py saida.exe pacote.json"""
import json, os, runpy, struct, subprocess, sys, tempfile
from pathlib import Path
from PIL import Image, ImageDraw
AQUI = Path(__file__).resolve().parent; NET = Path(os.environ['WINDIR'])/'Microsoft.NET/Framework64/v4.0.30319'
SDK = Path(os.environ.get('ANDROID_HOME') or Path(os.environ['LOCALAPPDATA'])/'Android/Sdk')/'platform-tools'
LEVA = ('adb.exe', 'fastboot.exe', 'AdbWinApi.dll', 'AdbWinUsbApi.dll')
MANIFESTO = '''<?xml version="1.0" encoding="utf-8"?>
<assembly manifestVersion="1.0" xmlns="urn:schemas-microsoft-com:asm.v1"><assemblyIdentity version="1.0.0.0" name="GBDroid.Installer"/>
<trustInfo xmlns="urn:schemas-microsoft-com:asm.v2"><security><requestedPrivileges xmlns="urn:schemas-microsoft-com:asm.v3"><requestedExecutionLevel level="asInvoker" uiAccess="false"/></requestedPrivileges></security></trustInfo>
<compatibility xmlns="urn:schemas-microsoft-com:compatibility.v1"><application><supportedOS Id="{8e0f7a12-bfb3-4fe8-b9a5-48fd50a15a9a}"/></application></compatibility>
<application xmlns="urn:schemas-microsoft-com:asm.v3"><windowsSettings><dpiAware xmlns="http://schemas.microsoft.com/SMI/2005/WindowsSettings">true</dpiAware></windowsSettings></application></assembly>'''
def textos():
    d = runpy.run_path(str(AQUI/'textos.py')); q = lambda s: '"'+''.join(c if 32 <= ord(c) < 127 and c not in '"\\' else '\\u%04x' % ord(c) for c in s)+'"'
    return 'using System;using System.Collections.Generic;using System.Globalization;\nstatic class Textos {\n static int n;\n static readonly string[] L = {%s};\n static readonly Dictionary<string,string[]> D = new Dictionary<string,string[]> {\n%s\n };\n public static void Escolhe(string l) { n = Math.Max(0, Array.IndexOf(L, l ?? CultureInfo.InstalledUICulture.TwoLetterISOLanguageName)); if (l == null) n = Math.Max(0, Array.IndexOf(L, CultureInfo.CurrentUICulture.TwoLetterISOLanguageName)); }\n public static string T(string k, params object[] a) { string s = D[k][n]; foreach (object x in a) { int i = s.IndexOf("{}"); if (i >= 0) s = s.Substring(0, i) + x + s.Substring(i + 2); } return s; }\n}\n' % (', '.join(map(q, d['LINGUAS'])), ',\n'.join('  {%s, new[] {%s}}' % (q(k), ', '.join(map(q, v))) for k, v in d['TODOS'].items()))
def icone(dest):
    f = Image.open(AQUI/'arte/icone_fundo.png').convert('RGBA'); f.alpha_composite(Image.open(AQUI/'arte/icone_frente.png').convert('RGBA').resize(f.size)); m = f.width//6; f = f.crop((m, m, f.width-m, f.height-m)).resize((1024, 1024), Image.LANCZOS)
    a = Image.new('L', f.size); ImageDraw.Draw(a).rounded_rectangle((0, 0, 1023, 1023), 266, fill=255); f.putalpha(a); f.resize((256, 256), Image.LANCZOS).save(dest, sizes=[(n, n) for n in (16, 24, 32, 48, 64, 128, 256)])
def compila(saida, pacote):
    with tempfile.TemporaryDirectory() as t:
        t = Path(t); v = json.loads(Path(pacote).read_text(encoding='utf-8'))['versao']; v = '.'.join((v.split('.')+['0', '0', '0'])[:4])
        (t/'Textos.cs').write_text(textos(), encoding='utf-8'); (t/'Versao.cs').write_text(f'using System.Reflection;\n[assembly: AssemblyVersion("{v}")]\n[assembly: AssemblyFileVersion("{v}")]\n[assembly: AssemblyCompany("GBDroid")]\n[assembly: AssemblyDescription("Installs and updates GBDroid on the Anbernic RG Rotate")]\n[assembly: AssemblyCopyright("GPL-3.0 - github.com/mindspotgb/GBDroid")]\n', encoding='utf-8'); (t/'app.manifest').write_text(MANIFESTO, encoding='utf-8'); icone(t/'gbdroid.ico')
        r = [f'/resource:{SDK/n},ferramenta.{n}' for n in LEVA]+[f'/resource:{AQUI/"arte/icone_fundo.png"},arte.fundo', f'/resource:{AQUI/"arte/icone_frente.png"},arte.frente', f'/resource:{AQUI/"arte/gbdroid_winusb.inf"},fdlinf', f'/resource:{pacote},pacote']
        p = subprocess.run([str(NET/'csc.exe'), '/nologo', '/target:winexe', '/platform:x64', '/optimize+', '/codepage:65001', f'/out:{saida}', f'/win32icon:{t/"gbdroid.ico"}', f'/win32manifest:{t/"app.manifest"}', '/r:System.Windows.Forms.dll', '/r:System.Drawing.dll', '/r:System.Web.Extensions.dll', '/r:System.Core.dll', '/r:System.Management.dll', '/r:System.IO.Compression.dll', '/r:System.IO.Compression.FileSystem.dll', *r, str(t/'Textos.cs'), str(t/'Versao.cs'), *(str(AQUI/n) for n in ('Aparelho.cs', 'Desbloqueio.cs', 'Pac.cs', 'Fdl.cs', 'FdlCom.cs', 'FdlUsb.cs', 'Driver.cs', 'Baixa.cs', 'Servidor.cs', 'Trabalho.cs', 'Janela.cs'))], capture_output=True, encoding='cp850', errors='replace')
        if p.returncode: sys.exit(p.stdout+p.stderr)
if __name__ == '__main__': s = Path(sys.argv[1]).resolve(); compila(s, Path(sys.argv[2]).resolve()); print(s, s.stat().st_size)
