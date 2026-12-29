#!/system/bin/sh
# Redes Wi-Fi por perto, para o assistente (gbdroid.wizard). Roda como usuario shell (init, gbdroid_redes): so ele le a lista
# com a localizacao desligada. Manda por aviso, que o assistente so aceita de quem tem DUMP: nada fica em arquivo.
manda() {
  am broadcast -a gbdroid.wizard.REDES -p gbdroid.wizard --ez fim $1 --es atual "$(cmd wifi status 2>/dev/null | grep -m1 'connected to')" --es lista "$(cmd wifi list-scan-results 2>/dev/null | head -n 80)"
}
case "$(cmd wifi status 2>/dev/null | head -n 1)" in *disabled*) svc wifi enable; sleep 3;; esac
manda false   # as que o Android ja conhece aparecem na hora
cmd wifi start-scan; sleep 4
manda true
