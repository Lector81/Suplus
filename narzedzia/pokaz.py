#!/usr/bin/env python3
"""Animacja do README z aktualnych zrzutow w docs/: grafiki/pokaz.gif. Wymaga Pillow."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

R = Path(__file__).resolve().parent.parent
F = ImageFont.truetype(str(R / 'app/src/main/res/font/montserrat_semibold.ttf'), 25)
S = [('ekran-glowny', 'Cały dom na jednym ekranie'), ('ekran-rolety-okna', 'Rolety przesuwasz palcem'), ('okno-koloru', 'Światła: jasność, barwa i kolor'),
     ('ekran-przypisane-klimat', 'Termostaty z pompą, piecem i oknem'), ('okno-licznika', 'Gniazdka z pomiarem prądu'), ('wykres-doba', 'Wykresy zużycia i temperatury'),
     ('ekran-czujniki-kafelki', 'Czujniki oraz liczniki wody, gazu i energii'), ('ekran-sceny', 'Sceny i grupy z SUPLA'),
     ('glos-slucha', 'Sterowanie głosem po polsku'), ('okienko-powiadomienia', 'Powiadomienia z historią'), ('kopia-kod', 'Ten sam układ na kilku tabletach'),
     ('wygaszacz-prognoza', 'Wygaszacz z zegarem i prognozą')]
W, H, B = 960, 600, 56


def slide(name, text, k):
    im = Image.new('RGB', (W, H + B), (10, 14, 17))
    im.paste(Image.open(R / f'docs/{name}.png').convert('RGB').resize((W, H), Image.LANCZOS), (0, 0))
    d = ImageDraw.Draw(im)
    d.line((0, H, W, H), fill=(36, 48, 56))
    d.text((28, H + B / 2), text, font=F, fill=(232, 237, 241), anchor='lm')
    for i in range(len(S)):
        x = W - 28 - len(S) * 20 + i * 20
        d.ellipse((x, H + B / 2 - 5, x + 10, H + B / 2 + 5), fill=(31, 164, 99) if i == k else (42, 54, 62))
    return im


def colors(im, still):
    p = im.quantize(256, method=Image.MEDIANCUT)
    return im.quantize(palette=p, dither=Image.Dither.FLOYDSTEINBERG if still else Image.Dither.NONE)


slides = [slide(n, t, i) for i, (n, t) in enumerate(S)]
frames, times = [], []
for i, a in enumerate(slides):
    frames.append(colors(a, True)); times.append(2300)
    b = slides[(i + 1) % len(slides)]
    for k in (.33, .67):
        frames.append(colors(Image.blend(a, b, k), False)); times.append(80)
frames[0].save(R / 'grafiki/pokaz.gif', save_all=True, append_images=frames[1:], duration=times, loop=0, disposal=1)
