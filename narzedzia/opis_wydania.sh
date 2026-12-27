#!/bin/sh
# Tresc wydania na GitHubie: opis zmian z ZMIANY.md, pliki do pobrania i dopisek o wsparciu.
# Uzycie: narzedzia/opis_wydania.sh <wersja>
cd "$(dirname "$0")/.." || exit 1
Z=$(awk -v v="$1" '/^## /{p=($2==v);next} p' ZMIANY.md | sed '/./,$!d')
[ -n "$Z" ] || { echo "Brak opisu wersji $1 w ZMIANY.md" >&2; exit 1; }
printf '### Co się zmieniło\n%s\n\n### Pliki\n' "$Z"
case "$1" in *beta*) echo '- `Suplus-beta.apk`: osobna aplikacja „Suplus beta”, instaluje się obok zwykłego Suplusa i go nie zmienia. Android 8.0 lub nowszy.'; cat .github/wsparcie.md; exit;; esac
echo '- `Suplus.apk`: aplikacja na tablet z Androidem 8.0 lub nowszym. Otwórz plik na tablecie i zezwól na instalację.'
cat .github/wsparcie.md
