#!/system/bin/sh
# Sobras do Android original no armazenamento: a stock copia para la, na primeira vez que liga, os arquivos dos apps que o GBDroid
# nao tem. Roda uma vez por aparelho (inicia.sh), como usuario shell (init, gbdroid_limpa): e quem alcanca Android/data.
# Dos emuladores, so sai o arquivo identico ao de fabrica (fabrica.txt): save, jogo ou ajuste da pessoa fica, e a pasta dele tambem.
MOD=${0%/*}
cd "${1:-/sdcard/}" || exit 1
A=Android/data
tem() { pm list packages </dev/null 2>/dev/null | grep -qiE "$1"; }   # emulador instalado hoje: a pasta e dele

# da Anbernic: temas, assistente, atualizador e registros
DELA="RG_launcher AnbernicAi SampleAi mapKey.txt iport_log.txt $A/com.ylm.setupwizard $A/com.abupdate.fota_demo_iot"
rm -rf $DELA

# Sem "<<" aqui: ao ligar, o usuario shell nao tem onde gravar o texto temporario, e o laco nem comecava (0.10.38).
pasta() { # $1 apps que usam a pasta, $2 pasta
  [ -d "$2" ] && ! tem "$1" || return 0
  find "$2" -type f -exec md5sum {} + 2>/dev/null | grep -xFf "$MOD/fabrica.txt" | cut -c35- | while IFS= read -r F; do rm -f "$F"; done
  [ -n "$(find "$2" -type f ! -name .nomedia | head -n 1)" ] || find "$2" -type f -exec rm -f {} +   # so restou o marcador do Android
  find "$2" -depth -type d -exec rmdir {} + 2>/dev/null
}
pasta 'drastic' DraStic
pasta 'citra|lime3ds' 3DS
pasta '^$' RetroArch/shaders     # filtros e molduras da Anbernic: o RetroArch usa os dele, na pasta interna ('^$' = nenhum app)
pasta '^$' RetroArch/overlays
pasta '^$' RetroArch/system      # BIOS que vieram da Anbernic; a que a pessoa colocou fica
pasta 'ppsspp' PSP
pasta 'duckstation' duckstation
pasta 'redream' io.recompiled.redream
pasta 'dolphinemu.mmjr' mmjr-revamp
pasta 'mupen64plus' mupen64plus
pasta 'yabause|yabasan' yabause
pasta 'com.github.stenzek.duckstation' Android/data/com.github.stenzek.duckstation
pasta 'com.retroarch.aarch64' Android/data/com.retroarch.aarch64
pasta 'io.recompiled.redream' Android/data/io.recompiled.redream
pasta 'org.citra.emu' Android/data/org.citra.emu
pasta 'org.dolphinemu.dolphinemu' Android/data/org.dolphinemu.dolphinemu
pasta 'org.devmiyax.yabasanshioro2.pro' Android/data/org.devmiyax.yabasanshioro2.pro
pasta 'xyz.aethersx2.android' Android/data/xyz.aethersx2.android

# Registros e dados internos dos apps que a imagem nao traz. O pm apaga tambem Android/data/<app>: se sobrou algo la, e da pessoa.
for P in cm.aptoide.pt com.PceEmu com.android.chrome com.dsemu.drastic com.explusalpha.GbaEmu com.explusalpha.GbcEmu com.explusalpha.MdEmu \
  com.explusalpha.MsxEmu com.explusalpha.NeoEmu com.explusalpha.NesEmu com.explusalpha.NgpEmu com.explusalpha.Snes9xPlus com.fishstix.dosbox \
  com.flycast.emulator com.github.stenzek.duckstation com.hornwerk.casseoplayer.pack.chrome com.hornwerk.casseoplayer.pack.eighties \
  com.hornwerk.casseoplayer.pack.metal com.hornwerk.casseoplayer.pack.nineties com.hornwerk.casseoplayer.pack.rarities \
  com.hornwerk.casseoplayer.pack.seventies com.hornwerk.casseoplayer.pack.uniques com.hornwerk.compactcassetteplayer com.limelight \
  com.migu.miguplay com.retroarch.aarch64 io.github.lime3ds.android io.recompiled.redream org.citra.emu org.devmiyax.yabasanshioro2.pro \
  org.dolphinemu.dolphinemu org.dolphinemu.mmjr org.easyrpg.player org.mupen64plusae.v3.fzurita.pro org.openbor.engine org.ppsspp.ppsspp xyz.aethersx2.android; do
  pm path $P >/dev/null 2>&1 && continue
  [ -d "$A/$P" ] && continue
  pm list packages -u 2>/dev/null | grep -qx "package:$P" && pm uninstall $P >/dev/null 2>&1
done
# Ao ligar, o Android le as fotos dos temas enquanto elas saem, e um arquivo podia escapar: confere e repete
N=0; while [ -n "$(ls -d $DELA 2>/dev/null)" ]; do N=$((N+1)); [ $N -le 10 ] || exit 1; rm -rf $DELA; sleep 1; done
setprop debug.gbdroid.limpa ok
