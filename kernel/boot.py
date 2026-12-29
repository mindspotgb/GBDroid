"""boot_b do GBDroid: o da V1.44, sem Magisk, com o kernel aceitando os dois modulos proprios
(src/toque e src/painel/ram). Quatro instrucoes mudam; o resto do kernel e o ramdisk sao os originais."""
import sys; sys.path.insert(0, str(__import__('pathlib').Path(__file__).resolve().parents[1]/'imagem'))
from base import *
from assina import av, call, le
import shutil
TROCAS = {0x2d0208: ('c8000190','00008052'), 0x2d020c: ('00414d39','c0035fd6'),   # is_module_sig_enforced() -> 0
          0x2d0de0: ('29008052','09008052'), 0x22e8350: ('01000000','00000000')}  # set_module_sig_enforced() / valor inicial
def gera():
    orig = extrai('boot', TMP); h, d, pub = le(orig)
    img = TMP/'boot.img'; shutil.copyfile(orig, img); call('erase_footer','--image',img)
    b = bytearray(img.read_bytes())
    for a, (x, y) in TROCAS.items():
        a += 4096; require(b[a:a+4].hex() == x, hex(a)); b[a:a+4] = bytes.fromhex(y)
    img.write_bytes(b)
    hd = next(i for i in d if isinstance(i, av.AvbHashDescriptor))
    props = [z for i in d if isinstance(i, av.AvbPropertyDescriptor) for z in ('--prop', i.key+':'+(i.value if isinstance(i.value,str) else i.value.decode()))]
    call('add_hash_footer','--image',img,'--partition_size',orig.stat().st_size,'--partition_name','boot','--salt',hd.salt.hex(),
         '--algorithm','SHA256_RSA4096','--key',CHAVES/'rsa4096_boot.pem','--rollback_index',h.rollback_index,*props)
    require(le(img)[2] == pub, 'chave do boot'); call('verify_image','--image',img)
    n, o = img.read_bytes(), orig.read_bytes(); k = len(b)
    dif = [i for i in range(0, k, 4) if n[i:i+4] != o[i:i+4]]; require(dif == sorted(4096+a for a in TROCAS), str(dif[:9]))
    shutil.copyfile(img, OUT/'boot.img'); print('boot.img', sha(OUT/'boot.img'), len(dif), 'instrucoes')
if __name__ == '__main__': TMP.mkdir(exist_ok=True); gera()
