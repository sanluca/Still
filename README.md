# Still - Minimal Zen Timer (v4.0.0)

[🇮🇹 Versione Italiana](#-versione-italiana) | [🇬🇧 English Version](#-english-version) | [▶ Google Play Store](https://play.google.com/store/apps/details?id=com.sanluca.still)

---

# 🇮🇹 Versione Italiana

## Cos'è Still?
Still è un'applicazione open source, **100% offline** (priva dei permessi `INTERNET` e `ACCESS_NETWORK_STATE`) per Android e Wear OS, disponibile su **[Google Play Store](https://play.google.com/store/apps/details?id=com.sanluca.still)** e concepita per la meditazione (Mindfulness e Vipassana). A differenza di molti altri timer sul mercato, si concentra sul minimalismo assoluto, sull'affidabilità del conteggio a schermo spento o attivo e sull'integrazione nativa e trasparente con **Google Salute (Health Connect)**.

---

## Novità della Versione 4.0.0
- **Motore Grafico 3D PBR Google Filament (`1.75.1`) su Tutti e 4 gli Stili Visivi (Smartphone)**: migrati tutti e 4 i timer (**Essenziale**, **Ruota Zen**, **Clessidra** e **Candela**, quest'ultima con nuovo **portacandela / bugia da camera in ottone spazzolato**, fiamma volumetrica reattiva all'inclinazione, scintille ascendenti e fumo allo spegnimento) a rendering 3D fisico PBR trasparente su **Google Filament** con luci dinamiche, materiali procedurali (*subsurface scattering* per la cera, vetro rifrattivo e granelli fisici 3D, superficie d'acqua increspata, anello satinato con parallasse da accelerometro), loop GPU limitato a ~40 fps con pausa automatica quando coperto da dialog e fallback 2D Canvas per le anteprime e la massima compatibilità.
- **Volume Indipendente con Ripristino Automatico (Smartphone)**: tramite `SystemMediaVolumeGuard`, campane e sottofondi ambientali suonano al livello percentuale scelto nell'app anche quando il volume multimediale del telefono è basso o azzerato, alzando silenziosamente il portante `STREAM_MUSIC` (senza popup di sistema, fino all'85% su altoparlante integrato e con tetto protettivo al 55% su cuffie Bluetooth/cavo/USB), rispettando l'eventuale azzeramento manuale coi tasti fisici durante la sessione e ripristinando automaticamente il volume originario del telefono in pausa, allo stop o a fine anteprima.
- **Impostazioni a 4 Schede Adattive & Dialoghi Uniformati (Smartphone & Tablet)**: nuova organizzazione a schede (**Campane**, **Ambiente**, **Stile**, **Sistema**) con *navigation rail* su landscape/tablet e contenitore adattivo condiviso (`StillAdaptiveDialog`) su tutti i dialoghi dell'app (Impostazioni, Statistiche, Dettaglio giorno, Preset, Promemoria, Guida, Novità e Privacy) per garantire leggibilità su schermi compatti (320–360 dp), caratteri grandi e tablet.
- **Supporto Completo a 5 Lingue & Miglioramenti Wear OS (Ambient Mode, Pausa Persistente, Tile & Temi Stagionali)**: aggiunta la localizzazione completa in **Spagnolo**, **Francese** e **Tedesco** accanto a **Italiano** e **Inglese** su tutti e 3 i moduli (`:core`, `:app`, `:wear`). Su Wear OS introdotti protezione anti-burn-in in Ambient Mode, ritorno automatico al timer in ambient, persistenza dello stato in pausa del timer, bordo perimetrale sul **Tile** con tocco su tutta la superficie, allineamento dei temi stagionali OLED e ottimizzazioni multi-quadrante (da 192 dp a 227+ dp).
- **Ottimizzazione Memoria, R8 & Conformità Android 15–16 (Smartphone & Wear OS)**: snellimento delle regole R8/ProGuard con rimozione dei vincoli package-wide ridondanti (−89% di elementi bloccati su Wear OS e −88% su smartphone per un minore consumo di RAM e dimensioni DEX ridotte), icone adattive e asset grafici ridimensionati alle densità native (`drawable-xxxhdpi` `432×432 px` e `drawable-nodpi` per l'anteprima Tile) per azzerare l'upsampling bitmap in memoria, orientamento adattivo libero su tablet/pieghevoli (`sw >= 600dp`), Predictive Back, disaccoppiamento completo di `BOOT_COMPLETED` dal Foreground Service (Android 15+) e allineamento nativo a pagine da **16 KB**.

## Novità della Versione 3.2.0
- **13 Campane Tibetane Reali (`.ogg` in `:core`) con Sovrapposizione Naturale (Smartphone & Wear OS)**: sostituiti i 9 timbri sintetizzati con **13 registrazioni reali di campane e ciotole tibetane** (da **Pixabay**, condivise nel modulo `:core` e riprodotte tramite `MediaPlayer` con risonanza sovrapposta naturale sui rintocchi multipli e curva quadratica del volume): *Ciotola tibetana*, *Campanella pura*, *Gong tibetano*, *Campana del tempio*, *Campana Zen acuta*, *Campana armonica*, *Ciotola calda*, *Ciotola in Mi♭*, *Gong del monaco*, *Tocco chiaro*, *Campana profonda*, *Ciotola grave* e *Ciotola naturale*.
- **Frase Contemplativa all'Apertura (Smartphone)**: all'avvio a freddo (quando nessuna sessione è attiva o in pausa) compare un breve overlay in dissolvenza (*"Ricordati: tutto è impermanente."* / *"Remember: everything is impermanent."*), chiudibile immediatamente con un tocco in qualsiasi punto o con il tasto Indietro.
- **Scheda Guida Offline (`?`) & Dialogo "Novità" (Smartphone)**: aggiunto nella barra superiore il pulsante **`?`** che apre una guida interamente offline in tre sezioni (*Come meditare*, *Cos'è Still*, *Privacy in breve*), insieme a un dialogo *Novità* mostrato una sola volta per versione in sequenza ordinata all'avvio senza sovrapposizioni.
- **Selettore Battito `Off` / `On`, Fix `OngoingActivity` & Apertura Diretta dal Tile (Wear OS)**: nelle impostazioni dell'orologio è presente un selettore **Rileva battito (`Off` / `On`)** persistente (quando è `Off` il Service si avvia con il solo tipo `specialUse` senza registrare il sensore cardiaco né inviare BPM, e si riallinea automaticamente se il permesso viene revocato dalle impostazioni di sistema). Aggiornata `wear-ongoing` alla `1.1.0`, corretto l'aggiornamento dinamico di `OngoingActivity` al passaggio preparazione → meditazione attiva → tempo extra, e il tocco sulla **Scheda Rapida (Tile)** apre ora sempre la pagina principale del timer anziché l'ultima sottopagina visitata.
- **Modulo Condiviso `:core`, Refactoring Modulare & 26 Unit Test**: introdotto il modulo libreria interno `:core` (`com.sanluca.still.core`) per condividere tra `:app` e `:wear` il motore campane (`BellAudioPlayer`), i 13 file `.ogg` e le relative traduzioni, l'aptica (`HapticUtils`) e le utility comuni (`StillCoreUtils`). File di grandi dimensioni suddivisi per responsabilità, state holder dedicati (`StillScreenStateHolder`, `WearScreenStateHolder`), controller centralizzato per l'anteprima audio (`AudioPreviewController`), wrapper `@Immutable` per stati/azioni UI, canale unico `StateFlow` su Wear OS (rimosso il `BroadcastReceiver` ridondante) e suite di **26 unit test JVM** (`:core`, `:app`, `:wear`).

## Novità della Versione 3.1.0
- **Audio Focus & Gestione Disconnessione Cuffie (Smartphone)**: gestione automatica di Audio Focus e `ACTION_AUDIO_BECOMING_NOISY` (scollegamento cuffie Bluetooth o via cavo) sia sui sottofondi `Media3 ExoPlayer` sia sul bordone 136.1 Hz (`AudioTrack`), con arresto e rilascio pulito delle risorse. Eliminato il doppio ducking quando le campane suonano sopra un sottofondo attivo.
- **Conformità Android 15–16 (`targetSdk 36`) & Accessibilità UI**: aggiornamento a `activity-compose 1.13.0` e `fragment-ktx 1.8.9`, sfondo atmosferico full-bleed edge-to-edge, ridimensionamento automatico `TextAutoSize.StepBased` su timer circolari e giorni del calendario, layout adattivi per caratteri grandi su telefono e orologio (`FlowRow` per il volume su quadranti 192×192 dp) e nota Health Connect localizzata IT/EN.
- **Stabilità Foreground Service, Data Layer & Wear OS Tile**: `SupervisorJob()` e tipo esplicito `FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK` su `StillTimerService` (Android 14+), validazione difensiva dei dati in arrivo da Wear OS (`WearListenerService`), aggiornamento automatico del Wear OS Tile al cambio tema, nuova anteprima dedicata `tile_preview.png` e sincronizzazione più robusta tra Service e UI sull'orologio.

## Novità della Versione 3.0.0
- **Sottofondi Sonori Reali in Loop (Media3 ExoPlayer), File Personali & Bordone 136.1 Hz (Smartphone)**:
  - **6 tracce ambientali `.ogg` integrate** (provenienti da **Pixabay**) riprodotte in loop continuo senza stacchi tramite **Jetpack Media3 ExoPlayer**: **Pioggia leggera**, **Pioggia dolce**, **Uccelli e pioggia**, **Onde**, **Fiume** e **Foresta**.
  - **Bordone 136.1 Hz (Om)** sintetizzato proceduralmente in streaming PCM 16-bit stereo (`AudioTrack`) con quinta giusta, sub-ottava, ottava superiore, detune binaurale (±0.28 Hz) e lento respiro armonico.
  - **File audio personale (`.mp3` / `.ogg`)**: possibilità di caricare una propria traccia locale tramite il selettore file nativo di Android (*Storage Access Framework* / `OpenDocument`), salvando in modo persistente URI e nome del file con gestione sicura se il file viene spostato o eliminato.
  - Include dissolvenze *raised-cosine* morbide (2.5 s in ingresso, 2.0 s in uscita), **ducking automatico** (attenuazione al 35%) mentre suona una campana, anteprima live e controllo volume a step (`−`/`+`, 10%–100%) con curva quadratica percettiva.
- **9 Campane Sintetizzate in PCM a 16-bit & Feedback Aptico Morbido (Smartphone & Wear OS)**: ai 4 timbri classici (**Gong** 216 Hz, **Quarzo** 432 Hz, **Keisu** 528 Hz, **Tingsha** 2640 Hz) si aggiungono **5 campane soft** con attacco morbido e riverbero leggero: **Carillon** (880 Hz), **Ciotola d'acqua** (392 Hz), **Ciotola morbida** (256 Hz), **Piuma** (660 Hz) e **Gong morbido** (196 Hz), disponibili sia su telefono (campana principale e intermedia) sia su orologio. Le campane rispettano il volume multimediale scelto dall'utente senza modificare il volume hardware di sistema, e la vibrazione (`triggerHapticGong`) usa un **singolo impulso morbido con salita e discesa graduale** (1 rintocco soft all'inizio/intervallo, 3 rintocchi soft alla fine).
- **4 Stili Visivi (con "Essenziale" predefinito)**:
  - **Essenziale (predefinito)**: timer puro e contemplativo con sole cifre centrate e una sottile traccia circolare minimale di avanzamento; un tocco avvia o mostra/nasconde le cifre.
  - **Ruota Zen**: geometrie tangenziali discrete in controluce, cursore a brace d'incenso con bagliore radiale additivo (`BlendMode.Plus`) e scia luminosa.
  - **Clessidra 3D**: fisica della sabbia con concavità a imbuto superiore, cumulo conico inferiore (~30°), inerzia elastica (`spring`) e 40 granelli indipendenti a caduta lenta.
  - **Candela 3D**: laghetto concavo di cera fusa, colature asimmetriche, stoppino curvo con brace incandescente, fiamma organica (con `RuntimeShader` AGSL su Android 13+ e fallback Canvas) e **brace residua con filo di fumo procedurale** (~3.8 s) allo spegnimento.
- **Single Source of Truth (`StateFlow`), Calendario & Backup CSV**: su smartphone `StillTimerService` è la fonte unica dello stato del timer (riaggancio automatico della UI anche se Android ricrea `MainActivity`, chiusura pulita del Foreground Service solo al termine della dissolvenza audio), notifica foreground con icona monocromatica dedicata di Still, protezione dal gesto Indietro (`BackHandler`), **calendario mensile** nello storico con dettaglio giornaliero, **statistiche BPM** (media complessiva e range per singola sessione) ed **esportazione/importazione in formato CSV UTF-8** (compatibile con `,` e `;`, validazione campi/BPM e deduplicazione automatica).
- **Esperienza Completa su Wear OS**: persistenza dell'ultima durata selezionata, conto alla rovescia di preparazione, **Complicazione per quadrante** (*Watch Face Complication* `StillComplicationService`), 9 timbri selezionabili da polso e **rilevazione silenziosa del battito cardiaco** tramite il permesso locale `BODY_SENSORS`, pulsante discreto *"Autorizza Battito"* nelle impostazioni dell'orologio e invio dei dati BPM allo storico locale del telefono.
- **Preset di Meditazione Personalizzabili (Smartphone)**: crea, modifica ed elimina preset completi dalle **Impostazioni** (*Gestisci Preset*) e richiamali al volo dal pulsante compatto **`P`** nella barra superiore, mantenendo la schermata principale pulita. Ogni parametro del preset (durata o `∞`, preparazione, campana principale e volume, modalità avviso, campana intermedia e timbro, sottofondo sonoro o file `.mp3`/`.ogg` dedicato e volume, stile visivo, tema colori e Non Disturbare) è opzionale: i campi lasciati su *Globale* ereditano le impostazioni principali, mentre selezionando **Nessuno** si tornano a usare tutte le impostazioni globali senza sovrascriverle. La selezione prepara il preset senza avviare automaticamente il timer.
- **Promemoria di Meditazione Discreti e Silenziosi (Smartphone)**: disabilitati di default e configurabili dalle **Impostazioni** (*Promemoria Meditazione*), consentono di impostare un orario e la frequenza (*Ogni giorno*, *Giorni scelti*, *Ogni 2 giorni*, *Ogni 3 giorni*). La notifica usa un canale Android nativo silenzioso di default (solo visiva, senza suono né vibrazione), personalizzabile liberamente dalle impostazioni di notifica di Android, e viene **saltata automaticamente sotto il cofano** se hai già meditato oggi (su telefono o su orologio sincronizzato) o se una sessione è in corso. Solo su smartphone, così Android inoltra naturalmente la notifica anche allo smartwatch abbinato.
- **Interfaccia Essenziale & Refactoring Modulare**: rimozione completa di emoji e icone decorative dall'interfaccia di app e orologio, controlli volume coerenti a step (`−`/`+`), allineamento completo delle traduzioni EN/IT, stato DND isolato in `SharedPreferences` dedicata esclusa dal backup (`still_dnd_state`) e codice riorganizzato in moduli separati su `:app` e `:wear`.

---

## Come funziona l'App

### 📱 App Smartphone (Android)
- **4 Stili Visivi 3D PBR (Essenziale, Ruota Zen, Clessidra & Candela)**: scegli nelle impostazioni tra **Essenziale** (predefinito), **Ruota Zen** (stagno con increspature e goccia luminosa), **Clessidra** (fisica 3D della sabbia e 40 granelli indipendenti) e **Candela** (cera traslucida con *subsurface scattering*, fiamma volumetrica e fumo allo spegnimento), tutti renderizzati in 3D PBR tramite **Google Filament** a ~40 fps (con fallback 2D Canvas e arresto del loop in pausa/stop/dialog). Tocca il timer in corso per nascondere o mostrare le cifre.
- **Impostazioni a 4 Schede Adattive**: le opzioni sono organizzate in 4 sezioni chiare (**Campane**, **Ambiente**, **Stile**, **Sistema**) con adattamento automatico per smartphone compatti, standard e tablet.
- **4 Temi Stagionali OLED**: scegli nelle impostazioni tra **Primavera**, **Estate**, **Autunno** e **Inverno**, calibrati su sfondo nero OLED per ridurre l'affaticamento visivo e il consumo energetico.
- **Regolazione del Tempo (Anche a Sessione Avviata)**: imposta la durata o seleziona **∞ (Infinito)** per una sessione senza limiti. Puoi usare i pulsanti `-5m`, `-1m`, `+1m` e `+5m` sia prima di partire sia **in tempo reale durante la meditazione** (o in pausa) per allungare o accorciare la sessione senza interromperla, con indicazione del tempo iniziale sotto il timer.
- **Ritardo Iniziale (Preparazione)**: imposta un tempo di preparazione in secondi dalle impostazioni: Still gestisce il conto alla rovescia (*"Preparati"*) direttamente nel Foreground Service prima di far suonare il gong di inizio sessione.
- **13 Campane Tibetane Reali & Modalità Avviso**: 13 registrazioni reali `.ogg` di campane e ciotole tibetane (da **Pixabay**, condivise nel modulo `:core`) riprodotte tramite `MediaPlayer` con sovrapposizione naturale dei rintocchi (**Ciotola tibetana**, **Campanella pura**, **Gong tibetano**, **Campana del tempio**, **Campana Zen acuta**, **Campana armonica**, **Ciotola calda**, **Ciotola in Mi♭**, **Gong del monaco**, **Tocco chiaro**, **Campana profonda**, **Ciotola grave**, **Ciotola naturale**), con regolazione del volume a step (`−`/`+`, 20%–100%, curva quadratica percettiva e portante audio indipendente dal volume multimediale basso/muto del telefono, con limite protettivo in cuffia e ripristino automatico del volume originario a fine sessione), modalità di avviso (*Entrambi*, *Campane*, *Vibrazione*) e vibrazione aptica morbida a singolo impulso modulato (1 rintocco all'inizio/intervallo, 3 alla fine).
- **Sottofondo Sonoro (Tracce Pixabay, Bordone 136.1 Hz & File Personale)**: scegli dalle impostazioni tra *Spento*, 6 ambienti reali `.ogg` in loop continuo (*Pioggia leggera*, *Pioggia dolce*, *Uccelli e pioggia*, *Onde*, *Fiume*, *Foresta* — da **Pixabay**), il *Bordone* sintetizzato a 136.1 Hz oppure un **file audio personale (`.mp3` / `.ogg`)** scelto dal telefono via *Storage Access Framework*. Il sottofondo entra con dissolvenza morbida dopo la preparazione, si attenua dolcemente durante i rintocchi delle campane e sfuma gradualmente in pausa o allo stop, con regolazione volume a step (`−`/`+`, 10%–100%).
- **Campana Intermedia con Timbro Dedicato**: se attivata dalle impostazioni (es. ogni 5, 10 o 15 minuti), puoi scegliere tra tutti i 13 timbri il richiamo intermedio dedicato (predefinito su **Campanella pura**), indipendente dal timbro di inizio/fine meditazione.
- **Preset di Meditazione (`P`)**: gestisci i tuoi profili nelle **Impostazioni** (*Gestisci Preset*) con supporto a tutti i parametri dell'app (tutti opzionali con fallback sulle impostazioni globali e scorciatoia *Usa attuali* / *Tutto globale*) e selezionali dalla barra superiore con **`P`** (oppure **Nessuno** per i globali). L'avvio resta sempre manuale tramite *Inizia Meditazione* o toccando Candela, Clessidra, Ruota Zen o Essenziale.
- **Non Disturbare Automatico (DND)**: se abilitato e autorizzato nelle impostazioni di sistema, Still attiva automaticamente la modalità Non Disturbare all'avvio della sessione e salva il filtro precedente in un file dedicato (`still_dnd_state`, escluso dal backup) per ripristinarlo in sicurezza in pausa, allo stop o al rientro dopo una chiusura forzata.
- **Promemoria di Meditazione (Opzionali e Silenziosi)**: disabilitati di default e configurabili nelle **Impostazioni** con orario e frequenza (*Ogni giorno*, *Giorni scelti*, *Ogni 2 giorni*, *Ogni 3 giorni*). Utilizzano un canale Android nativo silenzioso di default (senza suono né vibrazione, personalizzabile dalle impostazioni di sistema di Android), si riprogrammano localmente dopo riavvii o cambi d'orario senza usare server esterni, saltano automaticamente l'avviso se hai già meditato nella giornata e aprono Still al tocco per scegliere liberamente come meditare.
- **Overtime (Minuti Extra)**: al raggiungimento del tempo previsto suonano 3 rintocchi finali della campana principale. Il timer continua a conteggiare i minuti extra (Overtime), consentendoti di decidere se salvare solo il tempo pianificato oppure includere i minuti extra.
- **Schermo Attivo, Foreground Service `StateFlow` & Protezione Back**: durante la sessione lo schermo rimane attivo (`FLAG_KEEP_SCREEN_ON`) e il tasto/gesto Indietro è bloccato (`BackHandler`) per evitare interruzioni accidentali. Il *Foreground Service* (`StillTimerService`, tipo `mediaPlayback`) con `PARTIAL_WAKE_LOCK` dinamico, icona monocromatica dedicata, stato esposto via `StateFlow` e chiusura differita dopo la dissolvenza audio garantisce conteggio rigoroso su `SystemClock.elapsedRealtime()` e riaggancio automatico della UI anche se l'Activity viene ricreata dal sistema.
- **Calendario Mensile, Storico Locale, BPM & Backup CSV**: ogni sessione viene registrata nello **Storico Locale (`≡`)** con statistiche, serie di giorni consecutivi (attuale e record), media complessiva del battito cardiaco, **calendario mensile interattivo** con dettaglio giornaliero (inclusi gli eventuali BPM rilevati dall'orologio) e funzioni di **Esporta / Importa in CSV UTF-8** tramite selettore di sistema (supporto `,` e `;` per Excel/Calc e deduplicazione automatica).
- **Coda di Sincronizzazione & Risincronizzazione Google Salute**: se Google Salute è collegato, ogni sessione viene sincronizzata senza duplicati (`clientRecordId`); se temporaneamente non disponibile o proveniente dall'orologio, viene accodata e inviata automaticamente al rientro. Con **"Risincronizza storico"** puoi inviare tutto lo storico pregresso in un solo tocco.
- **Aggiornamenti In-App (Play Store)**: all'apertura (solo quando nessuna meditazione è in corso), l'app verifica in modo silenzioso la presenza di aggiornamenti su Google Play proponendo il download flessibile in background.

### ⌚ App Orologio (Wear OS)
- **Interfaccia Ottimizzata per Schermi Circolari**: navigazione fluida a pagine (`VerticalPager` e `HorizontalPager`) con anello di avanzamento, pulsanti `[-]` / `[+]`, supporto alla **corona rotante / ghiera**, protezione dal gesto Indietro durante la sessione e **persistenza dell'ultima durata selezionata** (inclusa modalità `∞`).
- **13 Campane Tibetane Reali & Feedback Aptico Morbido**: riproduzione tramite `MediaPlayer` di tutte e 13 le campane reali `.ogg` dal modulo condiviso `:core` con anteprima al tocco, rispetto del volume di sistema e rintocco aptico morbido a singolo impulso con rampa graduale (`triggerHapticGong`: 1 vibrazione soft all'inizio, 3 vibrazioni soft all'overtime, con fallback breve sui dispositivi senza controllo d'ampiezza).
- **Impostazioni Complete da Polso**: scorrendo accedi a **Modalità avviso** (*Entrambi*, *Campane*, *Vibraz.*), **Volume campana** (20%–100%), selettore **Rileva battito** (`Off` / `On`), selettore completo dei **13 timbri**, **Tema stagionale** e **Ritardo di preparazione**.
- **Rilevazione Silenziosa del Battito Cardiaco (Opzionale)**: attivabile o disattivabile in qualsiasi momento dalle impostazioni dell'orologio. Quando è attiva e autorizzata (permesso locale `BODY_SENSORS`), `StillTimerService` esegue un campionamento leggero e intermittente del sensore cardiaco durante la meditazione attiva, senza mai mostrare numeri sull'orologio; quando è spenta il sensore non viene registrato e la sessione viene sincronizzata senza BPM. Alla chiusura della sessione, gli eventuali valori sintetici (iniziale, finale, medio) vengono inviati allo storico locale del telefono tramite `Wearable Data Layer` (mai a Health Connect).
- **Modalità Ambient & Risparmio Energetico**:
  - L'Activity implementa `AmbientModeSupport` (Always-on a 1 Hz su sfondo nero puro `Color.Black` per preservare la batteria e prevenire il burn-in OLED).
  - `StillTimerService` utilizza `PARTIAL_WAKE_LOCK` dinamico, notifica con icona dedicata di Still e *Ongoing Activity* sul quadrante per rientrare subito nella sessione.
- **Scheda Rapida (Tile) & Complicazione Quadrante**: include sia una **Scheda rapida Wear OS** (`StillTileService`, che apre sempre direttamente la pagina principale del timer) sia una **Complicazione per il quadrante** (`StillComplicationService`, tipi `SHORT_TEXT` e `MONOCHROMATIC_IMAGE`) per avviare Still con un tocco.

---

## 🔒 Integrazione con Google Salute (Health Connect) & Privacy

Still adotta un approccio rigoroso e trasparente alla tutela dei dati personali:

- **100% Offline, Zero Permessi di Rete (`INTERNET` e `ACCESS_NETWORK_STATE`)**: nessuno dei moduli dichiara `INTERNET` né `ACCESS_NETWORK_STATE`; nessun server, nessun account, zero pubblicità e zero tracker.
- **Mindfulness Nativa (Non come Esercizio)**: le sessioni vengono salvate come record nativi `MindfulnessSessionRecord` (`MINDFULNESS_SESSION_TYPE_MEDITATION`, titolo *"Still"*, `Metadata.activelyRecorded`) nella sezione **Mindfulness / Benessere mentale** di Google Salute.
- **Permessi Minimi di Sola Scrittura su Health Connect**: Still richiede unicamente `WRITE_MINDFULNESS` (`android.permission.health.WRITE_MINDFULNESS`) e **non legge alcun dato** da Health Connect.
- **Battito Cardiaco Opzionale Solo Locale su Wear OS**: se l'utente concede il permesso locale `BODY_SENSORS` sull'orologio, i BPM sono letti solo localmente dal sensore hardware durante la sessione e salvati nello storico locale del telefono, senza invio a Health Connect o a terze parti.
- **Informativa sui Permessi di Sistema**: supporta gli intent nativi `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE` (Android 13) e `android.intent.action.VIEW_PERMISSION_USAGE` protetto da `START_VIEW_PERMISSION_USAGE` (Android 14+).
- L'informativa completa è consultabile nel file [PRIVACY.md](PRIVACY.md).

---

## 🛠️ Scelte Tecniche e Architettura
- **Versione**: `4.0.0`
- **Architettura 100% Offline, Ottimizzazione Memoria R8 & Compatibilità Play Store**: nessun permesso `INTERNET` né `ACCESS_NETWORK_STATE` in `:core`, `:app` e `:wear`; `targetSdk 36` (Android 16) su `:app` e `targetSdk 35` su `:wear`, shrinking R8 full-mode basato sulle consumer rules ufficiali degli AAR (zero regole `PACKAGE_WIDE`), asset grafici alle densità native (`drawable-xxxhdpi` `432×432 px` e `drawable-nodpi`) senza upsampling in RAM, Predictive Back (`enableOnBackInvokedCallback="true"`), orientamento adattivo runtime (verticale su smartphone, libero su tablet/pieghevoli `sw >= 600dp` e in multi-finestra con `android.hardware.screen.portrait` `required="false"`), librerie native `.so` allineate a pagine da **16 KB**; backup selettivo su `:app` (`still_prefs.xml` incluso, `still_dnd_state.xml` e `still_volume_guard_state.xml` esclusi) e `allowBackup="false"` su `:wear`.
- **Struttura Modulare (`:core`, `:app`, `:wear`)**:
  - **`:core`** (`com.sanluca.still.core`, `minSdk 26`): libreria condivisa tra telefono e orologio con `BellAudioPlayer` (catalogo 13 campane `.ogg`, `MediaPlayer` con sovrapposizione e risorse localizzate EN/IT/ES/FR/DE), `HapticUtils` (`triggerHapticGong`, `cancelGongVibration`) e `StillCoreUtils` (`formatTime`, costanti `ALERT_MODE_*` e costanti Data Layer condivise).
  - **`:app`**: `MainActivity`, `StillScreenStateHolder`, `StillTimerService`, `AmbientSoundPlayer`, `AudioPreviewController`, `SystemMediaVolumeGuard`, `StillTopBar`, `StillTimerCenterStage`, `StillBottomControls`, `StillBellDropdown`, `StillAdaptiveDialog`, `StillSettingsDialog`, `StillStatsDialog`, `StillInfoDialogs`, `StillPresetListDialogs`, `StillPresetEditorDialog`, `StillReminderDialog`, `MeditationReminder`, `StillPreferences`, `SessionHistoryStore`, `SessionPresetStore`, `DoNotDisturb`, `HealthConnectManager`, `HealthSync`, `WearListenerService`, `EssentialTimerGraphic`, `ZenWheelGraphic`, `HourglassGraphic`, `CandleGraphic`, `FilamentSceneCommon`, `FilamentEssentialScene`, `FilamentZenWheelScene`, `FilamentHourglassScene`, `FilamentCandleScene`.
  - **`:wear`**: `MainActivity`, `WearScreenStateHolder`, `StillTimerService`, `WearHeartRateTracker`, `WearOngoingActivityHelper`, `WearTimerPage`, `WearSettingsPage`, `WearSettingsComponents`, `WearPreferences`, `PhoneSync`, `StillTileService`, `StillComplicationService`.
- **UI Dichiarativa, Stato `@Immutable` & Motore 3D PBR**: realizzata con **Jetpack Compose Material 3**, data class `@Immutable` per stati/azioni UI e rendering **Google Filament 3D PBR (`1.75.1`)** su smartphone per tutti e 4 gli stili (con fallback 2D `Canvas` e loop `withFrameNanos` limitati a ~40 fps che si arrestano automaticamente in pausa, stop o quando coperti da un dialog).
- **Test Unitari**: suite di **33 unit test JVM** distribuiti sui tre moduli (`:core`, `:app`, `:wear`) a copertura di catalogo campane, formattazione tempi, gestione volume indipendente, storico/CSV, preset, promemoria, preferenze, calcolo BPM e logica di sincronizzazione.
- **Health Connect Client**: utilizza le API ufficiali `androidx.health.connect.client.HealthConnectClient` con controlli difensivi sui permessi e coda offline.
- **Servizi in Background e Affidabilità**:
  - Smartphone: `ForegroundService` (`mediaPlayback`) come *Single Source of Truth* via `StateFlow` + `PARTIAL_WAKE_LOCK` dinamico calibrato sulla durata e chiusura pulita post-dissolvenza.
  - Orologio: `ForegroundService` (`specialUse|health`, proprietà `Meditation timer and background chime`, con tipo `health` attivato dinamicamente su Android 14+ solo se il rilevamento battito è attivo nelle impostazioni e il permesso è concesso) esposto alla UI tramite singolo canale `StateFlow` con buffering in Ambient Mode, campionamento HR delegato a `WearHeartRateTracker`, *Ongoing Activity* (`wear-ongoing:1.1.0`) gestita da `WearOngoingActivityHelper` ad ogni cambio fase e risveglio della schermata di salvataggio a fine sessione.
- **Motore Audio (`MediaPlayer`, `Media3 ExoPlayer` & `AudioTrack` PCM)**:
  - **13 campane tibetane `.ogg`** in `:core` riprodotte tramite `MediaPlayer` con sovrapposizione naturale dei rintocchi multipli e curva quadratica del volume.
  - **6 sottofondi ambientali `.ogg` e file locali `.mp3`/`.ogg`** su `:app` riprodotti in loop continuo tramite **Jetpack Media3 ExoPlayer**.
  - **Bordone 136.1 Hz (Om)** su `:app` sintetizzato proceduralmente in streaming PCM 16-bit stereo a 44.1 kHz tramite `AudioTrack` con inviluppo anti-click (*raised-cosine*).
- **Lingue Supportate**: Italiano, Inglese, Spagnolo, Francese e Tedesco (sia su smartphone che su smartwatch).
- **Requisiti di Sistema**:
  - **Smartphone**: Android 8.0+ (`minSdk 26`).
  - **Smartwatch**: Wear OS 2.0+ / Google Pixel Watch (`minSdk 28`).

---

## 🎵 Crediti Audio (Pixabay)

Tutti i file audio `.ogg` integrati nell'app provengono da **[Pixabay](https://pixabay.com/)** e sono distribuiti secondo la **Pixabay Content License** (separata dalla licenza GPLv3 del codice sorgente).

**6 sottofondi ambientali** (`app/src/main/res/raw/`):
- `liecio_light_rain_109591.ogg` — *Light Rain* (liecio, Pixabay)
- `eryliaa_gentle_rain_for_relaxation_and_sleep_337279.ogg` — *Gentle Rain for Relaxation and Sleep* (eryliaa, Pixabay)
- `nikvideomaker_uccelli_e_la_pioggia_252092.ogg` — *Uccelli e la pioggia* (nikvideomaker, Pixabay)
- `places_atmosphere_nature_onde_del_mare_sulla_spiaggia_379986.ogg` — *Onde del mare sulla spiaggia* (places_atmosphere_nature, Pixabay)
- `nils_vega_river_sounds_547976.ogg` — *River Sounds* (nils_vega, Pixabay)
- `soundreality_nature_forest_sound_537925.ogg` — *Nature Forest Sound* (soundreality, Pixabay)

**13 campane e ciotole tibetane** (`core/src/main/res/raw/`):
- `campane_tibetane_freesound_community_singing_bowl_81915.ogg` — *Singing Bowl* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_singing_bell_hit_1_105400.ogg` — *Singing Bell Hit 1* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_singing_bowl_gong_69238.ogg` — *Singing Bowl Gong* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_temple_chiming_bowl_singing_bowl_72080.ogg` — *Temple Chiming Bowl* (freesound_community, Pixabay)
- `campane_tibetane_alex_jauk_zen_tone_high_202554.ogg` — *Zen Tone High* (alex_jauk, Pixabay)
- `campane_tibetane_creative_spark_singing_bowl_248904.ogg` — *Singing Bowl* (creative_spark, Pixabay)
- `campane_tibetane_freesound_community_singing_bowl_hit_3_33366.ogg` — *Singing Bowl Hit 3* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_e_flat_tibetan_singing_bowl_struck_38746.ogg` — *E-Flat Tibetan Singing Bowl* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_043238_gong_bell_monkay39s_singing_bowl_modified_61150.ogg` — *Gong Bell Monk's Singing Bowl* (freesound_community, Pixabay)
- `campane_tibetane_chisper_singing_bowl_strike_638373.ogg` — *Singing Bowl Strike* (chisper, Pixabay)
- `campane_tibetane_freesound_community_singing_bowl_strike_sound_84682.ogg` — *Singing Bowl Strike Sound* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_singing_bowl_male_frequency_29714.ogg` — *Singing Bowl Male Frequency* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_singing_bowl_23042017_01_raw_71015.ogg` — *Singing Bowl Raw* (freesound_community, Pixabay)

---

## 📄 Licenza (GNU GPLv3)

Copyright (C) 2026 **sanluca**

Questo progetto è software libero e gratuito, rilasciato sotto licenza **[GNU General Public License v3.0 (GPLv3)](LICENSE)**.

Sei libero di usare, studiare, condividere e modificare il codice a condizione di:
1. Mantenere l'attribuzione e il copyright dell'autore originale (**`sanluca`**).
2. Indicare chiaramente le eventuali modifiche apportate.
3. Distribuire qualsiasi versione modificata o derivata gratuitamente con codice sorgente aperto sotto la stessa licenza **GPLv3**.

💬 **Nota dell'autore:** Se utilizzi, modifichi o migliori questo progetto, **fammelo sapere** aprendo una *Issue* o una *Pull Request* qui su GitHub!

---

# 🇬🇧 English Version

## What is Still?
**Still** is a **100% offline** (zero `INTERNET` and `ACCESS_NETWORK_STATE` permissions), open-source meditation timer for Android smartphones and Wear OS smartwatches (Mindfulness and Vipassana), available on **[Google Play Store](https://play.google.com/store/apps/details?id=com.sanluca.still)**. Unlike bloated commercial apps, Still focuses on absolute minimalism, rock-solid background timing, and native, privacy-first integration with **Google Health Connect**.

---

## What's New in Version 4.0.0
- **Google Filament 3D PBR Rendering (`1.75.1`) Across All 4 Visual Styles (Smartphone)**: migrated all 4 timers (**Essential**, **Zen Wheel**, **Hourglass**, and **Candle**, featuring a new **brushed-brass chamberstick holder**, tilt-reactive volumetric flame, rising glowing sparks, and extinguishing smoke wisp) to transparent **Google Filament** 3D PBR rendering with dynamic lighting and procedural materials (subsurface-scattered wax, refractive glass with 3D sand physics, rippled water pond, satin ring with accelerometer parallax), capped at ~40 fps with automatic pause when covered by dialogs and a 2D Canvas fallback for previews and broad device compatibility.
- **Independent Audio Volume with Automatic Restore (Smartphone)**: via `SystemMediaVolumeGuard`, bells and ambient soundscapes play at the percentage selected inside the app even when the phone's media volume is low or muted, silently lifting the `STREAM_MUSIC` carrier (with no system popup, up to 85% on the built-in speaker and capped at a hearing-safe 55% on Bluetooth/wired/USB headphones), honoring manual mute via physical volume keys during a session, and automatically restoring the phone's original media volume on pause, stop, or preview end.
- **4-Tab Adaptive Settings & Unified Responsive Dialogs (Phone & Tablet)**: organized settings into 4 focused tabs (**Bells**, **Ambient**, **Style**, **System**) with a side navigation rail on landscape/tablets and a shared adaptive dialog container (`StillAdaptiveDialog`) across all app dialogs (Settings, Statistics, Day Detail, Presets, Reminders, Guide, What's New, and Privacy) for clean legibility on compact phones (320–360 dp), large fonts, and tablets.
- **Full 5-Language Support & Wear OS Refinements (Ambient Mode, Persisted Pause, Tile & Seasonal Themes)**: added complete **Spanish**, **French**, and **German** localizations alongside **English** and **Italian** across all 3 modules (`:core`, `:app`, `:wear`). On Wear OS, added Ambient Mode burn-in protection, automatic return to the timer on ambient entry, persisted paused timer state, a full-surface clickable **Tile** with perimeter arc, aligned seasonal OLED themes, and multi-watch layout polish (192 dp to 227+ dp).
- **Memory, R8 & Android 15–16 Compliance Optimizations (Phone & Wear OS)**: streamlined R8/ProGuard configuration removing redundant package-wide keep rules (−89% locked R8 seeds on Wear OS and −88% on smartphone for lower RAM usage and smaller DEX footprint), native-density adaptive icon foregrounds and Tile preview assets (`drawable-xxxhdpi` `432×432 px` and `drawable-nodpi`) eliminating runtime bitmap upsampling in memory, adaptive unlocked orientation on tablets/foldables (`sw >= 600dp`), Predictive Back, strict `BOOT_COMPLETED` decoupling from Foreground Services (Android 15+), and **16 KB** ELF native page alignment.

## What's New in Version 3.2.0
- **13 Real Tibetan Bell Recordings (`.ogg` in `:core`) with Natural Overlap (Phone & Wear OS)**: replaced the 9 synthesized timbres with **13 real Tibetan singing bowl and bell recordings** (sourced from **Pixabay**, shared in the `:core` module, and played via `MediaPlayer` with natural overlapping decay on multi-strike chimes and a perceptual quadratic volume curve): *Tibetan Bowl*, *Pure Bell*, *Tibetan Gong*, *Temple Bowl*, *High Zen Bell*, *Harmonic Bowl*, *Warm Bowl*, *E-Flat Bowl*, *Monk's Gong*, *Bright Strike*, *Deep Bowl*, *Low Bowl*, and *Natural Bowl*.
- **Contemplative Launch Quote Overlay (Smartphone)**: on cold launch (when no session is running or paused), a brief fade-in/fade-out quote appears (*"Remember: everything is impermanent."*), dismissible immediately by tapping anywhere or pressing Back.
- **Offline Guide (`?`) & One-Time "What's New" Dialog (Smartphone)**: added a **`?`** button in the top bar opening a fully offline three-section guide (*How to meditate*, *What is Still*, *Privacy at a glance*), alongside a versioned *What's New* dialog shown once per release in coordinated startup order without overlapping other prompts.
- **Heart Rate `Off` / `On` Toggle, `OngoingActivity` Fix & Direct Tile Launch (Wear OS)**: watch settings provide a persistent **Heart rate (`Off` / `On`)** toggle (when `Off`, `StillTimerService` starts with `specialUse` only, never registers the heart rate sensor, and syncs sessions without BPM; automatically resets to `Off` if system permission is revoked externally). Upgraded `wear-ongoing` to `1.1.0`, fixed dynamic `OngoingActivity` updates across preparation → active meditation → overtime transitions, and tapping the **Wear OS Tile** now always opens the main timer screen instead of resuming the last visited settings subpage.
- **Shared `:core` Module, Modular Refactoring & 26 Unit Tests**: introduced the internal `:core` library module (`com.sanluca.still.core`) to share the bell engine (`BellAudioPlayer`), all 13 `.ogg` bell recordings and localized strings, haptic alerts (`HapticUtils`), and common utilities (`StillCoreUtils`) across `:app` and `:wear`. Split large files by responsibility, extracted dedicated state holders (`StillScreenStateHolder`, `WearScreenStateHolder`) and a centralized `AudioPreviewController`, grouped UI parameters into `@Immutable` state/action models, consolidated Wear OS timer updates onto a single `StateFlow` channel (removing the redundant `BroadcastReceiver`), and added **26 JVM unit tests** across `:core`, `:app`, and `:wear`.

## What's New in Version 3.1.0
- **Audio Focus & Headphone Disconnect Handling (Smartphone)**: automatic Audio Focus and `ACTION_AUDIO_BECOMING_NOISY` (Bluetooth/wired headphone disconnect) handling across both `Media3 ExoPlayer` soundscapes and the 136.1 Hz `AudioTrack` drone, with clean stop and resource release. Eliminated double ducking when bells chime over an active ambient soundscape.
- **Android 15–16 (`targetSdk 36`) Edge-to-Edge & Large-Font Accessibility**: updated to `activity-compose 1.13.0` and `fragment-ktx 1.8.9`, full-bleed atmospheric edge-to-edge layout, `TextAutoSize.StepBased` on circular timers and calendar days, adaptive layouts for large font sizes across phone and watch (`FlowRow` volume controls on 192×192 dp circular screens), and localized IT/EN Health Connect session notes.
- **Foreground Service, Data Layer & Wear OS Tile Stability**: `SupervisorJob()` and explicit `FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK` on `StillTimerService` (Android 14+), defensive validation on incoming Wear OS sync payloads (`WearListenerService`), automatic Wear OS Tile refresh on theme changes, dedicated `tile_preview.png` preview asset, and hardened watch Service/UI state synchronization.

## What's New in Version 3.0.0
- **Real Looping Ambient Soundscapes (Media3 ExoPlayer), Custom Audio Files & 136.1 Hz Drone (Smartphone)**:
  - **6 built-in `.ogg` ambient tracks** (sourced from **Pixabay**) played in gapless continuous loop via **Jetpack Media3 ExoPlayer**: **Light Rain**, **Gentle Rain**, **Birds & Rain**, **Ocean**, **River**, and **Forest**.
  - **136.1 Hz Om Drone** synthesized procedurally in 16-bit stereo PCM streaming (`AudioTrack`) with perfect fifth, sub-octave, upper octave, subtle binaural detune (±0.28 Hz), and slow harmonic breathing.
  - **Custom local audio file (`.mp3` / `.ogg`)**: pick your own local track using Android's native file picker (*Storage Access Framework* / `OpenDocument`), with persistent URI and display name storage plus safe error handling if the file is moved or deleted.
  - Includes smooth raised-cosine fades (2.5 s in, 2.0 s out), **automatic ducking** (attenuated to 35%) whenever a bell rings, live preview, and stepped volume controls (`−`/`+`, 10%–100%) with a perceptual quadratic curve.
- **9 Synthesized 16-bit PCM Bell Timbres & Soft Haptic Pulse (Phone & Wear OS)**: alongside the 4 classic timbres (**Gong** 216 Hz, **Crystal** 432 Hz, **Keisu** 528 Hz, **Tingsha** 2640 Hz), 5 new **soft bells** with gentle envelopes and subtle reverb are available across both phone and watch: **Chime** (880 Hz), **Water Bowl** (392 Hz), **Soft Bowl** (256 Hz), **Feather** (660 Hz), and **Soft Gong** (196 Hz). Bells respect the user's media/alarm volume without forcing hardware stream volume, and haptic alerts (`triggerHapticGong`) use a **single gentle ramped pulse** (1 soft pulse at start/interval, 3 soft pulses at completion).
- **4 Visual Styles (with "Essential" as the new default)**:
  - **Essential (default)**: ultra-clean contemplative timer with centered digits and a whisper-thin circular progress track; tap to start or toggle digit visibility.
  - **Zen Wheel**: subtle backlit internal geometry, diffused incense-ember cursor (`BlendMode.Plus`), and luminous trail.
  - **3D Hourglass**: realistic sand physics with a concave upper funnel, ~30° conical lower mound, spring inertia, and 40 independent slow-falling grains.
  - **3D Candle**: concave melted-wax pool, asymmetrical drips, curved glowing wick, organic flame (AGSL `RuntimeShader` on Android 13+ with Canvas fallback), and a **dying ember with procedural rising smoke wisp** (~3.8 s) upon extinguishing.
- **Single Source of Truth (`StateFlow`), Calendar & CSV Backup**: on smartphones, `StillTimerService` owns active timer state via `StateFlow` for automatic UI reattachment if Android recreates `MainActivity` (with deferred `stopForeground` after ambient fade-out), paired with a dedicated monochrome Still notification icon, `BackHandler` protection while active, a **monthly calendar history view** with daily drill-down, **BPM stats** (overall average and per-session range), and **local UTF-8 CSV export/import** (supporting `,` and `;`, field/BPM validation, and automatic deduplication).
- **Complete Wear OS Experience**: persisted last selected duration, preparation countdown, **Watch Face Complication** (`StillComplicationService`), all 9 bell timbres on wrist, and **silent heart-rate sampling** using the local `BODY_SENSORS` permission, a discreet *"Authorize Heart Rate"* button in watch settings, and BPM sync to the phone's local history.
- **Customizable Meditation Presets (Smartphone)**: create, edit, and delete named presets from **Settings** (*Manage Presets*) and recall them from the compact **`P`** button in the top bar while keeping the main screen clean. Every preset parameter (duration or `∞`, preparation delay, main bell and volume, alert mode, intermediate bell and timbre, ambient soundscape or dedicated `.mp3`/`.ogg` file and volume, visual style, color theme, and Do Not Disturb) is optional: fields left on *Global* inherit global settings, while picking **None** restores all global settings without overwriting them. Selecting a preset prepares the session without auto-starting the timer.
- **Gentle Silent Meditation Reminders (Smartphone)**: disabled by default and configurable in **Settings** (*Meditation Reminder*), letting you choose a time and frequency (*Every day*, *Selected days*, *Every 2 days*, *Every 3 days*). Uses a native Android notification channel that is silent by default (visual only, no sound or vibration) and freely customizable in Android system notification settings. Automatically skipped under the hood if you have already meditated today (on phone or synced from watch) or while a session is active. Implemented on smartphone only so Android naturally bridges notifications to paired smartwatches.
- **Clean Minimal UI & Modular Refactoring**: full removal of decorative emojis and icons across phone and watch UIs, consistent stepped (`−`/`+`) volume controls, aligned EN/IT strings, DND state isolated in dedicated backup-excluded preferences (`still_dnd_state`), and modular code organization across `:app` and `:wear`.

---

## How It Works

### 📱 Smartphone App (Android)
- **4 3D PBR Visual Timer Styles (Essential, Zen Wheel, Hourglass & Candle)**: choose in settings between **Essential** (default), **Zen Wheel** (rippled pond with luminous droplet), **Hourglass** (3D sand physics and 40 independent grains), and **Candle** (subsurface-scattered wax, volumetric flame, and extinguishing smoke wisp), all rendered in 3D PBR via **Google Filament** at ~40 fps (with 2D Canvas fallback and automatic loop pause when stopped/paused/covered by dialogs). Tap the active timer to hide or show digits.
- **4-Tab Adaptive Settings**: options are neatly grouped into 4 sections (**Bells**, **Ambient**, **Style**, **System**) adapting cleanly from compact phones to tablets.
- **4 Seasonal OLED Themes**: choose between **Spring**, **Summer**, **Autumn**, and **Winter**, calibrated on pure OLED dark backgrounds to minimize eye strain and battery usage.
- **Live Duration Controls**: select **∞ (Unlimited)** for an open-ended session or adjust the timer using `-5m`, `-1m`, `+1m`, and `+5m` buttons both before starting and **live while meditating** (or paused), with the initial planned time displayed underneath the main digits.
- **Preparation Delay**: configure a custom preparation countdown in seconds handled directly inside the Foreground Service before the opening chime sounds.
- **13 Real Tibetan Bells & Alert Modes**: 13 real `.ogg` Tibetan bowl and bell recordings (from **Pixabay**, shared via `:core`) played via `MediaPlayer` with natural overlapping chimes (**Tibetan Bowl**, **Pure Bell**, **Tibetan Gong**, **Temple Bowl**, **High Zen Bell**, **Harmonic Bowl**, **Warm Bowl**, **E-Flat Bowl**, **Monk's Gong**, **Bright Strike**, **Deep Bowl**, **Low Bowl**, **Natural Bowl**), with stepped volume control (`−`/`+`, 20%–100%, perceptual quadratic curve with an independent audio carrier when phone media volume is low/muted, a hearing-safe headphone cap, and automatic restoration of the phone's original volume after playback), selectable alert mode (*Both*, *Bell*, *Vibrate*), and a gentle single ramped haptic pulse (1 soft pulse at start/interval, 3 soft pulses at completion).
- **Ambient Soundscapes (Pixabay Tracks, 136.1 Hz Drone & Custom File)**: choose in settings between *Off*, 6 real gapless `.ogg` environments (*Light Rain*, *Gentle Rain*, *Birds & Rain*, *Ocean*, *River*, *Forest* — from **Pixabay**), the synthesized 136.1 Hz *Drone*, or a **local audio file (`.mp3` / `.ogg`)** picked via Android's *Storage Access Framework*. Ambient audio fades in smoothly after preparation, ducks gently during bell chimes, and fades out gracefully on pause or stop, with stepped volume controls (`−`/`+`, 10%–100%).
- **Intermediate Bell with Dedicated Timbre**: when an interval in minutes (> 0) is active, pick any of the 13 bells specifically for intermediate interval chimes (defaulting to **Pure Bell**) independently of the main start/end bell.
- **Meditation Presets (`P`)**: manage named setups in **Settings** (*Manage Presets*) supporting every app parameter (each optional with fallback to global settings, plus *Use current* / *All global* shortcuts) and recall them from the top bar **`P`** button (or pick **None** to use global settings). Starting the session always remains manual via *Start Meditation* or by tapping Candle, Hourglass, Zen Wheel, or Essential.
- **Automatic Do Not Disturb (DND)**: when enabled and authorized in system settings, Still activates Do Not Disturb on start and stores the previous filter in a dedicated backup-excluded preference file (`still_dnd_state`) to safely restore it on pause, stop, or recovery after a forced process kill.
- **Meditation Reminders (Optional & Silent)**: disabled by default and configurable in **Settings** with custom time and frequency (*Every day*, *Selected days*, *Every 2 days*, *Every 3 days*). Delivered through a native Android notification channel that is silent by default (no sound or vibration, customizable in Android system settings), rescheduled locally across reboots or time changes without external servers, automatically skipped if you have already meditated today, and tapping opens Still so you can freely choose how to meditate.
- **Overtime (Extra Minutes)**: when planned time completes, 3 closing chimes sound. Instead of abruptly stopping, the timer counts extra minutes (Overtime), letting you save either only the planned duration or include the extra time.
- **Keep Screen On, `StateFlow` Foreground Service & Back Protection**: keeps the display awake (`FLAG_KEEP_SCREEN_ON`) and guards against accidental Back gestures (`BackHandler`) while active. `StillTimerService` (`mediaPlayback`) pairs a dynamic `PARTIAL_WAKE_LOCK`, `SystemClock.elapsedRealtime()`, a dedicated monochrome Still notification icon, deferred foreground shutdown after audio fade-out, and a `StateFlow` Single Source of Truth so UI reattaches seamlessly even after Activity recreation.
- **Monthly Calendar, Local History, BPM & CSV Backup**: every completed session is logged in **Local History (`≡`)** with stats, current/best streak, overall heart-rate average, an **interactive monthly calendar** with daily details (including optional watch BPM metrics), and manual **UTF-8 CSV Export / Import** via the system picker (supporting `,` and `;` for Excel/Calc with deterministic deduplication).
- **Smart Health Connect Sync**: syncs completed sessions with deterministic `clientRecordId` deduplication, automatically queues offline/watch writes, and offers one-tap **"Resync history"** in settings.
- **Google Play In-App Updates**: silently checks for Play Store updates on launch (only when idle) using flexible background downloads.

### ⌚ Smartwatch App (Wear OS)
- **Circular Display UI**: smooth page navigation (`VerticalPager` & `HorizontalPager`) with circular progress ring, `[-]` / `[+]` duration buttons, **rotary crown / bezel** support, Back protection while active, and **persisted last selected duration** (including `∞`).
- **13 Real Tibetan Bells & Soft Haptic Chimes**: `MediaPlayer` playback of all 13 real `.ogg` bells from the shared `:core` module with tap preview, respect for system volume, and gentle single ramped wrist vibration (`triggerHapticGong`: 1 soft pulse at start, 3 soft pulses at completion, with short single-pulse fallback on devices without amplitude control).
- **Full On-Wrist Settings**: swipe to configure **Alert mode** (*Both*, *Bell*, *Vibrate*), **Bell volume** (20%–100%), **Heart rate** toggle (`Off` / `On`), all **13 bell sounds**, **Seasonal theme**, and **Preparation delay**.
- **Silent Heart Rate Sampling (Optional)**: can be toggled on or off anytime directly in watch settings. When enabled and granted (local `BODY_SENSORS` permission), `StillTimerService` performs intermittent background heart-rate sampling during active meditation without ever displaying numbers on the watch; when turned off, the sensor is never registered and sessions sync without BPM. Upon completion, any summary BPM values (start, end, average) are sent to the phone's local history via `Wearable Data Layer` (never written to Health Connect).
- **Ambient Mode & Battery Efficiency**: supports `AmbientModeSupport` (pure black OLED background in Always-On mode), dynamic `PARTIAL_WAKE_LOCK`, dedicated Still notification icon, and *Ongoing Activity* return chip.
- **Quick Launch Tile & Watch Face Complication**: ships with both a Wear OS **Tile** (`StillTileService`, which always opens directly to the main timer page) and a **Watch Face Complication** (`StillComplicationService`, supporting `SHORT_TEXT` and `MONOCHROMATIC_IMAGE`) for one-tap launch.

---

## 🔒 Google Health Connect Integration & Privacy
- **100% Offline, Zero Network Permissions (`INTERNET` & `ACCESS_NETWORK_STATE`)**: no module declares `INTERNET` or `ACCESS_NETWORK_STATE`; no servers, no accounts, zero ads, zero trackers.
- **Native Mindfulness Records**: completed sessions are written as native `MindfulnessSessionRecord` entries (`MINDFULNESS_SESSION_TYPE_MEDITATION`, title *"Still"*, `Metadata.activelyRecorded`).
- **Write-Only Health Connect Permission**: Still requests **only** `WRITE_MINDFULNESS` (`android.permission.health.WRITE_MINDFULNESS`) and **never reads** any Health Connect data.
- **Optional Local-Only Watch Heart Rate**: when the local `BODY_SENSORS` permission is granted on Wear OS, heart-rate readings are read strictly from the watch hardware sensor and kept locally in the phone's session history, never sent to Health Connect or external servers.
- Full policy available in [PRIVACY.md](PRIVACY.md).

---

## 🛠️ Technical Architecture & Requirements
- **Version**: `4.0.0`
- **100% Offline, R8 Memory Optimization & Play Store Compatibility**: no `INTERNET` or `ACCESS_NETWORK_STATE` permission in `:core`, `:app`, or `:wear`; `targetSdk 36` (Android 16) on `:app` and `targetSdk 35` on `:wear`, full-mode R8 shrinking relying strictly on official AAR consumer rules (zero `PACKAGE_WIDE` keep rules), native-density bitmap assets (`drawable-xxxhdpi` `432×432 px` and `drawable-nodpi`) preventing runtime upsampling in RAM, Predictive Back (`enableOnBackInvokedCallback="true"`), adaptive runtime orientation (portrait on phones, unlocked on tablets/foldables `sw >= 600dp` and in multi-window with `android.hardware.screen.portrait` `required="false"`), **16 KB** ELF page alignment across native `.so` libraries; selective Auto Backup on `:app` (`still_prefs.xml` included, `still_dnd_state.xml` and `still_volume_guard_state.xml` excluded) and `allowBackup="false"` on `:wear`.
- **Modular Structure (`:core`, `:app`, `:wear`)**:
  - **`:core`** (`com.sanluca.still.core`, `minSdk 26`): shared Android library containing `BellAudioPlayer` (13 `.ogg` bells, `MediaPlayer` overlapping chime playback, localized EN/IT/ES/FR/DE bell names), `HapticUtils` (`triggerHapticGong`, `cancelGongVibration`), and `StillCoreUtils` (`formatTime`, `ALERT_MODE_*`, and shared Data Layer constants).
  - **`:app`**: `MainActivity`, `StillScreenStateHolder`, `StillTimerService`, `AmbientSoundPlayer`, `AudioPreviewController`, `SystemMediaVolumeGuard`, `StillTopBar`, `StillTimerCenterStage`, `StillBottomControls`, `StillBellDropdown`, `StillAdaptiveDialog`, `StillSettingsDialog`, `StillStatsDialog`, `StillInfoDialogs`, `StillPresetListDialogs`, `StillPresetEditorDialog`, `StillReminderDialog`, `MeditationReminder`, `StillPreferences`, `SessionHistoryStore`, `SessionPresetStore`, `DoNotDisturb`, `HealthConnectManager`, `HealthSync`, `WearListenerService`, `EssentialTimerGraphic`, `ZenWheelGraphic`, `HourglassGraphic`, `CandleGraphic`, `FilamentSceneCommon`, `FilamentEssentialScene`, `FilamentZenWheelScene`, `FilamentHourglassScene`, `FilamentCandleScene`.
  - **`:wear`**: `MainActivity`, `WearScreenStateHolder`, `StillTimerService`, `WearHeartRateTracker`, `WearOngoingActivityHelper`, `WearTimerPage`, `WearSettingsPage`, `WearSettingsComponents`, `WearPreferences`, `PhoneSync`, `StillTileService`, `StillComplicationService`.
- **UI, `@Immutable` State & 3D PBR Engine**: Jetpack Compose Material 3, `@Immutable` UI state/action models, and **Google Filament 3D PBR (`1.75.1`)** across all 4 smartphone timer styles (with 2D `Canvas` fallbacks and ~40 fps `withFrameNanos` loops that halt completely when paused, stopped, or obscured by dialogs).
- **Unit Tests**: **33 JVM unit tests** across `:core`, `:app`, and `:wear` covering bell catalog mapping, time formatting, independent media volume guard, history/CSV import-export, presets, reminders, preferences, heart-rate summary stats, and sync logic.
- **Reliable Background Services**:
  - Phone: `ForegroundService` (`mediaPlayback`) exposing a `StateFlow` Single Source of Truth + dynamic `PARTIAL_WAKE_LOCK` and deferred shutdown after ambient fade-out.
  - Watch: `ForegroundService` (`specialUse|health`, `Meditation timer and background chime`, with `health` enabled dynamically on Android 14+ only when heart-rate tracking is toggled on in settings and permission is granted) streamed to the UI over a single `StateFlow` channel with Ambient Mode buffering, heart-rate sampling delegated to `WearHeartRateTracker`, dynamically updated *Ongoing Activity* (`wear-ongoing:1.1.0`) via `WearOngoingActivityHelper`, and completion wake-up.
- **Audio Engine (`MediaPlayer`, `Media3 ExoPlayer` & 16-bit PCM `AudioTrack`)**:
  - **13 real Tibetan bell `.ogg` recordings** in `:core` played via `MediaPlayer` with natural overlapping multi-strike decay and a perceptual quadratic volume curve.
  - **6 built-in `.ogg` ambient tracks and user `.mp3`/`.ogg` files** on `:app` played in gapless continuous loops via **Jetpack Media3 ExoPlayer**.
  - **136.1 Hz Om Drone** on `:app` synthesized procedurally in 44.1 kHz 16-bit stereo PCM streaming via `AudioTrack` with raised-cosine anti-click envelopes.
- **Languages Supported**: English, Italian, Spanish, French, and German (both Phone and Watch).
- **System Requirements**:
  - **Smartphone**: Android 8.0+ (`minSdk 26`).
  - **Smartwatch**: Wear OS 2.0+ / Google Pixel Watch (`minSdk 28`).

---

## 🎵 Audio Credits (Pixabay)

All built-in `.ogg` audio files are sourced from **[Pixabay](https://pixabay.com/)** and licensed under the **Pixabay Content License** (separate from the GPLv3 source code license).

**6 ambient soundscapes** (`app/src/main/res/raw/`):
- `liecio_light_rain_109591.ogg` — *Light Rain* (liecio, Pixabay)
- `eryliaa_gentle_rain_for_relaxation_and_sleep_337279.ogg` — *Gentle Rain for Relaxation and Sleep* (eryliaa, Pixabay)
- `nikvideomaker_uccelli_e_la_pioggia_252092.ogg` — *Uccelli e la pioggia* (nikvideomaker, Pixabay)
- `places_atmosphere_nature_onde_del_mare_sulla_spiaggia_379986.ogg` — *Onde del mare sulla spiaggia* (places_atmosphere_nature, Pixabay)
- `nils_vega_river_sounds_547976.ogg` — *River Sounds* (nils_vega, Pixabay)
- `soundreality_nature_forest_sound_537925.ogg` — *Nature Forest Sound* (soundreality, Pixabay)

**13 Tibetan singing bowls & bells** (`core/src/main/res/raw/`):
- `campane_tibetane_freesound_community_singing_bowl_81915.ogg` — *Singing Bowl* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_singing_bell_hit_1_105400.ogg` — *Singing Bell Hit 1* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_singing_bowl_gong_69238.ogg` — *Singing Bowl Gong* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_temple_chiming_bowl_singing_bowl_72080.ogg` — *Temple Chiming Bowl* (freesound_community, Pixabay)
- `campane_tibetane_alex_jauk_zen_tone_high_202554.ogg` — *Zen Tone High* (alex_jauk, Pixabay)
- `campane_tibetane_creative_spark_singing_bowl_248904.ogg` — *Singing Bowl* (creative_spark, Pixabay)
- `campane_tibetane_freesound_community_singing_bowl_hit_3_33366.ogg` — *Singing Bowl Hit 3* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_e_flat_tibetan_singing_bowl_struck_38746.ogg` — *E-Flat Tibetan Singing Bowl* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_043238_gong_bell_monkay39s_singing_bowl_modified_61150.ogg` — *Gong Bell Monk's Singing Bowl* (freesound_community, Pixabay)
- `campane_tibetane_chisper_singing_bowl_strike_638373.ogg` — *Singing Bowl Strike* (chisper, Pixabay)
- `campane_tibetane_freesound_community_singing_bowl_strike_sound_84682.ogg` — *Singing Bowl Strike Sound* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_singing_bowl_male_frequency_29714.ogg` — *Singing Bowl Male Frequency* (freesound_community, Pixabay)
- `campane_tibetane_freesound_community_singing_bowl_23042017_01_raw_71015.ogg` — *Singing Bowl Raw* (freesound_community, Pixabay)

---

## 📄 License (GNU GPLv3)

Copyright (C) 2026 **sanluca**

This project is free and open-source software licensed under the **[GNU General Public License v3.0 (GPLv3)](LICENSE)**.

You are free to use, study, share, and modify the source code provided that you:
1. Retain the original copyright and attribution (**`sanluca`**).
2. Clearly state any changes made to the code.
3. Distribute any modified or derivative versions free of charge and open source under the same **GPLv3** license.

💬 **Author's note:** If you use, modify, or improve this project, **please let me know** by opening an *Issue* or a *Pull Request* on GitHub!
