#!/system/bin/sh
export TMPDIR=/dev/gbdroid   # o shell guarda aqui os textos "<<"; a pasta padrao pertence ao adb
# GBDroid: ajustes de cada boot. Roda uma vez, como root no dominio gbdroid; quem inicia e o init (gbdroid.rc).
# Os servicos que ficam ligados (menu, jogo, tampa, guarda) tem entrada propria no init.
MOD=${0%/*}
D=/data/misc/gbdroid
diz() { echo "$(date '+%d/%m %H:%M:%S') $*" >> $D/log; }
echo "GBDroid $(cat "$MOD/versao")" > $D/log
# antes do system_server ler a preferencia
rm -f /data/system_de/0/UsbDeviceManagerPrefs.xml /data/system_de/0/UsbDeviceManagerPrefs.xml.bak
# O Android guarda a ultima posicao da tela e nao le o sensor ao ligar: se ela mudou com o
# aparelho desligado, abria girado. Corrige assim que as configuracoes respondem e no fim do boot.
# O giro pela dobradica fica sempre ligado; o botao que o desligava saiu do painel rapido.
giro() {
  [ "$(settings get system screen_rotation 2>/dev/null)" = 0 ] && settings put system screen_rotation 1
  [ "$(settings get system hall_slide_enable 2>/dev/null)" = 1 ] && [ "$(settings get system screen_rotation 2>/dev/null)" = 1 ] || return 1
  case "$(cat /sys/devices/platform/gpio-keys/hall_status 2>/dev/null)" in 0) o=3;; 1) o=2;; *) return 1;; esac
  [ "$(settings get system default_orientation)" = $o ] || settings put system default_orientation $o
}
( i=0; while [ $i -lt 40 ] && ! giro; do sleep 1; i=$((i+1)); done ) >/dev/null 2>&1 &
while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 1; done

/system/bin/sh "$MOD/padroes.sh" </dev/null >/dev/null 2>&1
/system/bin/sh "$MOD/navegador.sh" </dev/null >/dev/null 2>&1
giro
IME=helium314.keyboard.gbdroid/helium314.keyboard.latin.LatinIME
atual=$(settings get secure default_input_method 2>/dev/null)
if pm path "${IME%%/*}" >/dev/null 2>&1 && ! pm path "${atual%%/*}" >/dev/null 2>&1; then
  ime enable $IME; ime set $IME
fi >/dev/null 2>&1
# O assistente da Anbernic saiu: sem estas marcas o Android fica em modo de primeira configuracao (Home e avisos bloqueados).
# O assistente do GBDroid (gbdroid.inicio) aparece sozinho enquanto nao for concluido.
[ "$(settings get global device_provisioned)" = 1 ] || settings put global device_provisioned 1
[ "$(settings get secure user_setup_complete)" = 1 ] || settings put secure user_setup_complete 1
# Menu de jogo (segurar Power)
appops set gbdroid.menu GET_USAGE_STATS allow >/dev/null 2>&1
# Tela inicial de jogos: acesso a pasta Roms; vira a padrao uma unica vez, para respeitar a escolha do usuario depois
appops set gbdroid.inicio MANAGE_EXTERNAL_STORAGE allow >/dev/null 2>&1
if [ ! -f $D/inicio ]; then NOVO=1
  cmd package set-home-activity gbdroid.inicio/.Inicio >/dev/null 2>&1 && touch $D/inicio && am start -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null 2>&1
fi
setprop gbdroid.pronto 1   # libera menu, jogo, tampa e guarda
# Atualizacao recem-instalada (ou ainda sendo juntada: ha camadas "-base" no sistema): ota.sh termina. Sem nenhuma, o update_engine so ocuparia memoria
if [ -f $D/ota ] || grep -q -e '-base$' /sys/block/dm-*/dm/name 2>/dev/null; then rm -f $D/ota-pedido; setprop ctl.start gbdroid_ota; else setprop ctl.stop update_engine; fi
[ "$(settings get global power_sounds_enabled)" = 0 ] || settings put global power_sounds_enabled 0   # bateria fraca: o som e o nosso (menu.sh)
# Protecao contra roubo do Google (Android 15): num console de jogo so atrapalha (bloqueios por engano e a notificacao de promo). Desligada.
[ "$(settings get secure theft_detection_lock_setting)" = 0 ] || settings put secure theft_detection_lock_setting 0
[ "$(settings get secure theft_protection_default_on)" = 0 ] || settings put secure theft_protection_default_on 0
am broadcast -n gbdroid.menu/.Aviso --es som partida </dev/null >/dev/null 2>&1 &   # som de partida, no volume de midia
# Gasta a primeira tecla do boot, que o Android recebe com horario antigo e ignoraria no Power.
# F9 (67) existe no gpio-keys e o Android so a usa para acender a tela; volume (114) abria o aviso na tela.
for e in /dev/input/event*; do
  getevent -p "$e" 2>/dev/null | grep -q '"gpio-keys"' || continue
  sendevent "$e" 1 67 1; sendevent "$e" 0 0 0
  sendevent "$e" 1 67 0; sendevent "$e" 0 0 0
done
# Tela preta ao acender: o CABC do sprd-drm as vezes zera a luz. Desligar so com a tela acesa,
# senao o driver congela em 0.
if [ "$(settings get global backlight_saving_power)" != 0 ] && dumpsys power | grep -q 'mWakefulness=Awake'; then
  settings put global backlight_saving_power 0
fi
# Acende em ~0,36 s: esperas do painel menores, so na RAM. Se travar, o boot seguinte pula.
if [ -f "$MOD/gbd_painel.ko" ] && [ ! -f "$D/painel-falhou" ] && [ "$(cat /sys/module/module/parameters/sig_enforce 2>/dev/null)" = N ]; then
  touch "$D/painel-falhou"; sync
  if insmod "$MOD/gbd_painel.ko" 2>/dev/null; then PAINEL=ok; else PAINEL=recusado; fi
  rm -f "$D/painel-falhou"; sync
else
  PAINEL=pulado
fi

# 1. D-pad nativo (hardware + Android setting)
if [ -w /sys/devices/platform/singleadc-joypad/remapkey_hat2joy_switch ]; then
  echo 0 > /sys/devices/platform/singleadc-joypad/remapkey_hat2joy_switch
fi
settings put system dpad_to_joystick 0

# 2. Tuning leve de memória e big.LITTLE (preserva schedutil e bateria 2.000 mAh)
echo 100 > /proc/sys/vm/swappiness
echo 80 > /proc/sys/vm/vfs_cache_pressure
if [ -w /dev/cpuset/foreground/cpus ]; then
  echo 0-5 > /dev/cpuset/foreground/cpus
fi

# Alertas de emergencia por telefonia: sem chip, so ocupam memoria (mora num APEX, nao da para tirar da imagem)
pm disable-user --user 0 com.google.android.cellbroadcastreceiver >/dev/null 2>&1

/system/bin/sh "$MOD/guarda.sh" apply

# 6. Touch fast-resume: pula 2 ciclos extras de retry I2C em gtp_i2c_test (-54 a -66 ms no resume)
if [ -f "$MOD/gt9xx_ts_fast.ko" ] && [ "$(cat /sys/module/module/parameters/sig_enforce 2>/dev/null)" = "N" ]; then
  if lsmod | grep -q '^gt9xx_ts '; then
    rmmod gt9xx_ts 2>/dev/null || true
  fi
  if insmod "$MOD/gt9xx_ts_fast.ko" 2>/dev/null; then
    diz "gt9xx_ts_fast loaded"
  else
    insmod /vendor_dlkm/lib/modules/gt9xx_ts.ko 2>/dev/null || true
    diz "gt9xx_ts_fast FAILED, fallback stock"
  fi
fi

# 7. USB MTP automatico (mantem ADB) + evita popup "Use USB for" (BroadcastQueue) + evita MTP duplicado (SID-20001)
i=0
while [ $i -lt 30 ] && ! sm list-volumes 2>/dev/null | grep -q '^emulated;0 mounted'; do sleep 1; i=$((i+1)); done
am start -n com.android.mtp/.ReceiverActivity >/dev/null 2>&1 || true
sleep 1
/system/bin/svc usb setScreenUnlockedFunctions mtp >/dev/null 2>&1 || true
case "$(getprop sys.usb.state)" in
  *mtp*) ;;
  *) /system/bin/svc usb setFunctions mtp >/dev/null 2>&1 || true ;;
esac
diz usb
sleep 2
rm -f /data/system_de/0/UsbDeviceManagerPrefs.xml /data/system_de/0/UsbDeviceManagerPrefs.xml.bak
diz "painel $PAINEL"
/system/bin/sh "$MOD/retro.sh" </dev/null >/dev/null 2>&1; diz "retroarch $?"
# Primeira vez do GBDroid: sai a organizacao de icones herdada da Anbernic, e o Launcher cria a nossa (src/inicializador)
[ "$NOVO" = 1 ] && pm clear com.android.launcher3 >/dev/null 2>&1
# Sobras do Android original, uma vez por aparelho: limpa.sh cuida do armazenamento; aqui, as bibliotecas de apps que sairam
if [ ! -f $D/limpo-2 ]; then
  setprop ctl.start gbdroid_limpa
  ( cd /data/app-lib && find . -type f -exec rm -f {} + ) 2>/dev/null   # as pastas vazias ficam: apaga-las pediria regra SELinux nova
  i=0; while [ $i -lt 120 ] && [ "$(getprop debug.gbdroid.limpa)" != ok ]; do sleep 1; i=$((i+1)); done
  if [ $i -lt 120 ]; then touch $D/limpo-2; diz limpo; else diz "limpeza nao terminou"; fi   # sem a marca, tenta no proximo boot
fi
# O Google Play regrava os ajustes pouco depois do boot
sleep 35
/system/bin/sh "$MOD/guarda.sh" apply
diz fim
