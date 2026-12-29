#!/system/bin/sh
# Parte root do menu de jogo (gbdroid.menu) e do modo jogo. Nada consulta em intervalos: o inotify acorda
# este script quando o app grava um pedido em files/, e o Android avisa pelo log qual app abriu.
PKG=gbdroid.menu
D=/data/user/0/$PKG/files
INI=gbdroid.inicio   # tela inicial de jogos
U=/dev/cpuctl/top-app
G=/sys/class/devfreq/60000000.gpu
R=/dev/gbdroid
export TMPDIR=$R   # a pasta temporaria padrao pertence ao adb
J=/sys/devices/platform/singleadc-joypad
HALL=/sys/devices/platform/gpio-keys/hall_status
PARADO=/data/misc/gbdroid/google-parado
ESPERA_ENTRA=3
ESPERA_SAI=15

modo() { # piso e teto de CPU so do app em primeiro plano; piso e teto da GPU
  # scaling_min/max_freq nao serve: o servico de energia da Unisoc regrava a cada toque.
  # A protecao termica do kernel continua valendo sobre estes valores.
  echo 0 > $U/cpu.uclamp.min; echo $2 > $U/cpu.uclamp.max; echo $1 > $U/cpu.uclamp.min
  echo 384000000 > $G/min_freq; echo $4 > $G/max_freq; echo $3 > $G/min_freq
}
perf() {
  case "$1" in
    eco) modo 0 45 384000000 614400000;;
    auto) modo 15 max 384000000 850000000;;
    max) modo 75 max 768000000 850000000;;
  esac
}

# Suspender = "Forcar parada" do Android; nunca desativar o pacote (poderia apagar a conta do aparelho).
suspende() { # a marca vem antes: se faltar energia no meio, o boot seguinte religa
  touch $PARADO
  for p in com.android.vending com.google.android.gms com.google.android.gsf; do am force-stop $p; done
}
religa() { # mesmo aviso que o Google recebe ao ligar o aparelho
  [ -f $PARADO ] || return 0
  for p in com.google.android.gsf com.google.android.gms com.android.vending; do
    am broadcast --include-stopped-packages -a android.intent.action.BOOT_COMPLETED -p $p >/dev/null 2>&1
  done
  rm -f $PARADO
}
agenda() { # so a ultima decisao vale: quem acordar com a senha trocada desiste
  mkdir -p $R; S="$1 $$ $(cat /proc/sys/kernel/random/uuid)"; echo "$S" > $R/senha
  ( if [ "$1" = suspende ]; then sleep $ESPERA_ENTRA; else sleep $ESPERA_SAI; fi
    [ "$(cat $R/senha)" = "$S" ] && $1 ) </dev/null >/dev/null 2>&1 &
}
aplica() { # $1 pacote: usa o perfil gravado pelo app
  A=0; M=auto; [ -f "$D/j/$1" ] && read -r A M X < "$D/j/$1"
  perf "$M"
  if [ "$A" = 1 ]; then agenda suspende   # sempre: o jogo seguinte pode ter acordado o Google (o melonDS pede uma fonte a ele ao abrir)
  else [ -f $PARADO ] && agenda religa || agenda :; fi
}
solto() { # nada apertado: nem botao (asterisco no getevent), nem direcional
  getevent -p $EV | awk '/\*/{r=1} /^ *(ABS \(0003\): )?00(00|01|10|11) *: value/{v=$0; sub(/.*value /,"",v); if (v+0) r=1} END{exit r}'
}
controle() { # $1 troca ABXY, $2 direcional como analogico; 0 0 volta ao que o usuario deixou no painel
  # O driver faz a troca. Mudar com um botao apertado o deixaria preso no jogo: espera soltar.
  mkdir -p $R; S="$1 $2 $(cat /proc/sys/kernel/random/uuid)"; echo "$S" > $R/controle
  [ "$1$2" = 00 ] && [ ! -f $R/mudado ] && return
  (
    X=0; case "$(settings get system joystick_mode)" in ''|null|0) ;; *) X=1;; esac
    H=0; [ "$(settings get system dpad_to_joystick)" = 1 ] && H=1
    [ "$1" = 1 ] && X=$((1-X)); [ "$2" = 1 ] && H=1
    for e in /dev/input/event*; do getevent -p $e | grep -q '"retrogame_joypad"' && EV=$e; done
    i=0; while [ $i -lt 200 ] && ! solto; do
      sleep 0.05; i=$((i+1)); [ "$(cat $R/controle)" = "$S" ] || exit
    done
    [ "$(cat $R/controle)" = "$S" ] || exit
    [ "$(cat $J/remapkey_xbox_switch)" = $X ] || echo $X > $J/remapkey_xbox_switch
    [ "$(cat $J/remapkey_hat2joy_switch)" = $H ] || echo $H > $J/remapkey_hat2joy_switch
    if [ "$1$2" = 00 ]; then rm -f $R/mudado; else touch $R/mudado; fi
  ) </dev/null >/dev/null 2>&1 &
}
controle_de() { # $1 pacote
  T=0; A=0; [ -f "$D/j/$1" ] && read -r X X T A X < "$D/j/$1"
  [ "$T" = 1 ] || T=0; [ "$A" = 1 ] || A=0
  controle $T $A
}
filtro() { # $1 pacote: camada de imagem do app em primeiro plano; so acorda o menu se ha o que por ou tirar
  F=0; T=3; [ -f "$D/j/$1" ] && read -r X X X X X F T X < "$D/j/$1"
  case "$F" in [1-4]) touch $R/filtro; cala;; *) F=0; [ -f $R/filtro ] || return; rm -f $R/filtro;; esac
  case "$T" in [2-5]) ;; *) T=3;; esac
  am broadcast -n $PKG/.Aviso --ei filtro $F --ei tam $T </dev/null >/dev/null 2>&1
}
tampa_aplica() { # ao fechar: sem arquivo, o relogio cuida da tela; 1 o Android apaga na hora; 2 fica acesa. Ao abrir, sempre acorda e desbloqueia
  x=0; [ -f $D/semrelogio ] && { x=1; read -r x < $D/semrelogio; }
  [ "$x" = 0 ] || [ "$x" = 2 ] && s=0 || s=2
  settings put system slide_down_action $s; settings put system slide_up_action 1
}
relogio() { # tela fechada (hall 1), em qualquer app: relogio; aberta: fecha o relogio
  if [ "$(cat $HALL)" = 1 ]; then
    [ -e $D/semrelogio ] && return
    dumpsys power | grep -q mWakefulness=Awake || return   # nunca acende a tela sozinho
    # como usuario shell (servico do init): aberto pelo root, o Android mostraria antes a tela de abertura do app
    if [ -p $R/shell ]; then echo relogio > $R/shell   # so no modulo de teste, onde o init nao conhece o servico
    else setprop ctl.start gbdroid_relogio || am start -n $PKG/.Relogio; fi && touch $R/relogio
  elif [ -f $R/relogio ]; then
    rm -f $R/relogio
    am broadcast -n $PKG/.Aviso --ez abriu true
  fi
}
giro() { # som ao abrir (hall 0) ou fechar (1) a tela; com a tela ja apagada, fechar nao toca. "cmd activity" responde bem antes do "am"
  [ -e $D/semsons ] && return
  s=abre; [ "$1" = 1 ] && { s=fecha; dumpsys power | grep -q mWakefulness=Awake || return; }
  cmd activity broadcast -n $PKG/.Aviso --es som $s
}
tempo() { read -r t x < /proc/uptime; case "$t" in *.*) t=${t%.*}${t#*.};; esac; }   # centesimos
quadros() { # telas ja mostradas pelo SurfaceFlinger; a mesma conta serve a qualquer jogo
  set -- $(service call SurfaceFlinger 1013); x=${2#*\(}; x=${x%%[!0-9a-fA-F]*}; q=$((0x${x:-0}))
}
zona() { for z in /sys/class/thermal/thermal_zone*; do [ "$(cat $z/type)" = $1 ] && echo $z/temp && return; done; echo /dev/null; }
grau() { t=0; read -r t < $1; t=$((${t:-0}/1000)); }
mede() { # resto do modo completo, sem abrir nenhum programa
  read -r x u1 u2 u3 i1 i2 u4 u5 u6 x < /proc/stat
  i=$((i1+i2)); s=$((u1+u2+u3+u4+u5+u6+i)); C=0
  [ $((s-S0)) -gt 0 ] && C=$(((100*(s-S0-i+I0))/(s-S0))); S0=$s; I0=$i
  TC=0; for z in $ZC; do grau $z; [ $t -gt $TC ] && TC=$t; done
  # GPU: media das amostras do kernel (uma a cada 0,1 s), em relacao ao teto do modo de desempenho atual
  gs=0; gn=0; read -r gm < $G/max_freq
  while read -r x; do case "$x" in *"60000000.gpu freq="*)
    g=${x##*freq=}; g=${g%% *}; x=${x##*load=}; gs=$((gs+x*(g/1000000)/(gm/1000000))); gn=$((gn+1));;
  esac; done < $I/trace; : > $I/trace
  [ $gn -gt 0 ] && gs=$((gs/gn)); [ $gs -gt 100 ] && gs=100
  grau $ZG
  while read -r k v x; do case "$k" in MemTotal:) m=$v;; MemAvailable:) m=$(((m-v)/1024)); break;; esac; done < /proc/meminfo
  W=0; H=0; read -r x < $B/status
  if [ "$x" = Discharging ]; then read -r a < $B/current_now; read -r v < $B/voltage_now; a=$((${a#-}/1000)); W=$((a*(v/1000)/1000))
    # autonomia: carga restante pela corrente media dos ultimos ~30 s (em centesimos de mA)
    [ $mn -lt 30 ] && mn=$((mn+1)); mi=$((mi+(a*100-mi)/mn)); read -r x < $B/charge_now
    [ $mn -ge 5 ] && [ $mi -ge 1000 ] && H=$((x/1000*60/(mi/100)))
  else mn=0; mi=0; fi
  read -r b < $B/capacity
  echo "$C $TC $gs $t $m $W $b $H"
}
monitor() { # $1 1 = FPS, 2 = completo. Uma linha por segundo no cano que o app le; sem app, chama de novo
  B=/sys/class/power_supply/battery; L=/sys/class/backlight/sprd_backlight/brightness
  ZC="$(zona prometheus6-tzone0) $(zona prometheus7-thmzone) $(zona cputop-thmzone)"; ZG=$(zona gpu-thmzone)
  S0=0; I0=0; n=0; mn=0; mi=0; F=$D/medidas
  K=/sys/kernel/tracing/instances; I=$K/gbd${SENHA%%-*}; rmdir $K/gbd* 2>/dev/null
  if [ $1 = 2 ]; then mkdir $I; echo 16 > $I/buffer_size_kb; echo 1 > $I/events/devfreq/devfreq_monitor/enable; fi
  while read -r x < $R/monitor; [ "$x" = "$SENHA" ]; do
    if read -r l < $L; [ "$l" = 0 ]; then sleep 2; continue; fi   # tela apagada: nada a medir
    if [ $((n%10)) = 0 ] && ! pidof $PKG >/dev/null || [ $n = 0 ]; then am broadcast -n $PKG/.Aviso --ez monitor true >/dev/null 2>&1; fi
    n=$((n+1))
    if [ -f $R/relogio ]; then echo oculta >&3; sleep 2; continue; fi
    # o proprio monitor desenha 1 quadro ao receber a linha: a contagem comeca depois dele
    sleep 0.1; quadros; q0=$q; tempo; t0=$t
    sleep 0.85; quadros; tempo; d=$((t-t0)); [ $d -gt 0 ] || d=1
    l=$((((q-q0)*100+d/2)/d)); [ $l -gt 60 ] && l=60   # a tela e de 60 Hz
    [ $1 = 2 ] && { mede > $R/m; read -r x < $R/m; l="$l $x"; }
    read -r x < $R/monitor; [ "$x" = "$SENHA" ] && echo "$l" >&3   # saiu do jogo no meio da medida: nao volta a aparecer
  done
  [ $1 = 2 ] && rmdir $I
}
cala() { # o aviso do Android "Game menu sobrepondo outros apps": o canal so existe depois do primeiro desenho, por isso a espera. Uma vez basta
  [ -f $D/semaviso ] && return
  ( sleep 8; CLASSPATH=/system/app/GBDroidMenu/GBDroidMenu.apk app_process /system/bin gbdroid.menu.Silencio && : > $D/semaviso ) </dev/null >/dev/null 2>&1 &
}
monitor_inicia() { # troca a senha: o anterior termina sozinho e o fim do cano tira o monitor da tela
  mkdir -p $R; SENHA=$(cat /proc/sys/kernel/random/uuid); echo $SENHA > $R/monitor
  # so dentro do jogo; ao sair some na hora (<> nao trava se ninguem estiver lendo)
  [ -f $R/emjogo ] || { [ -p $D/medidas ] && echo oculta 1<>$D/medidas; return; }
  N=0; [ -f $D/monitor ] && read -r N < $D/monitor
  case "$N" in 1|2) ;; *) return;; esac
  F=$D/medidas; rm -f $F; mkfifo $F; chown $(stat -c %u:%u $D) $F; chmod 600 $F; chcon "$(stat -c %C $D)" $F
  ( exec 3<>$F; monitor $N ) </dev/null >/dev/null 2>&1 &
  cala
}
cena() { # $1 pacote em primeiro plano, ou "menu" (o menu rapido, que mostra o monitor nos ajustes dele). Liga e desliga o monitor
  J1=0
  case "$1" in
    menu) J1=1;;
    $PKG|$INI|com.android.launcher3) ;;
    *) [ -f "$D/j/$1" ] && read -r x x x x J1 x < "$D/j/$1"
       AB=; [ -f /data/user/0/$INI/files/aberto ] && read -r AB < /data/user/0/$INI/files/aberto; [ "$AB" = "$1" ] && J1=1;;
  esac
  if [ "$J1" = 1 ]; then [ -f $R/emjogo ] && return; : > $R/emjogo
  else [ -f $R/emjogo ] || return; rm -f $R/emjogo; fi
  monitor_inicia
}
nome_ok() { case "$1" in ''|.*|*[!A-Za-z0-9._]*) return 1;; esac; }

trava() { # modo infantil da tela inicial: sem barra de avisos e sem recentes. Sem a marca, tudo volta
  if [ -e /data/user/0/$INI/files/infantil ]; then cmd statusbar send-disable-flag statusbar-expansion recents notification-peek; touch $R/trava
  elif [ -e $R/trava ]; then cmd statusbar send-disable-flag none; rm -f $R/trava; fi
}

if [ "$1" = watch ]; then
  mkdir -p $R; rm -f $R/trava; trava >/dev/null 2>&1   # ao ligar, antes do primeiro pedido
  while :; do
    set --
    for K in $PKG $INI gbdroid.wizard; do
      I=$(stat -c %u /data/user/0/$K 2>/dev/null) || continue
      F=/data/user/0/$K/files
      [ -d $F ] || { mkdir $F; chown $I:$I $F; chmod 771 $F; restorecon $F; }
      rm -f $F/p[0-9]*; set -- "$@" $F:yy   # o inotifyd nativo ignora a primeira letra
    done
    [ $# -gt 0 ] && /system/bin/inotifyd "$0" "$@"
    sleep 10
  done
fi

if [ "$1" = tampa ]; then # dorme ate o gpio-keys mandar algo (dobradica, Power ou volume)
  mkdir -p $R; rm -f $R/relogio
  for e in /dev/input/event*; do getevent -p $e | grep -q '"gpio-keys"' && EV=$e; done
  [ -n "$EV" ] || exit 1
  H=$(cat $HALL)
  while getevent -qc 1 $EV >/dev/null; do
    N=$(cat $HALL); [ "$N" != "$H" ] && giro "$N" </dev/null >/dev/null 2>&1 &
    sleep 0.3   # o Android gira a tela primeiro
    while N=$(cat $HALL); [ "$N" != "$H" ]; do H=$N; relogio >/dev/null 2>&1; done   # repete se mudou no meio
  done
  exit
fi

wifi_liga() { # so religa o que este servico desligou; a marca sobrevive a uma queda de energia
  [ -f $SEMWIFI ] || return 0
  for i in 1 2 3; do
    setprop ctl.start gbdroid_wifi_liga; sleep 2
    case "$(settings get global wifi_on)" in 1|2) rm -f $SEMWIFI; return;; esac
  done
}
wifi_desliga() {
  [ -e $D/wifisempre ] && return
  [ "$(getprop init.svc.gbdroid_ota)" = running ] && return   # baixando uma atualizacao
  [ "$(settings get global wifi_on)" = 1 ] || return   # desligado pelo usuario: fica como esta
  touch $SEMWIFI; setprop ctl.start gbdroid_wifi_desliga
}
fraca() { # $1: carga. Um som ao cruzar 15% e outro ao cruzar 5%; no carregador ou acima de 20%, arma de novo
  if [ "$1" -gt 20 ] || dumpsys battery | grep -q 'powered: true'; then AVISOU=100; return; fi
  for n in 5 15; do
    if [ "$1" -le $n ] && [ $AVISOU -gt $n ]; then AVISOU=$n; [ -e $D/semsons ] || cmd activity broadcast -n $PKG/.Aviso --es som bateria; return; fi
  done
}
if [ "$1" = repouso ]; then # o Android anota no log quando entra em repouso profundo e quando a tela acende
  SEMWIFI=/data/misc/gbdroid/sem-wifi
  wifi_liga
  while :; do
    # device_idle: [5,...] repouso profundo, [6,...] manutencao, [0,...] em uso ou no carregador; screen_toggled: 0 ou 1; battery_level: [carga,...]
    logcat -b events -v tag -T 1 -s device_idle:I screen_toggled:I battery_level:I 2>/dev/null | { AVISOU=100; while read -r T L; do
      case "$T$L" in *device_idle:"[5,"*) wifi_desliga;; *screen_toggled:1|*device_idle:"[0,"*) wifi_liga;; *battery_level:"["*) L=${L#?}; fraca "${L%%,*}" </dev/null >/dev/null 2>&1;; esac
    done; }
    sleep 5
  done
fi

if [ "$1" = jogo ]; then
  mkdir -p $R
  religa
  rm -f $D/j/*   # reavalia cada app uma vez por boot: pode ter sido atualizado
  appops set $PKG SYSTEM_ALERT_WINDOW allow   # monitor e filtro
  rm -f $R/emjogo; monitor_inicia; tampa_aplica
  : > $D/atual; chown $(stat -c %u:%u $D) $D/atual; chmod 600 $D/atual; chcon "$(stat -c %C $D)" $D/atual   # o menu le daqui o jogo aberto
  ATUAL=; VISTO=
  while :; do
    logcat -b events -v raw -T 1 -s wm_set_resumed_activity:I 2>/dev/null | while read -r L; do
      # so anota e passa adiante: aplicar um perfil demora, e o menu precisa saber ja qual app esta aberto
      P=${L#*,}; P=${P%%/*}
      nome_ok "$P" || continue
      case "$P" in
        $PKG|android|com.android.systemui) ;;
        "$VISTO") ;;
        *) VISTO=$P; echo "$P" > $R/atual; echo "$P" > $D/atual;;
      esac
      case "$L" in *"$PKG/.Menu,"*) echo menu;; *) echo "$P";; esac
    done | while read -r P; do
      case "$P" in
        menu) controle 0 0; cena menu; continue;;
        $PKG) controle 0 0; cena $PKG; continue;;   # no menu, A e B sempre no padrao
        android|com.android.systemui) continue;;
        "$ATUAL") controle_de "$P"; cena "$P"; continue;;
      esac
      ATUAL=$P
      if [ ! -f "$D/j/$P" ]; then
        am broadcast -n $PKG/.Aviso --es avalia "$P" </dev/null >/dev/null 2>&1
      fi
      cena "$P"
      aplica "$P"
      controle_de "$P"
      filtro "$P"
    done
    sleep 5
  done
fi

case "$1 $3" in "y p"[0-9]*) ;; *) exit 0;; esac
read -r CMD ARG < "$2/$3"; rm -f "$2/$3"
case "$CMD" in
  perfil) nome_ok "$ARG" && aplica "$ARG";;
  monitor) monitor_inicia;;
  tampa) tampa_aplica;;
  casa) case "$ARG" in $INI) cmd package set-home-activity $INI/.Inicio;; com.android.launcher3) cmd package set-home-activity com.android.launcher3;; esac >/dev/null 2>&1;;
  rede) am start -n com.android.settings/.SubSettings --es :settings:show_fragment com.android.settings.ResetNetwork >/dev/null 2>&1;;   # tambem pede confirmacao
  fabrica) am start -a com.android.settings.action.FACTORY_RESET >/dev/null 2>&1;;   # a pagina do Android pede a confirmacao
  assistente) pm enable gbdroid.wizard/.Assistente >/dev/null 2>&1; am start -n gbdroid.wizard/.Assistente >/dev/null 2>&1;;   # reabre o assistente sem apagar nada
  padrao) # volta ao assistente: apaga so os dados da tela inicial e do menu; jogos, saves e outros apps ficam
    [ "$ARG" = sim ] || exit 0
    settings delete global gbdroid_padroes; rm -f /data/misc/gbdroid/inicio
    pm enable gbdroid.wizard/.Assistente; pm clear gbdroid.wizard   # ele se desativa ao terminar
    pm clear $INI; pm clear $PKG; sync; svc power reboot;;
  filtro) nome_ok "$ARG" && filtro "$ARG";;
  foto)
    sleep 0.5
    P=/storage/emulated/0/Pictures/Screenshots; F=$P/Screenshot_$(date +%Y%m%d-%H%M%S).png
    mkdir -p $P; screencap -p $F; ok=false; [ -s $F ] && ok=true
    $ok && am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$F >/dev/null 2>&1
    am broadcast -n $PKG/.Aviso --ez ok $ok >/dev/null 2>&1;;
  fechar)
    nome_ok "$ARG" || exit 0
    case "$ARG" in android|$PKG|$INI|com.android.systemui|com.android.launcher3|com.android.phone|com.google.android.gms|helium314.*) exit 0;; esac
    am force-stop "$ARG"
    am broadcast -n $INI/.Aviso --es fechou "$ARG" >/dev/null 2>&1;;
  fecharfora) # a tela inicial saiu da frente logo depois de um jogo: encerra, menos se quem voltou foi o proprio jogo
    nome_ok "$ARG" || exit 0
    case "$ARG" in android|$PKG|$INI|com.android.systemui|com.android.launcher3|com.android.phone|com.google.android.gms|helium314.*) exit 0;; esac
    ( N=0   # em segundo plano: a fila de pedidos nao espera
      while [ $N -lt 30 ]; do
        sleep 1; N=$((N+1))
        P=$(dumpsys activity activities | sed -n 's/^ *\(top\)\{0,1\}ResumedActivity[:=] *ActivityRecord{[^ ]* u[0-9]* \([^/ ]*\)\/.*/\2/p' | head -1)
        case "$P" in
          com.android.launcher3) continue;;   # Recentes: ainda esta escolhendo
          "$ARG") exit 0;;                    # voltou ao jogo
          $INI) dumpsys power | grep -q mWakefulness=Awake && exit 0;;   # a tela inicial cuida dele de novo; se foi a tela que apagou, encerra
        esac
        break
      done
      am force-stop "$ARG"
      am broadcast -n $INI/.Aviso --es fechou "$ARG" --ez fora true ) </dev/null >/dev/null 2>&1 &;;
  volta) # traz o jogo aberto de volta; se ele ja morreu, a tela inicial abre de novo
    nome_ok "$ARG" || exit 0
    A=/system/app/GBDroidInicio/GBDroidInicio.apk   # sempre a da imagem: o SELinux nao deixa ler /data/app
    CLASSPATH=$A app_process /system/bin gbdroid.inicio.Volta "$ARG" >/dev/null 2>&1 \
      || am broadcast -n $INI/.Aviso --es fechou "$ARG" --ez abre true >/dev/null 2>&1;;
  idioma) # assistente inicial: muda o idioma do Android inteiro, como nas Configuracoes
    case "$ARG" in [a-z][a-z]-[A-Z][A-Z]) ;; *) exit 0;; esac
    A=/system/app/GBDroidInicio/GBDroidInicio.apk   # sempre a da imagem: o SELinux nao deixa ler /data/app
    CLASSPATH=$A app_process /system/bin gbdroid.inicio.Idioma "$ARG" >/dev/null 2>&1;;
  fuso) # assistente inicial: o fuso escolhido vale sobre o automatico, como nas Configuracoes
    case "$ARG" in ""|*[!A-Za-z0-9_+/-]*) exit 0;; esac
    settings put global auto_time_zone 0; cmd alarm set-timezone "$ARG" >/dev/null 2>&1;;
  ota) printf '%s\n' "$ARG" > /data/misc/gbdroid/ota-pedido; setprop ctl.start gbdroid_ota;;   # ota.sh confere o pedido; o pacote so vale com a nossa assinatura
  zera) # nova instalacao pelo PC: o proprio Android apaga os dados e reinicia limpo
    [ -n "$ARG" ] && [ "$ARG" = "$(getprop ro.gbdroid.version)" ] || exit 0
    cmd activity broadcast --receiver-foreground -a android.intent.action.MASTER_CLEAR -p android --es android.intent.extra.REASON GBDroid </dev/null >/dev/null 2>&1;;
  otapara) : > $R/ota-para;;
  redes) setprop ctl.start gbdroid_redes;;   # redes.sh responde direto ao assistente
  infantil) trava >/dev/null 2>&1;;
  nucleos) # a tela inicial quer saber quais nucleos do RetroArch existem: a pasta deles so o proprio RetroArch le
    /system/bin/sh "${0%/*}/retro.sh" </dev/null >/dev/null 2>&1   # dados do RetroArch apagados: volta a configuracao inicial
    F=/data/user/0/$INI/files
    for P in com.retroarch com.retroarch.aarch64 com.retroarch.ra32; do
      for X in /data/user/0/$P/cores/*_libretro_android.so; do [ -s "$X" ] && X=${X##*/} && echo "$P:${X%_libretro_android.so}"; done
    done > $F/nucleos.novo
    chown $(stat -c %u:%u $F) $F/nucleos.novo; chmod 600 $F/nucleos.novo; chcon "$(stat -c %C $F)" $F/nucleos.novo; mv -f $F/nucleos.novo $F/nucleos;;
  bios) # BIOS presentes na pasta system do RetroArch (so o menu.sh le); nomes em minusculas, uma por linha
    F=/data/user/0/$INI/files
    for P in com.retroarch com.retroarch.aarch64 com.retroarch.ra32; do
      DIRS="/storage/emulated/0/RetroArch/system /data/user/0/$P/files/system /data/user/0/$P/system"
      for C in /storage/emulated/0/Android/data/$P/files/retroarch.cfg /data/user/0/$P/files/retroarch.cfg; do
        [ -f "$C" ] || continue
        S=$(sed -n 's/^system_directory *= *"\(.*\)"/\1/p' "$C" | head -1)
        [ -n "$S" ] && [ "$S" != default ] && DIRS="$DIRS $S"
        break
      done
      for D in $DIRS; do [ -d "$D" ] || continue; for X in "$D"/*; do [ -f "$X" ] && echo "${X##*/}"; done
        for S in dc kronos; do for X in "$D/$S"/*; do [ -f "$X" ] && echo "$S/${X##*/}"; done; done; done   # Flycast e Kronos procuram em subpastas
    done 2>/dev/null | tr 'A-Z' 'a-z' | sort -u > $F/bios.novo
    chown $(stat -c %u:%u $F) $F/bios.novo; chmod 600 $F/bios.novo; chcon "$(stat -c %C $F)" $F/bios.novo; mv -f $F/bios.novo $F/bios;;
  apagar) [ -f $R/relogio ] && input keyevent KEYCODE_SLEEP;;   # fim dos 30 s do relogio; se a tela abriu, nao
  desligar) svc power shutdown;;
  reiniciar) svc power reboot;;
esac
