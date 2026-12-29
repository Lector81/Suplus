#!/usr/bin/env python3
"""Grafiki do README z aktualnych zrzutow w docs/: grafiki/synchronizacja.png i grafiki/wykresy.png. Wymaga Pillow."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

R = Path(__file__).resolve().parent.parent
TLO, JASNY, SZARY, ZIEL = (15, 20, 24), (232, 237, 241), (154, 167, 177), (31, 164, 99)


def font(n, gruby=True):
    return ImageFont.truetype(str(R / f'app/src/main/res/font/montserrat_{"semibold" if gruby else "medium"}.ttf'), n)


def zrzut(name):
    return Image.open(R / f'docs/{name}.png').convert('RGB')


def wklej(o, im, x, y, r):
    """Obrazek z gladko zaokraglonymi rogami."""
    m = Image.new('L', (im.width * 4, im.height * 4), 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, m.width - 1, m.height - 1), r * 4, fill=255)
    o.paste(im, (x, y), m.resize(im.size, Image.LANCZOS))


# dwa tablety: na pierwszym kod, na drugim wpisywanie
o = Image.new('RGB', (1600, 640), TLO)
d = ImageDraw.Draw(o)
w, h = 672, 420
for x, name, tytul, opis in ((40, 'kopia-kod', '1. Pierwszy tablet: Wyślij', 'Pokazuje 9-cyfrowy kod.'), (860, 'kopia-wpisz', '2. Drugi tablet: Odbierz', 'Wpisujesz kod i układ jest taki sam.')):
    obudowa = Image.new('RGB', (w + 28, h + 28), (42, 54, 62))
    wklej(o, obudowa, x, 40, 26)
    wklej(o, zrzut(name).resize((w, h), Image.LANCZOS), x + 14, 54, 14)
    d.text((x + 14, 520), tytul, font=font(32), fill=JASNY, anchor='lm')
    d.text((x + 14, 566), opis, font=font(25, False), fill=SZARY, anchor='lm')
d.line((758, 268, 826, 268), fill=ZIEL, width=8)
d.polygon(((820, 248), (848, 268), (820, 288)), fill=ZIEL)
o.save(R / 'grafiki/synchronizacja.png', optimize=True)

# wykresy: samo okno, bez tla
okna = [zrzut(n) for n in ('wykres-oddana', 'wykres-temperatura-punkt')]
k = [im.crop((80, 50, 1200, 751)) for im in okna]
o = Image.new('RGB', (40 * 3 + 1120 * 2, 701 + 80), TLO)
for i, im in enumerate(k):
    wklej(o, im, 40 + i * 1160, 40, 28)
o.resize((o.width * 2 // 3, o.height * 2 // 3), Image.LANCZOS).save(R / 'grafiki/wykresy.png', optimize=True)
