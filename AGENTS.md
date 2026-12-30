# Interfaccia di ScoreboardEssential: istruzioni per gli agenti

L'interfaccia di questo progetto (telefono Android e orologio Wear OS) segue il design system **UI Constitution**.

Design system: <https://claude.ai/artifact/8DhrtZW85wiHTsfw1vmXSn> (sola lettura: non pubblicarci niente).
Se non riesci ad aprire il design system o i file dei token di questo progetto, fermati e chiedili al proprietario. Non progettare a memoria.

File del progetto:
- Token: ogni colore ha il nome del suo ruolo nel sistema (`background_canvas`, `text_primary`, `accent_default`, `on_accent`, `status_error`, `background_watch`...), uguale su telefono e orologio. Telefono: i ruoli sono in `mobile/src/main/res/color/<ruolo>.xml` e seguono il tema (`?attr/color<Ruolo>`); i valori dei temi sono in `values/colors.xml` (`_standard`, lo scuro), `colors_chiaro.xml` e `colors_alto_contrasto.xml`. Orologio: `wear/src/main/res/values/colors.xml`, un tema solo. Layout e codice citano il ruolo, mai il valore di un tema. Durate in `integers.xml`, misure in `dimens.xml`, ruoli Material 3 in `themes.xml` (telefono) e `theme.xml` (orologio).
- Mappatura ruolo -> token, conflitti dichiarati e scelte del progetto: `DESIGN.md`, sezione "Adattamento alla UI Constitution".
- Parole a schermo: `GLOSSARIO.md`; i testi stanno in `res/values/strings*.xml` (inglese) e `res/values-it/strings*.xml` (italiano) di ciascun modulo, mai scritti nel layout o nel codice.
- `STYLE_GUIDE.md` ("Street Vibe") e' superata: non usarla.

Prima di ogni modifica all'interfaccia:
1. Leggi nel sistema il README e le sezioni 01-adapting, 03-layout, 05-motion e 10-review; per l'orologio anche 08-wearable; per pagine, indietro, menu e cambi di forma 04-transitions.
2. Leggi i file dei token, `GLOSSARIO.md` e i componenti che esistono gia'. Riusali.
3. Dichiara il piano: gerarchia, layout, componenti riusati, stati, movimento, accessibilita', schermo stretto e carattere al 200%, conflitti.

Sempre:
- Solo token: nessun colore, spaziatura, raggio, ombra, durata o curva scritti a mano.
- Icone dalla tabella concetto -> icona di `DESIGN.md`: Material Symbols outlined, una famiglia, niente emoji; i comandi di sola icona hanno `contentDescription`.
- Ogni stato che vale, i tre temi (scuro, chiaro, alto contrasto), TalkBack e movimento ridotto.
- Ogni animazione collega due stati e usa i token condivisi.
- Pagine, indietro, menu, tastiera, rotazione e cambi di misura seguono 04-transitions; ogni transizione si controlla con fotogrammi, rallentatore x5 e interruzione prima di dirla finita.
- Ogni PR si verifica con la matrice di 09-checks e dice quali celle ha visto; `python3 scripts/misura-ui.py` conta i valori scritti a mano, i nomi doppi e i testi da tradurre, e nessuna PR fa salire un conteggio (`docs/ui-constitution/misura.md`).
- Scelte del progetto (conflitti dichiarati in `DESIGN.md`, "I cartelli: la nuova identita'"): cifre, titoli e cartellini in Anton, tutto il resto in Inter, con `tnum` dove i numeri stanno in fila e al massimo tre pesi (400, 500, 600); nessun accento colorato: l'unico colore e' quello delle squadre, e il lato 2 si riconosce anche senza (riga in fondo al foglio, barra in due tratti); `duration_flip` solo per il foglio che gira.

Identita' del progetto:
```text
Product character: tabellone sportivo (padel, tennis, calcio) da bordo campo, letto a colpo d'occhio e toccato col pollice; al polso un numero letto in mezzo secondo
Density: balanced nel contorno; in gioco un numero per lato; compact sull'orologio
Geometry: precise; orologio tondo prima, quadrato dopo
Accent behavior: restrained; l'accento e' l'inchiostro (nero sul chiaro, bianco sullo scuro e al polso), in ambient nessun colore
Motion character: precise sul telefono, calm sull'orologio
Primary domain pattern: tabellone a due meta' con punteggio tabulare, registro e Cronaca; quadrante a fasce con la coppia di cifre al centro
Distinctive visual behavior: segnapunti da palestra, due fogli appesi agli anelli che si girano a ogni punto; chiaro = fogli pieni del colore di squadra, scuro = fogli neri con cifre bianche e il colore in una riga, alto contrasto = fogli neri con contorno bianco
Identity face: Anton per cifre, titoli e cartellini
Identity field: il foglio appeso agli anelli, pieno del colore di squadra sul chiaro
Signature gesture: il foglio che si gira a ogni punto (NumberFlip, duration_flip)
Tones and accent: al primo avvio il tema del telefono; chiaro background-canvas #F7F6F4, background-surface #EAE6E2, accent-default #14110F; scuro #0F0D0C, #1F1B19, #FFFFFF; gioco e quadrante sempre su background-watch #000000; squadre predefinite arancio #FF8A1F e celeste #86CDF2
```

Finisci con il rapporto e il controllo dei pattern vietati di 10-review.
