"""Audio USB-C: impede o HAL da Unisoc de ligar o offload USB, que deixa muitos fones e DACs mudos.
Correcao da GammaOS 1.4.1; descoberta original de PPDeluXe (github.com/PPDeluXe1).
As duas funcoes passam a responder "sem offload" e o Android usa o caminho USB generico."""
from pathlib import Path
import hashlib
D = Path(__file__).resolve().parents[2]/'out/audiousb'
TROCAS = {0x3b0f4: ('2de9f04f85b004468f48', '002180f8f81700207047'),   # check_supprot_typec_offload
          0x3b43c: ('2de9f04f85b00446b048', '002180f8f91700207047')}   # check_supprot_typec_record
def corrige(o):
    assert hashlib.md5(o).hexdigest() == 'd8b478ce45e18249623d97ee3d16ed0f', 'HAL de outra versao'
    b = bytearray(o)
    for p, (x, y) in TROCAS.items():
        x, y = bytes.fromhex(x), bytes.fromhex(y); assert b[p:p+len(x)] == x; b[p:p+len(y)] = y
    assert hashlib.md5(b).hexdigest() == 'f50434440c868fed9f3f989f33e68cb5', 'diferente do arquivo testado no Rotate'
    return bytes(b)
if __name__ == '__main__':
    n = corrige((D/'original.so').read_bytes()); (D/'audio.primary.ums512.so').write_bytes(n)
    print('OK', hashlib.sha256(n).hexdigest())
