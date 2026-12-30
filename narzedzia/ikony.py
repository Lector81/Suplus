#!/usr/bin/env python3
"""Baza ikon lewego paska: ui/RoomIcons.kt z Font Awesome Free 6 (npm @fortawesome/fontawesome-free). Uzycie: narzedzia/ikony.py <folder svgs/solid>"""
import re, sys
from pathlib import Path

L = '''house:house building:building couch:couch tv:tv film:film music:music gamepad:gamepad book:book
bed:bed baby:baby bath:bath shower:shower toilet:toilet soap:soap shirt:shirt mug:mug-hot
utensils:utensils kitchen:kitchen-set wine:wine-glass snow:snowflake fire:fire hot:temperature-high drop:droplet box:box-archive
door:door-open stairs:stairs warehouse:warehouse car:car bike:bicycle charge:charging-station tools:screwdriver-wrench industry:industry
tree:tree seedling:seedling beach:umbrella-beach swim:person-swimming sun:sun moon:moon solar:solar-panel tractor:tractor
computer:computer dumbbell:dumbbell paw:paw shield:shield-halved camera:video lock:lock bulb:lightbulb plug:plug
bolt:bolt fan:fan star:star heart:heart location:location-dot bell:bell
tap:faucet trash:trash-can wifi:wifi server:server print:print sound:volume-high key:key motion:person-running
wind:wind rain:cloud-rain gauge:gauge-high battery:battery-half smoke:smog fish:fish broom:broom robot:robot
clock:clock power:power-off spa:hot-tub-person gate:dungeon barrier:road-barrier chair:chair'''.split()
# wlasne rysunki: tych urzadzen nie ma w bezplatnym zestawie
OWN = {
    'washer': (448, 'M48 32H400C417 32 432 47 432 64V448C432 465 417 480 400 480H48C31 480 16 465 16 448V64C16 47 31 32 48 32ZM64 72V112H176V72ZM336 72V112H376V72ZM224 160C153 160 96 217 96 288C96 359 153 416 224 416C295 416 352 359 352 288C352 217 295 160 224 160ZM224 208C268 208 304 244 304 288C304 292 304 296 303 300C280 312 252 268 224 280C196 292 172 316 145 304C144 299 144 293 144 288C144 244 180 208 224 208Z'),
    'mailbox': (576, 'M144 96H416C487 96 544 153 544 224V384H336V496H272V384H16V224C16 153 73 96 144 96ZM144 144C100 144 64 180 64 224V336H224V224C224 180 188 144 144 144ZM96 232H192V272H96ZM400 192V288H440V240H496V192Z'),
    'fridge': (384, 'M80 16H304C330 16 352 38 352 64V176H32V64C32 38 54 16 80 16ZM88 80V136H128V80ZM32 216H352V448C352 465 337 480 320 480V504H272V480H112V504H64V480C47 480 32 465 32 448ZM88 256V352H128V256Z'),
    'radiator': (512, 'M32 96H112V400H32ZM136 96H216V400H136ZM240 96H320V400H240ZM344 96H424V400H344ZM448 128H496V176H448ZM448 320H496V368H448ZM48 424H96V464H48ZM360 424H408V464H360Z'),
}
out = ['package io.github.lector81.suplus.ui', '', 'import androidx.compose.ui.graphics.vector.ImageVector', '',
       '/** Ikony do wyboru na lewym pasku i na kafelkach. Font Awesome Free 6 (CC BY 4.0, licencje/FontAwesome.txt), cztery ostatnie to wlasne rysunki. Plik tworzy narzedzia/ikony.py. */',
       'internal val ROOM_ICONS: Map<String, Lazy<ImageVector>> = mapOf(']
for p in L:
    name, f = p.split(':')
    s = Path(sys.argv[1], f + '.svg').read_text()
    w = re.search(r'viewBox="0 0 (\d+) 512"', s).group(1)
    d = re.findall(r'<path d="([^"]+)"', s)
    assert len(d) == 1, f
    out.append(f'    "{name}" to lazy {{ Icons.icon("{name}", {w}f, "{d[0]}") }},')
for n, (w, d) in OWN.items(): out.append(f'    "{n}" to lazy {{ Icons.icon("{n}", {w}f, "{d}") }},')
out.append(')')
Path(__file__).resolve().parent.parent.joinpath('app/src/main/kotlin/io/github/lector81/suplus/ui/RoomIcons.kt').write_text('\n'.join(out) + '\n')
print(len(L) + len(OWN), 'ikon')
