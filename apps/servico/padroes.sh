#!/system/bin/sh
export TMPDIR=/dev/gbdroid   # o shell guarda aqui os textos "<<"; a pasta padrao pertence ao adb
# Ajustes de fabrica do GBDroid. Rodam uma vez por aparelho zerado: a marca mora nas proprias configuracoes,
# entao some junto com elas. Depois disso, o que o usuario mudar nunca e desfeito.
V=1
# So age com resposta clara: "null" e nunca rodou. Sem resposta (servico fora do ar), nao toca em nada.
case "$(settings get global gbdroid_padroes 2>/dev/null)" in null) ;; *) exit 0;; esac
s() { settings put "$@"; }

# Botoes do painel rapido
s secure sysui_qs_tiles 'internet,bt,jokstick,dpadtojoystick,night,custom(gbdroid.menu/.TileWifi),custom(gbdroid.menu/.TileRelogio),airplane,screenrecord'
s system status_bar_show_battery_percent 1

# Silencio: sem avisos sobre o jogo, sem sons de toque, bloqueio, cabo, discagem e notificacao
s global heads_up_notifications_enabled 0
s global wifi_networks_available_notification_on 0
s secure notification_bubbles 0
s secure charging_sounds_enabled 0
s system sound_effects_enabled 0
s system lockscreen_sounds_enabled 0
s system dtmf_tone 0
s system notification_sound ''

# Tela: tema escuro, sem protetor de tela, sem tela de bloqueio, giro pela dobradica
s secure ui_night_mode 2
cmd uimode night yes
s secure screensaver_enabled 0
s secure screensaver_activate_on_dock 0   # sem o relogio de carga (deskclock) ao ligar no cabo
locksettings set-disabled true
# Sem camera: apertar Power duas vezes so liga e desliga a tela. Levantar o console nao acende
s secure camera_double_tap_power_gesture_disabled 1
s secure doze_pulse_on_pick_up 0
s system hall_slide_enable 1
s system screen_rotation 1
# O aparelho nao tem sensor de luz: o brilho automatico so atrapalharia o ajuste do menu
s system screen_brightness_mode 0

# Radios que ficam ligados a toa: ligam pelo painel rapido quando precisar
svc bluetooth disable
cmd location set-location-enabled false
s global wifi_scan_always_enabled 0
s global wifi_wakeup_enabled 0

# Play Protect sem verificar apps. Religa em Play Store > perfil > Play Protect
s global package_verifier_user_consent -1

# Sem aviso de "permissoes removidas por nao uso" do gerenciador de arquivos (app do sistema, num aparelho zerado)
cmd appops set com.android.documentsui AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore >/dev/null 2>&1

s global gbdroid_padroes $V
