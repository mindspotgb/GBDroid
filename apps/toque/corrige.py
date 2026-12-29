"""Toque: gt9xx_ts.ko da V1.44 sem a reinicializacao sincrona do painel ao acordar (~200 ms).
Troca um salto condicional em 0xd5a0 e retira a assinatura do modulo, que deixa de valer.
Exige o kernel de src/kernel/boot.py."""
from pathlib import Path
import hashlib
P = Path(__file__).resolve().parent
b = (P/'gt9xx_ts.ko').read_bytes()
assert hashlib.sha256(b).hexdigest() == '2d7e85033a70641ca4191cfb7f74131fda8be9b8b2b1db8bdb474a8d4b36f47b'
assert b.endswith(b'~Module signature appended~\n')
n = len(b)-40-int.from_bytes(b[-32:-28],'big')
b = bytearray(b[:n]); assert b[0xd5a0:0xd5a2] == b'\x61\x01'; b[0xd5a0:0xd5a2] = b'\x41\x06'
assert hashlib.sha256(b).hexdigest() == '9fd87e3fcc985eea410f3e04cd09f24fe33754c8635ca7b095860754b6bc680d'
(P/'gt9xx_ts_fast.ko').write_bytes(b); print('gt9xx_ts_fast.ko', len(b))
