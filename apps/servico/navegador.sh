#!/system/bin/sh
export TMPDIR=/dev/gbdroid   # o shell guarda aqui os textos "<<"; a pasta padrao pertence ao adb
# Fulguris: a chave "Ad blocker" da introducao grava pref_key_content_control, mas o bloqueador le AdBlock.
# Liga os dois (a introducao mostra o segundo) antes do primeiro uso; se o app ja tem preferencias, a escolha e do usuario.
P=net.slions.fulguris.full.fdroid
D=/data/data/$P
F=$D/shared_prefs/${P}_preferences.xml
[ -d $D ] && [ ! -e $F ] || exit 0
[ -L $D/shared_prefs ] || [ -L $F ] && exit 1   # a pasta e do navegador: um atalho levaria o root para fora dela
u=$(stat -c %u $D); c=$(stat -c %C $D)
[ "${u:-0}" -ge 10000 ] || exit 1
mkdir -p $D/shared_prefs
cat > $F <<'X'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="AdBlock" value="true" />
    <boolean name="pref_key_content_control" value="true" />
</map>
X
[ -s $F ] || { rm -f $F; exit 1; }   # vazio seria pior que nenhum: valeria como escolha do usuario
chown -h $u:$u $D/shared_prefs $F
chmod 771 $D/shared_prefs; chmod 660 $F
chcon -h "$c" $D/shared_prefs $F
