#!/system/bin/sh
# Atualizacao pelo proprio Rotate (init, gbdroid_ota). O update_engine do Android grava a versao nova no lado que nao esta em uso;
# se ela nao ligar, o bootloader volta sozinho para esta. Pedido do menu.sh: "versao endereco bytes hash_meta bytes_meta hash".
# A tela (gbdroid.menu.Atualiza) e o instalador do PC leem o andamento em debug.gbdroid.ota: "estado porcento versao [erro]".
D=/data/misc/gbdroid; R=/dev/gbdroid; export TMPDIR=$R
N=/dev/block/by-name; E=/dev/block/mmcblk0boot
V=-
diz() { echo "$(date '+%d/%m %H:%M:%S') ota $*" >> $D/log; }
est() { setprop debug.gbdroid.ota "$*"; }
erro() { diz "erro $1"; est "erro 0 $V $1"; }
motor() { CLASSPATH=/system/app/GBDroidMenu/GBDroidMenu.apk app_process /system/bin gbdroid.menu.Ota "$@" >/dev/null 2>&1; }
# O que o GBDroid nao muda (bootloader, modem, dtbo): o lado novo recebe uma copia do que ja funciona neste aparelho, inclusive o desbloqueio
IGUAIS="uboot sml trustos teecfg vendor_boot dtbo dtb init_boot vbmeta_odm hypervsior avbmeta_rs common_rs1 common_rs2 gnssmodem wcnmodem
 l_modem l_deltanv l_gdsp l_ldsp l_cdsp l_agdsp pm_sys l_fixnv1 l_fixnv2"
copia() {
  local a b p
  for p in $IGUAIS; do
    a=$N/$p$1; b=$N/$p$2; [ -e $a ] && [ -e $b ] || { diz "sem $p"; return 1; }
    cmp -s $a $b && continue
    dd if=$a of=$b bs=1M conv=notrunc,fsync 2>/dev/null || { diz "gravacao de $p"; return 1; }
    cmp -s $a $b || { diz "copia de $p"; return 1; }
  done
}
instala() {
  read -r V U T MH MB H X < $D/ota-pedido; rm -f $D/ota-pedido $R/ota-para
  case "$V$T$MB" in ''|*[!0-9.]*) V=-; erro pedido; return;; esac
  case "$U" in https://github.com/mindspotgb/GBDroid/releases/download/*|http://127.0.0.1:*) ;; *) erro pedido; return;; esac
  est "prepara 0 $V"; diz "pedido $V"
  read -r c < /sys/class/power_supply/battery/capacity; read -r s < /sys/class/power_supply/battery/status
  [ "$s" = Discharging ] && [ "$c" -lt 30 ] && { erro bateria; return; }
  case "$(getprop ro.boot.slot_suffix)" in _a) a=_a; b=_b;; _b) a=_b; b=_a;; *) erro lado; return;; esac
  setprop ctl.start update_engine
  motor limpa || { erro anterior; return; }
  # Ao trocar de lado o Android passa a partida para o carregador reserva: so segue se ele for igual ao principal
  cmp -s ${E}0 ${E}1 || { erro carregador; return; }
  copia $a $b || { erro copia; return; }
  motor instala "$V" "$U" "$T" "$MH" "$MB" "$H"; r=$?
  case $r in 0) echo "$V $b" > $D/ota; sync; diz "pronto $V"; est "pronto 100 $V";; 3) diz cancelado; est "nada 0 -";; *) erro "$(getprop debug.gbdroid.otaerro)";; esac
}
depois() { # primeira vez que liga depois de atualizar: junta o que mudou ao sistema e libera o outro lado
  V=-; b=; [ -f $D/ota ] && read -r V b < $D/ota && b=_${b##*_}
  if [ -n "$b" ] && [ "$b" != "$(getprop ro.boot.slot_suffix)" ]; then diz "voltou de $V"; est "voltou 0 $V"; rm -f $D/ota; setprop ctl.stop update_engine; return; fi
  est "junta 0 $V"; setprop ctl.start update_engine
  if motor limpa; then diz "aplicado $V"; est "aplicado 100 $V"; rm -f $D/ota; setprop ctl.stop update_engine; else erro junta; fi   # sem terminar, tenta no proximo boot
}
echo gbdroid_ota > /sys/power/wake_lock
if [ -f $D/ota-pedido ]; then while [ -f $D/ota-pedido ]; do instala; done; else depois; fi
echo gbdroid_ota > /sys/power/wake_unlock
