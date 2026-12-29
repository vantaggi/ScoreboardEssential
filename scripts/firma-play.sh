#!/usr/bin/env bash
# Firma i due pacchetti per Google Play con la chiave di caricamento e controlla che la firma ci sia.
#
#   CHIAVE_BASE64=... CHIAVE_PASSWORD=... scripts/firma-play.sh telefono.aab orologio.aab
#
# La chiave sta su disco solo mentre lo script gira, in una cartella temporanea privata; la password passa
# dalle variabili d'ambiente e non compare mai nella riga di comando ne' nel registro.
set -euo pipefail

: "${CHIAVE_BASE64:?manca la chiave di caricamento}"
: "${CHIAVE_PASSWORD:?manca la password della chiave}"
export CHIAVE_PASSWORD
umask 077
cartella="$(mktemp -d)"
trap 'rm -r "$cartella"' EXIT
base64 --decode <<<"$CHIAVE_BASE64" >"$cartella/chiave"

# L'alias si legge dalla chiave: deve essercene uno solo, altrimenti non si sa con quale firmare.
alias="$(LC_ALL=C keytool -J-Duser.language=en -list -keystore "$cartella/chiave" -storepass:env CHIAVE_PASSWORD |
    sed -n 's/^\(.*\), [A-Z][a-z][a-z] [0-9].*, PrivateKeyEntry, *$/\1/p')" || {
    echo "FERMO: la chiave non si apre, password sbagliata o file rovinato" >&2
    exit 1
}
if [ -z "$alias" ] || [ "$(wc -l <<<"$alias")" -ne 1 ]; then
    echo "FERMO: nella chiave serve un alias solo" >&2
    exit 1
fi

for pacchetto in "$@"; do
    jarsigner -keystore "$cartella/chiave" -storepass:env CHIAVE_PASSWORD -keypass:env CHIAVE_PASSWORD \
        "$pacchetto" "$alias" >/dev/null
    # Il certificato e' autofirmato, come tutti quelli di Android: jarsigner avvisa ma la firma vale.
    if ! jarsigner -verify "$pacchetto" | grep -q '^jar verified'; then
        echo "FERMO: $pacchetto non risulta firmato" >&2
        exit 1
    fi
    echo "firmato: $(basename "$pacchetto")"
done
