# Changelog

All notable changes to ScoreboardEssential are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Non rilasciato]

## [1.0.5] - 2027-01-01

### Aggiunto
- Padel e tennis: prima della partita si sceglie quanti set giocare (set unico, al meglio di 3, 2 set e super tie-break
  a 10, al meglio di 5), dal telefono o dall'orologio. Il padel parte sempre col set unico.
- Finito un set unico, "Continua al meglio di 3" riprende la partita senza perdere niente.

### Cambiato
- Una partita a piu' set chiusa prima della fine salva i set gia' chiusi.
- Il database passa alla versione 18 (le regole dei set salvate con la partita).

## [1.0.4] - 2026-12-31

### Corretto
- Nel foglio Partita la parola "Impostazioni" resta intera anche sugli schermi stretti e coi caratteri piu' grandi.
- Un padel chiuso prima della fine del set mostra i game nello Storico, per esempio 5-3, anche nelle partite gia'
  salvate: prima diceva 0-0 e sembrava un pareggio.

## [1.0.3] - 2026-12-30

### Aggiunto
- Al primo avvio l'app chiede a cosa giochi, e il benvenuto segue lo sport scelto. "Salta" c'e' sempre.
- Prima del primo punto il foglio Partita diventa "Nuova partita": squadre, sport, regola del 40-40 e chi serve per
  primo stanno insieme. I nomi si scrivono uno dietro l'altro in una pagina sola.
- Punto secco, killer point e vantaggi hanno sotto una riga che dice cosa succede sul 40-40.

### Cambiato
- Senza una scelta nelle Impostazioni l'aspetto segue il telefono, chiaro o scuro; prima partiva sempre chiaro.
- Calcio: la sezione Formazioni non c'e' piu'. Col cambio portiere spento il ruolo sta accanto al nome, dentro le
  squadre, col modulo sotto il titolo; se si gira in porta restano solo i nomi.

### Corretto
- Nome e ruolo cambiati in Giocatori si vedono subito in chi e' gia' in squadra, senza riavviare l'app.
- La scelta dello sport diceva "punto secco" per il padel anche quando si giocava il killer point.
- Le squadre fatte prima del primo punto, o rimaste fra una partita e l'altra, non si perdono piu' se il telefono
  chiude l'app: tornano per 12 ore.
- Nel foglio Partita un registro lungo non spinge piu' in fondo Condividi, Impostazioni e Fine partita: si vedono le
  ultime 5 azioni, il resto con «Mostra tutto». Le correzioni di fila stanno in una riga sola.
- Il foglio Partita aperto arriva sempre fino in cima, anche con poco dentro.
- L'orologio collegato si riconosce: l'icona ha la spunta, e nel foglio Partita c'e' scritto se e' collegato. Se il
  collegamento cade a schermo acceso, il telefono se ne accorge da solo.
- Orologio: lo schermo verticale non e' piu' dichiarato come requisito per Google Play.

## [1.0.2] - 2026-12-29

### Corretto
- Il nome della squadra cambiato dal tabellone resta, anche alla partita dopo: tornava quello delle Impostazioni appena
  ne cambiava una, per esempio il colore scelto nella stessa finestra.
- Nel nome della squadra, in Nuovo giocatore e nell'ospite della serata la tastiera non copre piu' Salva e Annulla.
- Il titolo dei dialoghi resta della sua misura: dopo la tastiera a volte si rimpiccioliva e non tornava grande.
- Cambiato il nome di una squadra, anche i suoi gol gia' nel registro lo prendono: prima lo facevano solo alla
  riapertura dell'app.

## [1.0.1] - 2026-12-29

### Aggiunto
- "Esporta partita" anche nella versione pubblica, gratis: nel padel Condividi e lo Storico danno il file della
  partita, da mandare a chi tiene la classifica in Padel Elite.

### Cambiato
- Padel e tennis: a partita iniziata chi gioca non si toglie piu', si corregge. Il giocatore giusto prende lo stesso
  posto, coi punti e il servizio di prima. Le coppie della partita dopo si fanno quando questa e' salvata: prima
  finivano dentro questa, e il file usciva con le coppie sbagliate o veniva rifiutato dalla dashboard.

Controllo dell'app del telefono prima di Google Play (23 dicembre 2026).

### Corretto
- L'alto contrasto acceso o spento dalle Impostazioni vale subito anche sul tabellone e sul foglio Partita: nel tema
  scuro tenevano i colori di prima finche' non si riapriva l'app.
- Cambiata la lingua, anche le righe gia' scritte nel registro della partita passano alla lingua nuova.
- Il foglio Partita aperto arriva sempre in fondo: quando era alto quasi quanto lo schermo si fermava un po' sopra e
  sotto si vedevano i pulsanti "+".
- L'orologio che non ha ricevuto il punteggio dal telefono lo recupera da solo, senza riaprire l'app.
- Scartare o cancellare una partita toglie anche i gol che aveva contato nelle statistiche.
- I punti segnati al polso senza telefono non ripetono piu' nel registro quelli gia' segnati al telefono.
- Lo stesso giocatore non puo' stare in tutte e due le squadre.
- Le Impostazioni non si chiudono piu' da sole su un telefono in una lingua diversa da italiano e inglese.
- Nuovo giocatore e Modifica giocatore tengono nome e ruoli quando il telefono ruota; un nome che non va lo dice
  sotto il campo.
- Ruoli del calcio, notifiche e testo di condivisione del PDF nella lingua in uso.
- A fine partita nessuna notifica resta su 00:00. Un report lungo sta tutto nel foglio.
- Il portiere fermo mostra la durata scelta. Un giocatore si elimina anche con TalkBack; i due -1 si toccano su 48dp.
- Registro su una riga sola, con le barrette in fila e leggibili nel tema chiaro.
- Nomi lunghi interi nelle rose, nelle coppie e fra i giocatori; a carattere grande le due squadre vanno una sotto l'altra.
- Nelle formazioni il difensore non copre piu' il portiere. Nel padel e nel tennis le rose non mostrano i ruoli del calcio.
- Il foglio Partita non mostra le formazioni finche' nessuno e' in rosa; la schermata di benvenuto e' centrata.
- Nel calcio, Annulla dopo un -1 dice che si annulla la correzione e che il punteggio risale.
- Riaperta l'app a partita in corso, i gol di prima tengono il loro minuto nel registro.
- Il cerchio di centrocampo delle formazioni non passa piu' dietro i nomi.
- Scorrendo il foglio Partita i testi non passano piu' sotto l'ora e le icone di sistema.
- Cambiata la durata del portiere a conto in corso, il polso non si ferma piu': la durata nuova vale dal prossimo conto.
- Nello Storico la durata del calcio e' il tempo del cronometro; se non e' partito non c'e' (migrazione Room 16 -> 17, additiva).
- Le voci dei dialoghi a elenco non sembrano piu' spente. Rose, coppie e registro usano il nome della squadra.

## [1.0.0] - 2026-11-05

Prima release pubblicata, come GitHub Release (non sugli store: il rilascio su Google Play e
Apple e' in pausa, vedi `docs/RILASCIO_STORE.md`). Raccoglie tutto il lavoro dal tag `0.0.1`
(agosto 2025) all'ultimo main del 5 novembre 2026, compresa la voce 1.0 del 31 maggio, preparata
ma mai uscita. Database Room alla versione 17; telefono `targetSdk 36`, orologio `targetSdk 35`.

### Sport e partita
- Tre sport: calcio, padel e tennis, con le regole in un modulo `core` condiviso.
- Padel e tennis: game, set e registro dei game; regola del 40-40 a scelta (punto secco,
  killer point predefinito, vantaggi), anche dall'orologio.
- Chi serve: si sceglie e si corregge dal telefono e dal polso. Le sigle delle due coppie
  restano sempre in vista, quella di chi batte in lime.
- Sigle delle coppie al posto di TEAM 1 / TEAM 2; nome predefinito della squadra nella lingua
  in uso.
- Cronaca della partita sul telefono; annullo del gol con due tasti dalle parole diverse.
- Portiere in minuti o spento, sul telefono e sull'orologio.
- Una partita 0-0 col solo tempo avviato si puo' chiudere o scartare.

### Serata a coppie che ruotano
- Serata con gironi e iscritti presi dalla dashboard, partite del girone come la dashboard,
  spareggio alla quarta e ordine di battuta.
- Annulla di 8 secondi; sull'orologio squadre in campo e prossima partita della serata.

### Padel Elite
- Accesso, anche con Google, dalla schermata Padel Elite.
- Invio della partita all'account Padel Elite, con "Invia di nuovo" e invio dallo storico.
- Rose e giocatori della dashboard nella scelta della partita; tutti i giocatori da collegare
  in vista, la ricerca li stringe.
- Diretta della partita per gli admin, con servizio in primo piano e i suoi limiti
  (pendenti all'avvio, avviso dopo 6 ore, gruppo perso).

### Orologio
- Quadrante a fasce con la coppia di cifre al centro, tondo e quadrato; menu ridisegnato,
  liste a tutta larghezza, aptica.
- Conto del portiere in ambient, voce Schermo acceso, icona della partita in corso sul
  quadrante (Ongoing Activity).
- Con il telefono in tasca l'orologio rivede il punteggio (motore nel processo e servizio in
  primo piano).
- Fine partita dal polso, anche per uno 0-0 col cronometro avviato.

### Telefono e interfaccia
- Nuovo aspetto secondo la UI Constitution: token di colore per ruolo, tre temi (scuro, chiaro,
  alto contrasto), Inter con numeri tabulari, icone Material Symbols, transizioni e NumberRoll
  sui punteggi, tavolozza di squadra.
- Home rivista: nomi lunghi su due righe, striscia del padel che tiene il punteggio, testo
  grande fino al 200%.
- Storico per giorno, col nome della squadra e l'ora d'inizio; Giocatori per sport;
  Statistiche per sport con la scheda del giocatore divisa per sport.
- Impostazioni a righe; foglio Partita (prima la partita, poi l'app).
- Report PDF su carta chiara.

### Affidabilita'
- Sincronizzazione telefono-orologio piu' solida: protocollo con identita' della partita,
  stato pubblicato in ordine e con versione, coda dei tocchi rifiutati, rinvio e invii in serie.
- Molti test nuovi su `core`, `shared`, telefono e orologio; CI con ktlint, lint e build
  release, e controllo dei valori scritti a mano nell'interfaccia.

### Gia' nella voce 1.0 del 31 maggio 2026 (mai pubblicata)

#### Added
- Score tracking for two teams, with one-tap undo of the last goal.
- Custom team names and per-team colors (long-press a team card to choose a color).
- Match timer backed by a foreground service, plus a goalkeeper-rotation countdown timer
  with an expiry alert.
- Player and roster management, including player roles surfaced in the roster and the
  goal-scorer picker.
- Match history and a statistics screen (top scorers, appearances, win rate).
- Match report sharing, including PDF export.
- First-run onboarding tutorial (shown once).
- Two-way phone ↔ watch synchronization of scores, team names, colors, both timers and match
  state over the Wearable Data Layer.
- Watch-side goal scoring with scorer selection sent back to the phone and attributed to the
  player.
- Full roster sync to the watch so the scorer picker is populated.
- English and Italian localization.

#### Changed
- Win rate is now computed from real match results: `MatchPlayerCrossRef` records each player's
  team affiliation (database schema v11), replacing the previous placeholder value of 0.
- Consolidated the data-access layer to a lean MVVM pattern (ViewModel → Repository), removing the
  unused use-case wrappers.

#### Fixed
- Team-color updates now use a shared `KEY_TEAM_COLOR` constant on both the sending and receiving
  sides instead of an ad-hoc magic string.
- The watch's scorer selection now targets the correct message path and is handled on the phone
  (previously it was sent to an unhandled path and silently dropped).
- The Wear Data Layer listeners no longer crash on a single malformed data item; parsing is
  wrapped in error handling.
- Out-of-range scores are validated before being sent to the watch.
- ViewModels release their Wearable sync resources in `onCleared()`.

#### Removed
- Dead code: the orphaned `DataSyncObject`, unused domain use cases, a duplicate
  `GetPlayerStatsUseCase` test, placeholder example tests, and unused protocol constants.
