#!/system/bin/sh
# RetroArch da imagem: permissoes e configuracao inicial. So age enquanto ele nao tem configuracao: a da pessoa nunca e trocada.
# retroarch.cfg traz apenas o que difere do padrao; o resto o proprio RetroArch completa na primeira vez que abre.
P=com.retroarch
B=/data/media/0/Android/data
C=$B/$P/files/retroarch.cfg
[ -d $B ] && [ ! -f $C ] || exit 0
U=$(stat -c %u /data/user/0/$P 2>/dev/null); [ -n "$U" ] || exit 0
# App de sistema nasce sem poder receber o acesso aos arquivos; reinstalar para o usuario (o APK e os dados ficam) libera
case "$(pm path $P </dev/null 2>/dev/null)" in *:/system/app/*)
  dumpsys package $P </dev/null | grep -q 'READ_EXTERNAL_STORAGE: granted=true' || { pm uninstall -k --user 0 $P </dev/null; pm install-existing --user 0 $P </dev/null; };;
esac >/dev/null 2>&1
for X in READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE; do pm grant $P android.permission.$X </dev/null; done >/dev/null 2>&1
appops set $P MANAGE_EXTERNAL_STORAGE allow </dev/null >/dev/null 2>&1   # senao ele abre pedindo acesso aos arquivos
umask 0   # a pasta nasce aberta ao app (chown de pasta pediria regra SELinux nova); outros apps nem a enxergam
[ -d $B/$P ] || mkdir $B/$P
[ -d $B/$P/files ] || mkdir $B/$P/files
cat "${0%/*}/retroarch.cfg" > $C && chown $U:1078 $C && chmod 660 $C   # 1078 = ext_data_rw
