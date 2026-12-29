#!/system/bin/sh
export TMPDIR=/dev/gbdroid   # o shell guarda aqui os textos "<<"; a pasta padrao pertence ao adb
# Mantem os ajustes de memoria e de repouso quando o Google os regrava. O inotifyd acorda; nada consulta em intervalos.
MOD=${0%/*}
if [ "$1" = watch ]; then
  exec /system/bin/inotifyd "$MOD/guarda.sh" /data/system/users/0:yy
fi
case "$3" in settings_config.xml) sleep 2;; *) [ "$1" = apply ] || exit 0;; esac
[ "$(getprop sys.boot_completed)" = 1 ] || exit 0
[ "$(getprop ro.product.model)" = 'RG Rotate' ] || exit 1
disabled=$(pm list packages -d --user 0) || exit 1
installed=$(pm list packages --user 0) || exit 1
case "$installed" in *package:android*) ;; *) exit 1;; esac
has() { echo "$disabled" | grep -Fxq "package:$1" || ! echo "$installed" | grep -Fxq "package:$1"; }
has com.ylm.magicwallpaper1 && has com.android.smspush && has com.google.android.tts || exit 0
cache=24
freeze=120000
if has com.android.vending || has com.google.android.gms || has com.google.android.gsf; then
  has com.android.vending && has com.google.android.gms && has com.google.android.gsf || exit 0
  cache=16
  freeze=60000
fi
changes=0
ensure() {
  case "
$values
" in *"
$1=$2
"*) return;; esac
  device_config put "$ns" "$1" "$2" || return 1
  changes=$((changes+1))
}
ns=activity_manager
values=$(device_config list "$ns") || exit 1
ensure max_cached_processes "$cache"
ns=activity_manager_native_boot
values=$(device_config list "$ns") || exit 1
ensure freeze_debounce_timeout "$freeze"
ns=device_idle
values=$(device_config list "$ns") || exit 1
ensure light_after_inactive_to 30000
ensure light_pre_idle_to 60000
ensure inactive_to 120000
ensure sensing_to 0
ensure locating_to 0
ensure motion_inactive_to 60000
ensure idle_after_inactive_to 120000
ensure quick_doze_delay_to 30000
ensure wait_for_unlock false
if [ "$changes" -gt 0 ]; then
  echo "$(date) cache=$cache writes=$changes" > /data/misc/gbdroid/ultimo-reparo
fi
