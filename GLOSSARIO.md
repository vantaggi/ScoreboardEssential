# Glossario

Una parola per ogni concetto, la stessa sul telefono, sull'orologio, nel PDF e nella Cronaca della dashboard. Gli agenti lo leggono prima di scrivere un testo a schermo (UI Constitution, README, "Content").

Regole:
- Maiuscola solo in testa alla frase e nei nomi propri: "Nome giocatore", non "Nome Giocatore". I nomi delle squadre e dei giocatori si scrivono come li ha scritti l'utente.
- Un identificativo salvato (`Team 1`, il nome di un enum, una chiave di preferenza) non si mostra e non si legge con TalkBack: a schermo va la parola del glossario ("Squadra 1").
- I termini di gioco che i giocatori dicono in inglese restano in inglese: "game", "set", "tie-break", "match point", "killer point".

| Concetto | A schermo (it) | In inglese (en) | Mai a schermo |
| --- | --- | --- | --- |
| Uno dei due lati in campo | Squadra | Team | "Team" in italiano |
| I due giocatori di una squadra nel padel e nel tennis doppio | Coppia | Pair | |
| Chi gioca | Giocatore | Player | |
| I giocatori di una squadra nel calcio | Rosa | Roster | |
| L'incontro dall'inizio alla fine | Partita | Match | "Match" in italiano (tranne "match point") |
| Una frazione della partita a racchetta | Set | Set | |
| La partita che finisce col primo set | Set unico | Single set | "1 set" |
| La partita a piu' set | Al meglio di 3, Al meglio di 5 | Best of 3, Best of 5 | "Due su tre" |
| Il tie-break a 10 che decide la partita sull'1-1 | Super tie-break; nella scelta "2 set e super tie-break" | Super tie-break | "Long tie-break", "match tie-break" |
| Una frazione del set | Game | Game | "Gioco" (scelta del proprietario, 31 ottobre 2026) |
| L'unita' del punteggio | Punto | Point | |
| Chi mette in gioco la palla | Servizio; "serve" come verbo ("Serve Rossi") | Serve | "Battuta" |
| Il racconto della partita derivato dal motore | Cronaca | Chronicle | |
| L'elenco delle partite giocate | Storico | History | "Cronologia" |
| La serata di padel con gironi e rotazione delle coppie | Serata | Evening | |
| La partita pubblicata in tempo reale sulla dashboard | Diretta | Live | |
| Il tempo del portiere nel calcio | Portiere | Keeper | |
| Il posto in campo di un giocatore nel calcio | Ruolo; i nomi e le sigle sono in `role_*` (Portiere POR, Terzino sinistro TS) | Role (Goalkeeper GK, Left back LB) | Il nome salvato nel database, che e' sempre italiano |
| Chi ha segnato un gol | Marcatore | Scorer | |
| Il punto nel calcio | Gol | Goal | |
| La sequenza delle azioni nel foglio Partita | Registro | Log | |
| Il punteggio dopo il 40-40 | Vantaggio ("AV" sulle cifre) | Advantage | |
| La squadra che ha vinto | Vince ("Vince Rossi") | wins ("Reds wins") | |
| Il game vinto da chi rispondeva | Break ("B" nei cartellini della Cronaca) | Break | |
| L'app che collega i giocatori alla dashboard | Padel Elite | Padel Elite | |
| L'orologio che parla col telefono, o no | Collegato, Scollegato | Connected, Disconnected | "Wear OS", "Connesso" |
| La partita prima del primo punto | Nuova partita; "Prepara la partita" come azione | New match; "Set up the match" | "Setup", "Configura" |
| Che cosa si gioca sul 40-40 | Killer point, Vantaggi e le altre regole di `rules_*` | Killer point, Advantage | |
| Lo studio che firma l'app (solo in fondo alle Impostazioni) | Mad Town Apps, "un'app di Cioti" | Mad Town Apps, "an app by Cioti" | "MadTown", iniziali minuscole |

Una parola che non c'e' qui si aggiunge in questa tabella nella stessa PR che la porta a schermo.
