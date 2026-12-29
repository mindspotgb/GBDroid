"""Animacao de inicio do GBDroid (720x720): a tela do Rotate gira ate o encaixe e uma luz corre embaixo do nome.
Comeca na mesma imagem do logo do bootloader (telas.py). A entrada toca uma vez; os lacos (p) podem ser cortados a qualquer
momento, para nao atrasar o boot. Se passar de ~17 s (primeira partida), avisa que esta preparando o sistema."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import io, math, zipfile
root = Path(__file__).resolve().parents[2]
S = 720; A = 3; BG = (11,14,20); AZUL = (74,144,205); BR = (240,244,250)
FONTE = ImageFont.truetype('C:/Windows/Fonts/bahnschrift.ttf', 66*A)
FONTE.set_variation_by_axes([600, 100])

def quadro(t):
    """t de 0 a 1: sai do centro exato (imagem do bootloader), gira 90 graus e sobe com desaceleracao; o nome aparece na metade final."""
    e = 1-(1-t)**3
    im = Image.new('RGB', (S*A, S*A), BG)
    f = Image.new('RGBA', (300*A, 300*A), (0,0,0,0)); d = ImageDraw.Draw(f); c = 150*A; r = 78*A
    op = 255
    # corpo parado atras, tela girando na frente
    d.rounded_rectangle((c-r, c-r, c+r, c+r), 22*A, outline=(255,255,255,op//4), width=5*A)
    g = Image.new('RGBA', f.size, (0,0,0,0)); d2 = ImageDraw.Draw(g)
    d2.rounded_rectangle((c-r, c-r, c+r, c+r), 22*A, fill=AZUL+(op//5,), outline=AZUL+(op,), width=7*A)
    d2.rounded_rectangle((c+r-40*A, c-r+20*A, c+r-20*A, c-r+40*A), 6*A, fill=BR+(op,))
    f.alpha_composite(g.rotate(90*(1-e), Image.BICUBIC))
    im.paste(f, (S*A//2-c, round((360-75*e)*A)-c), f)
    n = max(0, min(1, (t-.45)/.5)); n = n*n*(3-2*n)
    if n:
        cor = tuple(round(b+(w-b)*n) for b, w in zip(BG, BR))
        ImageDraw.Draw(im).text((S*A//2, (455+14*(1-n))*A), 'GBDroid', font=FONTE, fill=cor, anchor='mm')
    return im.resize((S,S), Image.LANCZOS)

W, H = 240, 24; X, Y = (S-W)//2, 520
def luz(t):
    """faixa recortada: a luz vai e volta sem emenda"""
    im = Image.new('RGB', (W*A, H*A), BG); d = ImageDraw.Draw(im)
    d.rounded_rectangle((20*A, 10*A, (W-20)*A, 14*A), 2*A, fill=(28,36,48))
    x = 20+60*(.5-.5*math.cos(2*math.pi*t))*(W-40-60)/60
    d.rounded_rectangle((x*A, 10*A, (x+60)*A, 14*A), 2*A, fill=AZUL)
    return im.resize((W,H), Image.LANCZOS)

def aviso(im, texto, y, tam=26, cor=(150,162,180), peso=400):
    f = ImageFont.truetype('C:/Windows/Fonts/bahnschrift.ttf', tam*A); f.set_variation_by_axes([peso, 100])
    k = Image.new('RGB', (S*A, (tam+16)*A), BG); ImageDraw.Draw(k).text((S*A//2, (tam+16)*A//2), texto, font=f, fill=cor, anchor='mm')
    im.paste(k.resize((S, tam+16), Image.LANCZOS), (0, y-(tam+16)//2))
def png(im):
    b = io.BytesIO(); im.quantize(128, dither=0).save(b, 'PNG', optimize=True); return b.getvalue()
def main():
    fps, n1, n2 = 30, 36, 48
    arq = {'desc.txt': f'{S} {S} {fps}\nc 1 0 part0 #0B0E14\np 10 0 part1 #0B0E14\np 0 0 part2 #0B0E14\n'.encode()}
    ult = None
    for i in range(n1): ult = quadro(i/(n1-1)); arq[f'part0/{i:03}.png'] = png(ult)
    # o laco repete o quadro final com a faixa de luz; imagem inteira para nao apagar o nome
    for i in range(n2):
        q = ult.copy(); q.paste(luz(i/n2), (X, Y)); arq[f'part1/{i:03}.png'] = png(q)
    av = ult.copy(); aviso(av, 'Preparing the system\u2026', 590)
    for i in range(n2):
        q = av.copy(); q.paste(luz(i/n2), (X, Y)); arq[f'part2/{i:03}.png'] = png(q)
    dest = root/'out/inicio/bootanimation.zip'
    with zipfile.ZipFile(dest, 'w', zipfile.ZIP_STORED) as z:
        for k, v in arq.items(): z.writestr(zipfile.ZipInfo(k, (2026,1,1,0,0,0)), v)
    print(dest, dest.stat().st_size)
    fo = Image.new('RGB', (S*4//2, S//2))
    for k, i in enumerate((4, 12, 22)): fo.paste(quadro(i/(n1-1)).resize((S//2,S//2)), (k*S//2, 0))
    q = ult.copy(); aviso(q, 'Preparing the system\u2026', 590); q.paste(luz(.3), (X, Y)); fo.paste(q.resize((S//2,S//2)), (3*S//2, 0)); fo.save('anim.png')
if __name__ == '__main__': main()
