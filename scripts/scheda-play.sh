#!/bin/bash
# Rifa' le immagini della scheda di Google Play (docs/play/) dall'app vera, con dati finti.
#
# Le stesse catture del README (scripts/vetrina.sh) rifatte in italiano e in inglese a densita'
# xxhdpi; poi scripts/vetrina/scheda_play.py le mette nelle misure che Google chiede. Da rifare
# quando cambia l'aspetto dell'app. Con -Pplay, o l'icona sarebbe quella personale. Serve Python 3 con Pillow; nessun emulatore.
set -euo pipefail
cd "$(dirname "$0")/.."

for lingua in it en; do
    VETRINA=1 VETRINA_LINGUA=$lingua ./gradlew -Pplay --parallel \
        :mobile:testDebugUnitTest --rerun --tests '*VetrinaDelTelefonoTest' --tests '*VetrinaDelleSchermateTest' \
        --tests '*VetrinaDellaPreparazioneTest' \
        :wear:testDebugUnitTest --rerun --tests '*VetrinaDelPolsoTest'
done
python3 scripts/vetrina/scheda_play.py
