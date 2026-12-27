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
bolt:bolt fan:fan star:star heart:heart location:location-dot bell:bell'''.split()
out = ['package io.github.lector81.suplus.ui', '', 'import androidx.compose.ui.graphics.vector.ImageVector', '',
       '/** Ikony do wyboru na lewym pasku. Font Awesome Free 6 (CC BY 4.0, licencje/FontAwesome.txt). Plik tworzy narzedzia/ikony.py. */',
       'internal val ROOM_ICONS: Map<String, Lazy<ImageVector>> = mapOf(']
for p in L:
    name, f = p.split(':')
    s = Path(sys.argv[1], f + '.svg').read_text()
    w = re.search(r'viewBox="0 0 (\d+) 512"', s).group(1)
    d = re.findall(r'<path d="([^"]+)"', s)
    assert len(d) == 1, f
    out.append(f'    "{name}" to lazy {{ Icons.icon("{name}", {w}f, "{d[0]}") }},')
out.append(')')
Path(__file__).resolve().parent.parent.joinpath('app/src/main/kotlin/io/github/lector81/suplus/ui/RoomIcons.kt').write_text('\n'.join(out) + '\n')
print(len(L), 'ikon')
