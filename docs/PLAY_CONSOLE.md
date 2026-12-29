# Play Console: che cosa rispondere

Risposte ai moduli per la prima uscita, costruita con `-Pplay` (senza Padel Elite, senza permesso di
internet, senza le funzioni che arriveranno a pagamento). Preparato il 23 dicembre 2026 leggendo il codice e il manifest unito della release. Se l'app
cambia (Padel Elite, pagamenti, pubblicita'), le risposte si rifanno **prima** di caricare la versione nuova.
Dal 23 dicembre 2026 l'idea del proprietario e' che i campi li compili Claude dal browser dell'app Claude sul suo
PC, dopo le prove su telefono e orologio e con un suo ok a pubblicare. Le decisioni restano sue.

## Ordine da seguire, e chi fa che cosa

**Claude** compila; il proprietario conferma le risposte, poi si salva. Provato sulla console il 29 dicembre 2026:
l'app e' creata, la 1.0.1 e' nel test interno (telefono e orologio in due canali separati) e la stessa 1.0.1 e',
approvata da Google, nel test chiuso, solo Italia.

| # | Schermata | Claude | Proprietario |
|---|---|---|---|
| 1 | Accesso alla Play Console | | Accede lui: password e codici non passano da Claude |
| 2 | Dettagli account (sezione 0) | Legge tipo di account, data e avvisi | Verifica email e telefono |
| 3 | Dichiarazione "trader" (sezione 0) | | Decide e firma |
| 4 | Crea app (sezione 1) | Nome, lingua, app, gratis | Spunta le dichiarazioni (norme del programma, leggi sull'esportazione) e crea |
| 5 | Impostazioni dello store | Categoria Sport | Sceglie l'email pubblica |
| 6 | Scheda del negozio, italiano e inglese (sezione 5) | Incolla nome e descrizioni, carica le immagini | Decide se etichettare le immagini fatte con l'AI |
| 7 | Contenuti dell'app (sezione 2) | Prepara le risposte | Accetta i termini della classificazione, rilegge e invia ogni modulo |
| 8 | Sicurezza dei dati (sezione 3) | Prepara le risposte | Rilegge e invia: ne risponde lui |
| 9 | Chiave di upload e pacchetti (sezione 6) | Comandi pronti | Crea la chiave, scrive le password, tiene la copia |
| 10 | Configurazione avanzata, Fattori di forma | Aggiunge Wear OS | Accetta le condizioni, se richieste |
| 11 | Release del telefono e release "solo Wear OS" | Note di rilascio | Accetta la firma di Google Play e **firma i due file `.aab`** (sezione 6) |
| 12 | Servizi in primo piano (sezione 4), di solito dopo il caricamento | Incolla testi e link | Gira il video e lo mette su YouTube, poi invia la dichiarazione |
| 13 | Test chiuso: l'account lo richiede (sezione 0) | Prepara il testo dell'invito | Trova i tester e dà gli indirizzi |
| 14 | Riepilogo della pubblicazione | Controlla che non manchi niente | Preme **Invia per la revisione** |

**File.** Claude lavora in Chrome con la sua estensione e non puo' usare la finestra di Windows che sceglie un file:
i due `.aab` firmati li carica una sessione di Claude aperta **sul PC** (Remote Control), che puo' leggerli dal disco;
altrimenti li sceglie il proprietario, ognuno nella release col nome giusto (le due pagine hanno lo stesso titolo).
Un pacchetto finito nella release sbagliata si toglie e si riprende con **Aggiungi dalla raccolta**, senza ricaricarlo.
Le immagini le carica Claude: le legge da `docs/play/` su `main` (il repository e' pubblico) e le trascina nella
pagina, una alla volta perche' restino in ordine.

## 0. L'account (scadenza 20 febbraio 2027)

1. "Dettagli account": verificare email e telefono.
2. Creare l'app e pubblicarla. Non e' chiaro dalle pagine di Google se basti un test chiuso: si conta la
   **pubblicazione in produzione**.
3. Account personale creato dopo il 13 novembre 2023: prima servono **12 tester iscritti a un test chiuso per
   14 giorni di fila**, poi la richiesta di produzione (di solito circa una settimana). Per stare nella
   scadenza il test chiuso parte entro **meta' gennaio 2027**.
4. Dichiarazione "trader", obbligatoria entro il 1 febbraio 2027: la decide il proprietario. Google guarda se si
   riceve **o si intende ricevere** un compenso in modo regolare o commerciale (app a pagamento, acquisti
   dentro l'app, pubblicita'). Si puo' aggiornare quando cambia l'attivita'.

### Che cosa si puo' controllare senza un avvocato (23 dicembre 2026)

- Google non da' un modello di informativa: elenca che cosa deve contenere e dice se manca qualcosa in revisione.
- **Play Policy Insights** (controlli di Google, versione 0.1.5, beta) eseguiti sulla release `-Pplay` di telefono e
  orologio: un solo avviso, la dichiarazione dei servizi in primo piano della sezione 4. Si rifa' aggiungendo per
  prova `lintChecks "com.google.play.policy.insights:insights-lint:0.1.5"` alle dipendenze e lanciando `lintRelease`;
  non e' in CI: sull'orologio la beta da' un errore suo con questa versione di AGP, e `lintRelease` con
  `-Pplay` dice a torto che ai servizi manca il tipo, che nel manifest unito c'e'.
- **Google Checks** (checks.google.com, piano gratuito) legge l'app e l'informativa quando l'app e' su Google Play.

## 1. Crea app

L'id dell'app e' **`it.vantaggi.tabellone`** (scelta del proprietario, 23 dicembre 2026) e arriva dal primo
pacchetto caricato: **da quel momento non si cambia piu'**. Lo mette `-Pplay`, su telefono e orologio. La versione
personale del proprietario tiene `it.vantaggi.scoreboardessential`, e le due stanno insieme sullo stesso telefono.

| Campo | Risposta |
|---|---|
| Nome | ScoreboardEssential |
| Lingua predefinita | Italiano |
| App o gioco | App |
| Gratis o a pagamento | Gratis (un'app gratuita non puo' diventare a pagamento; gli acquisti dentro l'app restano possibili) |

## 2. Contenuti dell'app

| Modulo | Risposta |
|---|---|
| Norme sulla privacy | `https://github.com/vantaggi/ScoreboardEssential/blob/main/PRIVACY_POLICY.md` |
| Dettagli di accesso (prima "Accesso all'app") | No, nessuna parte e' soggetta a limitazioni. Con questa risposta la pagina non ha un campo per le note |
| Annunci | No |
| Classificazione dei contenuti | Categoria "Tutti gli altri tipi di app"; No a tutte le domande (violenza, sesso, linguaggio, droghe, azzardo, contatto fra utenti, posizione condivisa, acquisti) |
| Pubblico di destinazione | 13-15, 16-17, 18 e oltre. Non selezionare le fasce sotto i 13: farebbe scattare le norme per le famiglie |
| App di notizie, COVID-19, app governativa, funzioni finanziarie, salute | No |
| ID pubblicita' | No, l'app non lo usa |

## 3. Sicurezza dei dati

- "La tua app raccoglie o condivide i tipi di dati utente richiesti?" **No**.
- Perche': l'app non ha il permesso di internet e non contiene librerie di analisi. Lo scambio fra telefono e
  orologio passa dal Data Layer di Google Play Services: via Bluetooth, oppure dai server di Google cifrato da
  un capo all'altro, e i dati cifrati da un capo all'altro non vanno dichiarati. La condivisione dal menu di
  Android la avvia l'utente.
- Eliminazione dell'account: l'app non permette di creare account.

## 4. Autorizzazioni dei servizi in primo piano: `specialUse`

Vale per il telefono (due servizi) e per l'orologio (uno). Google chiede per ogni uso una descrizione, che cosa
succede se il sistema lo interrompe e un video (YouTube, non in elenco). I testi sono da incollare.

**Match and goalkeeper timers (phone, `MatchTimerService`)**
- Description: The user starts the match timer or the goalkeeper timer. It keeps running with the screen off or
  the app in the background, with an ongoing notification that shows the time and stops it. When the goalkeeper
  timer ends, the app alerts the players.
- Impact if interrupted or deferred: The match time shown to the players would be wrong, and the alert to change
  goalkeeper would arrive late or never. It cannot be scheduled for later: it follows a match being played.

**Match in progress (phone, `PartitaInCorsoServizio`)**
- Description: While a match is in progress, the phone stays in the player's pocket and the score is kept from
  the watch. The service keeps the scoring engine on the phone running so that every tap on the watch is counted
  and the watch shows the updated score. It starts only when a match is in progress and the app is visible, shows
  an ongoing notification and stops when the match ends.
- Impact if interrupted or deferred: Taps on the watch would not be counted until the phone is unlocked, and the
  players would see a wrong score during play.

**Match in progress (watch, `PartitaInCorsoServizio`)**
- Description: While a match is in progress, the watch face shows an ongoing activity icon that takes the user
  back to the scoreboard with one tap. It starts from the visible app and stops when the match ends.
- Impact if interrupted or deferred: The user would lose the way back to the scoreboard in the middle of a match.

**Il video** (uno solo per tutto, meno di due minuti, con dati finti): 1) aprire l'app nel calcio e avviare il
cronometro; 2) tornare alla schermata iniziale e mostrare la notifica che scorre; 3) spegnere lo schermo,
segnare dall'orologio, riaccendere e mostrare il punteggio aggiornato; 4) sul quadrante, toccare l'icona della
partita in corso; 5) terminare la partita e mostrare che le notifiche spariscono.

Il modulo ha **un solo campo** per la descrizione e uno per il video: i tre testi vanno uniti in uno.

### Test chiuso

Due canali anche qui: "Alpha" per il telefono e "Orologio" (Wear OS), ognuno con release, paese ed elenco di
tester; il link per partecipare e' uno solo, <https://play.google.com/apps/testing/it.vantaggi.tabellone>. L'elenco
e' dell'account, **"Tester Mad Town"**, e vale per tutte le app: si seleziona, non se ne crea un altro. Gli indirizzi
stanno solo in Play Console. **Salva** porta le modifiche nella Panoramica della pubblicazione; partono solo con
**Invia per la revisione**, che vuole il si' del proprietario.

## 5. Scheda del negozio

Testi in `STORE_LISTING.md`, immagini in `docs/play/` (`it/` e `en/`): `icona-512.png`,
`immagine-in-evidenza.png`, `telefono-1..5.png`, `orologio-1..4.png` (calcio, padel e tennis).

## 6. Pacchetti

La chiave di upload la crea e la conserva il proprietario, **mai nel repository**. Una volta sola, sul PC, in
una cartella fuori dal progetto (`keytool` sta nel JDK di Android Studio, cartella `jbr/bin`):

```bash
keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

`keytool` chiede la password: va salvata nel gestore di password insieme a una copia del file. La chiave esiste dal
29 dicembre 2026. I pacchetti si costruiscono **senza firma** (nel cloud o sul PC) e il proprietario li firma sul suo
PC con un doppio clic su `play-da-caricare\FIRMA.cmd` (usa `jarsigner`), che chiede la password a lui: chi costruisce
non vede ne' chiave ne' password.

```bash
./gradlew -Pplay :mobile:bundleRelease :wear:bundleRelease
```

- `-Pplay` spegne Serata, Statistiche, report PDF e, nella Cronaca, andamento, servizio e
  momenti chiave (`FunzioniExtra`, un punto solo). Ogni altra build le ha.
- `-Pplay` toglie Padel Elite anche se in `local.properties` ci sono le chiavi; `controllaPlay` ferma la build
  se nel manifest resta il permesso di internet o un componente di Padel Elite. **Senza `-Pplay` il pacchetto
  non va caricato.**
- Telefono: `mobile/build/outputs/bundle/release/mobile-release.aab`. Orologio:
  `wear/build/outputs/bundle/release/wear-release.aab`.
- Alla prima release accettare "Firma dell'app di Google Play": Google tiene la chiave definitiva, e se si perde
  quella di upload si puo' chiederne una nuova.
- L'orologio va nel suo canale: Configurazione avanzata, Fattori di forma, aggiungere Wear OS, poi creare la
  release nel canale "solo Wear OS". Ha una revisione separata: se si ferma, il telefono esce lo stesso.
- La versione di Google Play ha un id suo e si installa **accanto** a quella personale, che non va disinstallata.
  Solo una build di prova fatta con `-Pplay` va tolta prima: ha lo stesso id e una firma diversa.

## 7. Prima di accendere lo sblocco a pagamento

Da rifare **prima** di pubblicare l'aggiornamento che vende qualcosa. La 1.0 non ha acquisti e non ne parla: app,
testi della scheda e informativa ricontrollati il 23 dicembre 2026.

1. **Un'ora con un commercialista** (partita IVA, tasse sulle vendite), prima di incassare.
2. **Dichiarazione "trader"**: la aggiorna il proprietario in Dettagli account, "About you" (secondo la pagina di aiuto di
   Google 17594752 si puo' cambiare in qualsiasi momento). Da venditore, indirizzo e telefono diventano pubblici.
   Anche la prima risposta va data pensando che Google conta pure l'**intenzione** di guadagnare: decide lui.
3. **Profilo pagamenti** di Google: lo crea il proprietario, coi suoi dati bancari.
4. **L'app resta gratuita** e lo sblocco e' un acquisto dentro l'app: un'app gratuita non puo' diventare a pagamento.
5. **Moduli da rifare**: classificazione dei contenuti (acquisti: si'), sicurezza dei dati (la libreria dei
   pagamenti e gli eventuali dati degli acquisti) e informativa, in italiano e in inglese.
6. **Scheda**: dire quali funzioni sono a pagamento. `controllaPlay` va rivisto se la libreria aggiunge permessi.

## 8. Uscita automatica

Scelta del proprietario, 29 dicembre 2026: **la chiave resta sul suo PC e firma lui**; tutto il resto va da solo.
Scritta lo stesso giorno; **funziona solo dopo il collegamento qui sotto**, fino ad allora vale `FIRMA.cmd`.

**Per ogni versione**

1. PR di versione: `versionCode` e `versionName` di telefono e orologio, `CHANGELOG.md` e le novita' per i tester in
   `docs/play/novita/<versione>/it-IT.txt` e `en-US.txt` (al massimo 500 caratteri, senza dati personali).
2. Unita su `main`, il workflow **Google Play** (`.github/workflows/google-play.yml`) costruisce i due pacchetti.
3. Il proprietario fa doppio clic su `play-da-caricare\PUBBLICA.cmd` (`scripts/pubblica-dal-pc.py`): legge versione e
   novita', scrive `si` e la password. Quel si' e' l'ok per quella versione. Lo script firma, consegna i pacchetti in
   una bozza di release e il workflow li carica insieme nel test chiuso ("alpha" e "wear:Orologio") e li invia in
   revisione; alla fine la bozza sparisce e sul PC compare "FATTO".

Si ferma da solo, e dice perche', se: la versione e' gia' su Google Play, mancano le novita', telefono e orologio
hanno versioni diverse, il pacchetto non e' quello di `build.gradle`, oppure Google sta gia' rivedendo delle modifiche
(di suo l'API annullerebbe quella revisione). O escono tutti e due o nessuno. Se cade la rete durante l'invio, prima
di riprovare si lancia il workflow con `controlla`, che elenca che cosa c'e' nei canali. La **produzione** resta a
mano in Play Console: lo script non la conosce.

**Collegamento, una volta sola**

| Che cosa | Dove | Chi |
|---|---|---|
| Ambiente `play`, solo ramo `main`, con le variabili `PLAY_PROVIDER` e `PLAY_ACCOUNT` (non sono segrete) | GitHub, Settings, Environments | Claude dal browser |
| Progetto Google Cloud con l'API "Google Play Android Developer", account di servizio senza chiavi e Workload Identity che accetta solo `repo:vantaggi/ScoreboardEssential:environment:play` | Google Cloud | Claude dal browser, il proprietario accetta i termini |
| Account di servizio invitato per questa sola app, coi permessi di vedere l'app e di pubblicare **nei canali di test**, non in produzione | Play Console, Utenti e autorizzazioni | Il proprietario conferma |
| `PUBBLICA.cmd` e `pubblica-dal-pc.py` copiati da `scripts/` in `play-da-caricare` | PC | Claude |
| Prova: workflow **Google Play** con `controlla` | GitHub Actions | Claude |

Nessuna chiave e nessuna password stanno su GitHub. Per togliere tutto si rimuove l'account di servizio da Play Console.
