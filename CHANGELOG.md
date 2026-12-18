# Changelog — Still (Minimal Zen Timer)

[🇮🇹 Versione Italiana](#-versione-italiana) | [🇬🇧 English Version](#-english-version) | [🌐 Website (EN)](https://sanluca.github.io/Still/) | [🌐 Sito (IT)](https://sanluca.github.io/Still/it/) | [🌐 Web App](https://sanluca.github.io/Still/app/) | [📖 README](README.md) | [🔒 Privacy](PRIVACY.md)

---

## 🇮🇹 Versione Italiana

### 🌐 Web App (PWA) — Versione 1.0.0
- **Versione Web / PWA 100% Client-Side ([sanluca.github.io/Still/app](https://sanluca.github.io/Still/app/))**: timer di meditazione leggero e interamente offline nel browser con Service Worker, manifest installabile, zero server, zero cookie e salvataggio preferenze/storico locale in `localStorage` con esportazione **CSV UTF-8** compatibile con l'app Android.
- **Timer Preciso, Campane Reali & Temi Stagionali OLED**: clock monotonico (`performance.now()`), `Screen Wake Lock API`, preset rapidi (`5`–`60m`) + durata personalizzata (`1`–`240m`), preparazione, intervallo intermedio, rintocchi separati (`1 / 2 / 3`) per inizio, intervalli e fine, 13 campane tibetane reali `.ogg` (Pixabay) con fallback automatico Web Audio API per browser senza supporto `.ogg`, 3 sottofondi ambientali `.ogg` + bordone Om 136.1 Hz, 2 stili visivi (**Essenziale** con tocco sul quadrante per nascondere/mostrare le cifre e **Ruota Zen**), 4 temi stagionali OLED e selettore lingua **EN / IT**.

### 📱 App Android & Wear OS

### Versione 4.2.0
- **Scrollbar Curva, Corona Rotante & Qualità Wear OS**: aggiunta la barra di scorrimento curva (con fallback lineare per schermi rettangolari) su tutte le sottopagine delle impostazioni Wear OS, ripristino automatico del focus della corona rotante dopo la richiesta del permesso sensore battito, supporto al formato ora di sistema `12h / 24h`, e adeguamento dei font minimi e dei target verticali a tutta larghezza secondo le linee guida Wear OS.

### Versione 4.1.0
- **Rintocchi e Vibrazioni Personalizzabili (Inizio, Intermedie e Fine — Smartphone & Wear OS)**: possibilità di scegliere separatamente **1, 2 o 3 rintocchi / vibrazioni** all'inizio della sessione (default `1`), negli intervalli intermedi (default `1`) e alla conclusione (default `3`), sia nelle impostazioni globali e nei **Preset** su smartphone, sia direttamente dalle impostazioni da polso su **Wear OS**.
- **Intervallo Intermedio & Vista Pulita Solo Vibrazione (Wear OS)**: introdotto l'**intervallo intermedio** anche sull'orologio (`Off`, `1m`–`60m` con rintocchi intermedi configurabili `1 / 2 / 3`); quando è selezionata la modalità **Solo Vibrazione**, le voci di volume campana e la sottopagina di selezione campana vengono nascoste automaticamente per un menu più essenziale.

### Versione 4.0.0
- **Motore Grafico 3D PBR Google Filament (`1.75.1`) su Tutti e 4 gli Stili Visivi (Smartphone)**: migrati tutti e 4 i timer (**Essenziale**, **Ruota Zen**, **Clessidra** e **Candela**, quest'ultima con nuovo **portacandela / bugia da camera in ottone spazzolato**, fiamma volumetrica reattiva all'inclinazione, scintille ascendenti e fumo allo spegnimento) a rendering 3D fisico PBR trasparente su **Google Filament** con luci dinamiche, materiali procedurali (*subsurface scattering* per la cera, vetro rifrattivo e granelli fisici 3D, superficie d'acqua increspata, anello satinato con parallasse da accelerometro), loop GPU limitato a ~40 fps con pausa automatica quando coperto da dialog e fallback 2D Canvas per le anteprime e la massima compatibilità.
- **Volume Indipendente con Ripristino Automatico (Smartphone)**: tramite `SystemMediaVolumeGuard`, campane e sottofondi ambientali suonano al livello percentuale scelto nell'app anche quando il volume multimediale del telefono è basso o azzerato, alzando silenziosamente il portante `STREAM_MUSIC` (senza popup di sistema, fino all'85% su altoparlante integrato e con tetto protettivo al 55% su cuffie Bluetooth/cavo/USB), rispettando l'eventuale azzeramento manuale coi tasti fisici durante la sessione e ripristinando automaticamente il volume originario del telefono in pausa, allo stop o a fine anteprima.
- **Impostazioni a 4 Schede Adattive & Dialoghi Uniformati (Smartphone & Tablet)**: nuova organizzazione a schede (**Campane**, **Ambiente**, **Stile**, **Sistema**) con *navigation rail* su landscape/tablet e contenitore adattivo condiviso (`StillAdaptiveDialog`) su tutti i dialoghi dell'app (Impostazioni, Statistiche, Dettaglio giorno, Preset, Promemoria, Guida, Novità e Privacy) per garantire leggibilità su schermi compatti (320–360 dp), caratteri grandi e tablet.
- **Supporto Completo a 5 Lingue & Miglioramenti Wear OS (Ambient Mode, Pausa Persistente, Tile & Temi Stagionali)**: aggiunta la localizzazione completa in **Spagnolo**, **Francese** e **Tedesco** accanto a **Italiano** e **Inglese** su tutti e 3 i moduli (`:core`, `:app`, `:wear`). Su Wear OS introdotti protezione anti-burn-in in Ambient Mode, ritorno automatico al timer in ambient, persistenza dello stato in pausa del timer, bordo perimetrale sul **Tile** con tocco su tutta la superficie, allineamento dei temi stagionali OLED e ottimizzazioni multi-quadrante (da 192 dp a 227+ dp).
- **Ottimizzazione Memoria, R8 & Conformità Android 15–16 (Smartphone & Wear OS)**: snellimento delle regole R8/ProGuard con rimozione dei vincoli package-wide ridondanti (−89% di elementi bloccati su Wear OS e −88% su smartphone per un minore consumo di RAM e dimensioni DEX ridotte), icone adattive e asset grafici ridimensionati alle densità native (`drawable-xxxhdpi` `432×432 px` e `drawable-nodpi` per l'anteprima Tile) per azzerare l'upsampling bitmap in memoria, orientamento adattivo libero su tablet/pieghevoli (`sw >= 600dp`), Predictive Back, disaccoppiamento completo di `BOOT_COMPLETED` dal Foreground Service (Android 15+) e allineamento nativo a pagine da **16 KB**.

### Versione 3.2.1
- **Semplificazione Permesso Battito Cardiaco (Wear OS)**: rimosso il permesso `READ_HEART_RATE` su Wear OS mantenendo `targetSdk 35` e il solo permesso locale opzionale `BODY_SENSORS`, con allineamento della documentazione (`PRIVACY.md` e `README.md`).

### Versione 3.2.0
- **13 Campane Tibetane Reali (`.ogg` in `:core`) con Sovrapposizione Naturale (Smartphone & Wear OS)**: sostituiti i 9 timbri sintetizzati con **13 registrazioni reali di campane e ciotole tibetane** (da **Pixabay**, condivise nel modulo `:core` e riprodotte tramite `MediaPlayer` con risonanza sovrapposta naturale sui rintocchi multipli e curva quadratica del volume): *Ciotola tibetana*, *Campanella pura*, *Gong tibetano*, *Campana del tempio*, *Campana Zen acuta*, *Campana armonica*, *Ciotola calda*, *Ciotola in Mi♭*, *Gong del monaco*, *Tocco chiaro*, *Campana profonda*, *Ciotola grave* e *Ciotola naturale*.
- **Frase Contemplativa all'Apertura (Smartphone)**: all'avvio a freddo (quando nessuna sessione è attiva o in pausa) compare un breve overlay in dissolvenza (*"Ricordati: tutto è impermanente."* / *"Remember: everything is impermanent."*), chiudibile immediatamente con un tocco in qualsiasi punto o con il tasto Indietro.
- **Scheda Guida Offline (`?`) & Dialogo "Novità" (Smartphone)**: aggiunto nella barra superiore il pulsante **`?`** che apre una guida interamente offline in tre sezioni (*Come meditare*, *Cos'è Still*, *Privacy in breve*), insieme a un dialogo *Novità* mostrato una sola volta per versione in sequenza ordinata all'avvio senza sovrapposizioni.
- **Selettore Battito `Off` / `On`, Fix `OngoingActivity` & Apertura Diretta dal Tile (Wear OS)**: nelle impostazioni dell'orologio è presente un selettore **Rileva battito (`Off` / `On`)** persistente (quando è `Off` il Service si avvia con il solo tipo `specialUse` senza registrare il sensore cardiaco né inviare BPM, e si riallinea automaticamente se il permesso viene revocato dalle impostazioni di sistema). Aggiornata `wear-ongoing` alla `1.1.0`, corretto l'aggiornamento dinamico di `OngoingActivity` al passaggio preparazione → meditazione attiva → tempo extra, e il tocco sulla **Scheda Rapida (Tile)** apre ora sempre la pagina principale del timer anziché l'ultima sottopagina visitata.
- **Modulo Condiviso `:core`, Refactoring Modulare & Unit Test**: introdotto il modulo libreria interno `:core` (`com.sanluca.still.core`) per condividere tra `:app` e `:wear` il motore campane (`BellAudioPlayer`), i 13 file `.ogg` e le relative traduzioni, l'aptica (`HapticUtils`) e le utility comuni (`StillCoreUtils`). File di grandi dimensioni suddivisi per responsabilità, state holder dedicati (`StillScreenStateHolder`, `WearScreenStateHolder`), controller centralizzato per l'anteprima audio (`AudioPreviewController`), wrapper `@Immutable` per stati/azioni UI, canale unico `StateFlow` su Wear OS (rimosso il `BroadcastReceiver` ridondante) e suite iniziale di unit test JVM (`:core`, `:app`, `:wear`).

### Versione 3.1.0
- **Audio Focus & Gestione Disconnessione Cuffie (Smartphone)**: gestione automatica di Audio Focus e `ACTION_AUDIO_BECOMING_NOISY` (scollegamento cuffie Bluetooth o via cavo) sia sui sottofondi `Media3 ExoPlayer` sia sul bordone 136.1 Hz (`AudioTrack`), con arresto e rilascio pulito delle risorse. Eliminato il doppio ducking quando le campane suonano sopra un sottofondo attivo.
- **Conformità Android 15–16 (`targetSdk 36`) & Accessibilità UI**: aggiornamento a `activity-compose 1.13.0` e `fragment-ktx 1.8.9`, sfondo atmosferico full-bleed edge-to-edge, ridimensionamento automatico `TextAutoSize.StepBased` su timer circolari e giorni del calendario, layout adattivi per caratteri grandi su telefono e orologio (`FlowRow` per il volume su quadranti 192×192 dp) e nota Health Connect localizzata IT/EN.
- **Stabilità Foreground Service, Data Layer & Wear OS Tile**: `SupervisorJob()` e tipo esplicito `FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK` su `StillTimerService` (Android 14+), validazione difensiva dei dati in arrivo da Wear OS (`WearListenerService`), aggiornamento automatico del Wear OS Tile al cambio tema, nuova anteprima dedicata `tile_preview.png` e sincronizzazione più robusta tra Service e UI sull'orologio.

### Versione 3.0.0
- **Sottofondi Sonori Reali in Loop (Media3 ExoPlayer), File Personali & Bordone 136.1 Hz (Smartphone)**:
  - **6 tracce ambientali `.ogg` integrate** (provenienti da **Pixabay**) riprodotte in loop continuo senza stacchi tramite **Jetpack Media3 ExoPlayer**: **Pioggia leggera**, **Pioggia dolce**, **Uccelli e pioggia**, **Onde**, **Fiume** e **Foresta**.
  - **Bordone 136.1 Hz (Om)** sintetizzato proceduralmente in streaming PCM 16-bit stereo (`AudioTrack`) con quinta giusta, sub-ottava, ottava superiore, detune binaurale (±0.28 Hz) e lento respiro armonico.
  - **File audio personale (`.mp3` / `.ogg`)**: possibilità di caricare una propria traccia locale tramite il selettore file nativo di Android (*Storage Access Framework* / `OpenDocument`), salvando in modo persistente URI e nome del file con gestione sicura se il file viene spostato o eliminato.
  - Include dissolvenze *raised-cosine* morbide (2.5 s in ingresso, 2.0 s in uscita), **ducking automatico** (attenuazione al 35%) mentre suona una campana, anteprima live e controllo volume a step (`−`/`+`, 10%–100%) con curva quadratica percettiva.
- **9 Campane Sintetizzate in PCM a 16-bit & Feedback Aptico Morbido (Smartphone & Wear OS)**: ai 4 timbri classici (**Gong** 216 Hz, **Quarzo** 432 Hz, **Keisu** 528 Hz, **Tingsha** 2640 Hz) si aggiungono **5 campane soft** con attacco morbido e riverbero leggero: **Carillon** (880 Hz), **Ciotola d'acqua** (392 Hz), **Ciotola morbida** (256 Hz), **Piuma** (660 Hz) e **Gong morbido** (196 Hz), disponibili sia su telefono sia su orologio, accompagnate da vibrazione aptica morbida a singolo impulso con rampa graduale.
- **4 Stili Visivi (con "Essenziale" predefinito)**: **Essenziale**, **Ruota Zen**, **Clessidra** e **Candela** (con brace residua e fumo procedurale allo spegnimento).
- **Single Source of Truth (`StateFlow`), Calendario & Backup CSV**: `StillTimerService` come fonte unica dello stato del timer su smartphone, notifica foreground con icona monocromatica dedicata, protezione dal gesto Indietro (`BackHandler`), **calendario mensile** nello storico con dettaglio giornaliero, **statistiche BPM** ed **esportazione/importazione CSV UTF-8** con deduplicazione automatica.
- **Esperienza Completa su Wear OS**: persistenza dell'ultima durata selezionata, conto alla rovescia di preparazione, **Complicazione per quadrante** (`StillComplicationService`) e **rilevazione silenziosa del battito cardiaco** tramite permesso locale `BODY_SENSORS` con invio dei dati BPM allo storico locale del telefono.
- **Preset di Meditazione Personalizzabili & Promemoria Silenziosi (Smartphone)**: gestione preset completi richiamabili dal pulsante **`P`** e promemoria locali silenziosi saltati automaticamente se si è già meditato oggi.

### Versione 2.0.4
- **Audio Gong Stereo a 44.1 kHz (Smartphone)**: sintesi stereo con micro-detuning spaziale, riverbero Schroeder Allpass e curva di volume esponenziale fedele.
- **Calendario Mensile & Serie Giorni (Smartphone)**: introdotto il calendario interattivo nelle Statistiche con navigazione mese per mese, dettaglio giornaliero e calcolo di **Striscia Attuale** e **Record (Best Streak)** tramite `LocalDate` senza limite di 365 giorni.
- **Android Auto Backup**: configurate le regole `backup_rules.xml` e `data_extraction_rules.xml` per salvataggio e ripristino automatico di storico e impostazioni (`still_prefs.xml`).
- **Restyling Wear OS & `OngoingActivity`**: arco perimetrale proporzionale anti-sovrapposizione, integrazione di `OngoingActivity` sul quadrante, risveglio a fine sessione tramite *Full-Screen Intent*, blocco dello swipe-to-dismiss accidentale durante la sessione, modalità Senza Limiti (`∞`) su orologio e arresto delle animazioni in Ambient Mode.
- **Stabilità & Concorrenza**: conto alla rovescia di preparazione spostato nel `StillTimerService`, sincronizzazione atomica dello storico e ripristino sicuro del Non Disturbare all'avvio.

### Versione 2.0.3
- **4 Temi Stagionali OLED Unificati**: introdotti **Primavera**, **Estate**, **Autunno** e **Inverno** condivisi tra smartphone e Wear OS.
- **3° Stile Visivo Candela & Miglioramenti Clessidra / Ruota Zen (Smartphone)**: aggiunta la **Candela** animata (cera fusa, stoppino con brace, fiamma organica con shader AGSL FBM su Android 13+ e fallback Canvas), evoluta la **Clessidra** con sabbia e 40 granelli a caduta lenta, e raffinata la **Ruota Zen** con cursore a brace d'incenso.
- **4° Timbro Tingsha & Campana Intermedia Dedicata**: aggiunto il timbro **Tingsha** (2640 Hz) e resa indipendente la scelta del timbro per la campana intermedia (predefinita su Tingsha) rispetto alla campana principale.
- **Schermo Attivo & Risparmio Energetico**: mantenimento dello schermo acceso durante la sessione su smartphone e orologio e loop grafici limitati a ~40 fps con pausa automatica.

### Versione 2.0.2
- **Regolazione Live del Timer (Smartphone)**: aggiunta la possibilità di modificare la durata (`-5m`, `-1m`, `+1m`, `+5m`) in tempo reale anche a sessione avviata o in pausa.
- **Temi OLED, Aggiornamenti In-App & Layout Reattivo**: nuovi temi OLED e personalizzazioni visive, controllo silenzioso degli aggiornamenti su Google Play Store e refactor del layout del quadrante principale con adattamento reattivo su diversi formati di schermo.

### Versione 2.0.0
- **Modalità Zen, Tema Autunno Caldo & Prima Clessidra (Smartphone)**: aggiunto il tocco sul timer per nascondere/mostrare le cifre durante la pratica, introdotta la palette *Autunno Caldo Zen* e la prima grafica **Clessidra** animata.
- **Controllo Volume Campana & Modalità Avviso**: introdotta la regolazione del volume (20%–100%) con anteprima e la scelta tra *Entrambi*, *Campana* e *Vibrazione* (con vibrazione compatibile con Non Disturbare).
- **Indipendenza Orologio & Ghiera Wear OS a 360°**: impostazioni completamente indipendenti tra smartphone e smartwatch, restyling Wear OS a ghiera circolare con supporto alla **corona/rotella fisica** e impostazioni su sottopagine verticali.
- **Affidabilità Health Connect**: deduplicazione delle sessioni tramite `clientRecordId`, sincronizzazione serializzata e pulsante **"Risincronizza storico"** nelle impostazioni.

### Versione 1.0.1
- **Fix Pulsanti Durata & Versionamento Dinamico**: risolto il bug di impaginazione nel cerchio timer alla pressione del pulsante 5 minuti su smartphone (`maxLines = 1`, `softWrap = false`), centralizzato il numero di versione tramite `BuildConfig.VERSION_NAME` tra `:app` e `:wear` e aggiornati `targetSdk` / `versionCode`.

### Versione 1.0.0
- **Release Iniziale Open Source (GNU GPLv3 — Android & Wear OS)**: prima versione completa 100% offline con app smartphone in **Jetpack Compose Material 3** e app smartwatch **Wear OS** (con **Scheda Rapida / Tile** e modalità **Ambient OLED**).
- **Timer Essenziale & Gong Procedurale**: preset rapidi (`5m`, `10m`, `15m`, `20m`, `∞`), regolazione fine (`±1m`, `±5m`), ritardo di preparazione, campana intermedia, modalità Non Disturbare (DND) automatica, conteggio **Overtime**, sintesi audio real-time tramite `AudioTrack` (**432 Hz**, **528 Hz**, **216 Hz**) e feedback aptico.
- **Background Affidabile & Health Connect**: `ForegroundService` con `PARTIAL_WAKE_LOCK` e clock monotonico (`SystemClock.elapsedRealtime()`), storico locale, integrazione nativa in sola scrittura con **Google Health Connect** (`WRITE_MINDFULNESS` / `MindfulnessSessionRecord`), sincronizzazione offline Watch → Phone via `Wearable Data Layer` e localizzazione in **Italiano** e **Inglese**.

---

## 🇬🇧 English Version

### 🌐 Web App (PWA) — Version 1.0.0
- **100% Client-Side Offline Web App / PWA ([sanluca.github.io/Still/app](https://sanluca.github.io/Still/app/))**: lightweight browser meditation timer with offline Service Worker caching, installable Web App manifest, zero servers, zero cookies, local `localStorage` preferences and history, and **UTF-8 CSV** export compatible with the Android app.
- **Drift-Free Timer, Real Bells & Seasonal OLED Themes**: monotonic clock (`performance.now()`), `Screen Wake Lock API`, quick presets (`5`–`60m`) + custom duration (`1`–`240m`), preparation countdown, intermediate intervals, independent `1 / 2 / 3` strike counts for start, intervals, and completion, 13 real Tibetan bell `.ogg` recordings (Pixabay) with automatic Web Audio API synthesis fallback when `.ogg` is unsupported, 3 looping `.ogg` soundscapes + synthesized 136.1 Hz Om drone, 2 visual styles (**Essential** with tap-to-hide digits and **Zen Wheel**), 4 seasonal OLED themes, and **EN / IT** language switcher.

### 📱 Android & Wear OS App

### Version 4.2.0
- **Curved Scrollbar, Rotary Focus & Wear OS Quality Refinements**: added a curved scrollbar (with linear fallback on rectangular displays) across all scrollable Wear OS settings subpages, automatic rotary focus restoration after the heart-rate permission dialog, `12h / 24h` system clock format support, and minimum font size / full-width vertical touch-target refinements matching Wear OS guidelines.

### Version 4.1.0
- **Customizable Bell Strikes & Vibrations (Start, Intermediate & End — Phone & Wear OS)**: configure **1, 2, or 3 strikes / vibrations** independently for session start (default `1`), intermediate intervals (default `1`), and session completion (default `3`), available both in global settings and **Meditation Presets** on smartphones as well as directly in on-wrist settings on **Wear OS**.
- **Intermediate Interval & Clean Vibration-Only Layout (Wear OS)**: added on-wrist **intermediate interval** support (`Off`, `1m`–`60m` with configurable `1 / 2 / 3` intermediate strikes); when **Vibration-only** mode is selected, bell volume controls and the bell sound selection subpage are automatically hidden for a cleaner menu.

### Version 4.0.0
- **Google Filament 3D PBR Rendering (`1.75.1`) Across All 4 Visual Styles (Smartphone)**: migrated all 4 timers (**Essential**, **Zen Wheel**, **Hourglass**, and **Candle**, featuring a new **brushed-brass chamberstick holder**, tilt-reactive volumetric flame, rising glowing sparks, and extinguishing smoke wisp) to transparent **Google Filament** 3D PBR rendering with dynamic lighting and procedural materials (subsurface-scattered wax, refractive glass with 3D sand physics, rippled water pond, satin ring with accelerometer parallax), capped at ~40 fps with automatic pause when covered by dialogs and a 2D Canvas fallback for previews and broad device compatibility.
- **Independent Audio Volume with Automatic Restore (Smartphone)**: via `SystemMediaVolumeGuard`, bells and ambient soundscapes play at the percentage selected inside the app even when the phone's media volume is low or muted, silently lifting the `STREAM_MUSIC` carrier (with no system popup, up to 85% on the built-in speaker and capped at a hearing-safe 55% on Bluetooth/wired/USB headphones), honoring manual mute via physical volume keys during a session, and automatically restoring the phone's original media volume on pause, stop, or preview end.
- **4-Tab Adaptive Settings & Unified Responsive Dialogs (Phone & Tablet)**: organized settings into 4 focused tabs (**Bells**, **Ambient**, **Style**, **System**) with a side navigation rail on landscape/tablets and a shared adaptive dialog container (`StillAdaptiveDialog`) across all app dialogs (Settings, Statistics, Day Detail, Presets, Reminders, Guide, What's New, and Privacy) for clean legibility on compact phones (320–360 dp), large fonts, and tablets.
- **Full 5-Language Support & Wear OS Refinements (Ambient Mode, Persisted Pause, Tile & Seasonal Themes)**: added complete **Spanish**, **French**, and **German** localizations alongside **English** and **Italian** across all 3 modules (`:core`, `:app`, `:wear`). On Wear OS, added Ambient Mode burn-in protection, automatic return to the timer on ambient entry, persisted paused timer state, a full-surface clickable **Tile** with perimeter arc, aligned seasonal OLED themes, and multi-watch layout polish (192 dp to 227+ dp).
- **Memory, R8 & Android 15–16 Compliance Optimizations (Phone & Wear OS)**: streamlined R8/ProGuard configuration removing redundant package-wide keep rules (−89% locked R8 seeds on Wear OS and −88% on smartphone for lower RAM usage and smaller DEX footprint), native-density adaptive icon foregrounds and Tile preview assets (`drawable-xxxhdpi` `432×432 px` and `drawable-nodpi`) eliminating runtime bitmap upsampling in memory, adaptive unlocked orientation on tablets/foldables (`sw >= 600dp`), Predictive Back, strict `BOOT_COMPLETED` decoupling from Foreground Services (Android 15+), and **16 KB** ELF native page alignment.

### Version 3.2.1
- **Simplified Heart Rate Permission (Wear OS)**: removed `READ_HEART_RATE` on Wear OS while keeping `targetSdk 35` and only the optional local `BODY_SENSORS` permission, updating `PRIVACY.md` and `README.md` accordingly.

### Version 3.2.0
- **13 Real Tibetan Bell Recordings (`.ogg` in `:core`) with Natural Overlap (Phone & Wear OS)**: replaced the 9 synthesized timbres with **13 real Tibetan singing bowl and bell recordings** (sourced from **Pixabay**, shared in the `:core` module, and played via `MediaPlayer` with natural overlapping decay on multi-strike chimes and a perceptual quadratic volume curve): *Tibetan Bowl*, *Pure Bell*, *Tibetan Gong*, *Temple Bowl*, *High Zen Bell*, *Harmonic Bowl*, *Warm Bowl*, *E-Flat Bowl*, *Monk's Gong*, *Bright Strike*, *Deep Bowl*, *Low Bowl*, and *Natural Bowl*.
- **Contemplative Launch Quote Overlay (Smartphone)**: on cold launch (when no session is running or paused), a brief fade-in/fade-out quote appears (*"Remember: everything is impermanent."*), dismissible immediately by tapping anywhere or pressing Back.
- **Offline Guide (`?`) & One-Time "What's New" Dialog (Smartphone)**: added a **`?`** button in the top bar opening a fully offline three-section guide (*How to meditate*, *What is Still*, *Privacy at a glance*), alongside a versioned *What's New* dialog shown once per release in coordinated startup order without overlapping other prompts.
- **Heart Rate `Off` / `On` Toggle, `OngoingActivity` Fix & Direct Tile Launch (Wear OS)**: watch settings provide a persistent **Heart rate (`Off` / `On`)** toggle (when `Off`, `StillTimerService` starts with `specialUse` only, never registers the heart rate sensor, and syncs sessions without BPM; automatically resets to `Off` if system permission is revoked externally). Upgraded `wear-ongoing` to `1.1.0`, fixed dynamic `OngoingActivity` updates across preparation → active meditation → overtime transitions, and tapping the **Wear OS Tile** now always opens the main timer screen instead of resuming the last visited settings subpage.
- **Shared `:core` Module, Modular Refactoring & Unit Tests**: introduced the internal `:core` library module (`com.sanluca.still.core`) to share the bell engine (`BellAudioPlayer`), all 13 `.ogg` bell recordings and localized strings, haptic alerts (`HapticUtils`), and common utilities (`StillCoreUtils`) across `:app` and `:wear`. Split large files by responsibility, extracted dedicated state holders (`StillScreenStateHolder`, `WearScreenStateHolder`) and a centralized `AudioPreviewController`, grouped UI parameters into `@Immutable` state/action models, consolidated Wear OS timer updates onto a single `StateFlow` channel (removing the redundant `BroadcastReceiver`), and introduced the JVM unit test suite across `:core`, `:app`, and `:wear`.

### Version 3.1.0
- **Audio Focus & Headphone Disconnect Handling (Smartphone)**: automatic Audio Focus and `ACTION_AUDIO_BECOMING_NOISY` (Bluetooth/wired headphone disconnect) handling across both `Media3 ExoPlayer` soundscapes and the 136.1 Hz `AudioTrack` drone, with clean stop and resource release. Eliminated double ducking when bells chime over an active ambient soundscape.
- **Android 15–16 (`targetSdk 36`) Edge-to-Edge & Large-Font Accessibility**: updated to `activity-compose 1.13.0` and `fragment-ktx 1.8.9`, full-bleed atmospheric edge-to-edge layout, `TextAutoSize.StepBased` on circular timers and calendar days, adaptive layouts for large font sizes across phone and watch (`FlowRow` volume controls on 192×192 dp circular screens), and localized IT/EN Health Connect session notes.
- **Foreground Service, Data Layer & Wear OS Tile Stability**: `SupervisorJob()` and explicit `FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK` on `StillTimerService` (Android 14+), defensive validation on incoming Wear OS sync payloads (`WearListenerService`), automatic Wear OS Tile refresh on theme changes, dedicated `tile_preview.png` preview asset, and hardened watch Service/UI state synchronization.

### Version 3.0.0
- **Real Looping Ambient Soundscapes (Media3 ExoPlayer), Custom Audio Files & 136.1 Hz Drone (Smartphone)**:
  - **6 built-in `.ogg` ambient tracks** (sourced from **Pixabay**) played in gapless continuous loop via **Jetpack Media3 ExoPlayer**: **Light Rain**, **Gentle Rain**, **Birds & Rain**, **Ocean**, **River**, and **Forest**.
  - **136.1 Hz Om Drone** synthesized procedurally in 16-bit stereo PCM streaming (`AudioTrack`) with perfect fifth, sub-octave, upper octave, subtle binaural detune (±0.28 Hz), and slow harmonic breathing.
  - **Custom local audio file (`.mp3` / `.ogg`)**: pick your own local track using Android's native file picker (*Storage Access Framework* / `OpenDocument`), with persistent URI and display name storage plus safe error handling if the file is moved or deleted.
  - Includes smooth raised-cosine fades (2.5 s in, 2.0 s out), **automatic ducking** (attenuated to 35%) whenever a bell rings, live preview, and stepped volume controls (`−`/`+`, 10%–100%) with a perceptual quadratic curve.
- **9 Synthesized 16-bit PCM Bell Timbres & Soft Haptic Pulse (Phone & Wear OS)**: added 5 soft bells alongside the 4 classic timbres across phone and watch, plus gentle ramped single-pulse haptic alerts.
- **4 Visual Styles (with "Essential" as default)**: **Essential**, **Zen Wheel**, **Hourglass**, and **Candle** (with dying ember and procedural rising smoke wisp).
- **Single Source of Truth (`StateFlow`), Calendar & CSV Backup**: `StillTimerService` owning active timer state via `StateFlow` on smartphones, dedicated monochrome notification icon, `BackHandler` protection while active, monthly calendar history view with daily drill-down, BPM stats, and local UTF-8 CSV export/import with automatic deduplication.
- **Complete Wear OS Experience**: persisted last selected duration, preparation countdown, Watch Face Complication (`StillComplicationService`), and silent local heart-rate sampling via `BODY_SENSORS` synced to the phone's local history.
- **Customizable Meditation Presets & Silent Reminders (Smartphone)**: full preset management recalled from the top bar **`P`** button and optional silent local reminders automatically skipped if you have already meditated today.

### Version 2.0.4
- **44.1 kHz Stereo Gong Synthesis (Smartphone)**: stereo bell synthesis with spatial micro-detuning, Schroeder Allpass reverb diffusion, and perceptual exponential volume scaling.
- **Monthly Calendar & Streaks (Smartphone)**: interactive monthly calendar in Statistics with daily details and `LocalDate`-based **Current Streak** and **Best Streak** tracking without a 365-day cap.
- **Android Auto Backup**: configured `backup_rules.xml` and `data_extraction_rules.xml` for automatic backup and restore of history and preferences (`still_prefs.xml`).
- **Wear OS Redesign & `OngoingActivity`**: proportional non-overlapping circular layout, watch-face `OngoingActivity` chip, completion screen wake-up via Full-Screen Intent, accidental swipe-to-dismiss protection during sessions, Unlimited (`∞`) watch mode, and paused animations in Ambient Mode.
- **Stability & Concurrency**: preparation countdown moved into `StillTimerService`, atomic history synchronization, and safe Do Not Disturb restoration on launch.

### Version 2.0.3
- **4 Unified Seasonal OLED Themes**: introduced **Spring**, **Summer**, **Autumn**, and **Winter** shared across smartphone and Wear OS.
- **3rd Visual Style (Candle) & Hourglass / Zen Wheel Refinements (Smartphone)**: added animated **Candle** (melting wax, curved wick, organic flame with AGSL FBM shader on Android 13+ and Canvas fallback), upgraded **Hourglass** with 40 slow-falling sand grains, and refined **Zen Wheel** with an incense-ember cursor.
- **4th Timbre (Tingsha) & Dedicated Intermediate Bell**: added **Tingsha** (2640 Hz) and separated the intermediate interval bell preference (defaulting to Tingsha) from the main start/end bell.
- **Keep Screen On & Power Efficiency**: screen kept awake during active sessions on phone and watch, with graphic loops capped at ~40 fps and paused automatically when idle.

### Version 2.0.2
- **Live Timer Adjustments (Smartphone)**: adjust session duration (`-5m`, `-1m`, `+1m`, `+5m`) in real time while meditating or paused.
- **OLED Themes, In-App Updates & Responsive Layout**: added OLED/custom themes, silent Google Play Store in-app update checks, and responsive main timer layout improvements across screen sizes.

### Version 2.0.0
- **Zen Mode, Warm Autumn Theme & First Hourglass (Smartphone)**: tap the active timer to hide or show digits, introduced the *Warm Autumn Zen* palette, and debuted the animated **Hourglass** visual timer.
- **Bell Volume Control & Alert Modes**: added stepped bell volume control (20%–100%) with preview and selectable alert modes (*Both*, *Bell*, *Vibrate*) with DND-compatible haptic alerts.
- **Standalone Watch Settings & 360° Wear OS Dial**: made phone and watch settings fully independent, redesigned Wear OS with a 360° circular layout, rotary crown/bezel scrolling, and vertical settings pages.
- **Health Connect Reliability**: deterministic session deduplication with `clientRecordId`, serialized sync, and one-tap **"Resync history"** in settings.

### Version 1.0.1
- **Duration Button Layout Fix & Dynamic Versioning**: fixed timer text wrapping when pressing the 5-minute preset on smartphones (`maxLines = 1`, `softWrap = false`), centralized version reporting via `BuildConfig.VERSION_NAME` across `:app` and `:wear`, and updated `targetSdk` / `versionCode`.

### Version 1.0.0
- **Initial Open-Source Release (GNU GPLv3 — Android & Wear OS)**: first 100% offline release featuring a **Jetpack Compose Material 3** smartphone app and a **Wear OS** companion app (with **Quick Launch Tile** and **Ambient OLED** mode).
- **Essential Timer & Real-Time Procedural Gong**: quick presets (`5m`, `10m`, `15m`, `20m`, `∞`), fine controls (`±1m`, `±5m`), preparation delay, intermediate bell, automatic Do Not Disturb (DND), **Overtime** tracking, real-time `AudioTrack` bell synthesis (**432 Hz**, **528 Hz**, **216 Hz**), and haptic alerts.
- **Reliable Background Timing & Health Connect**: `ForegroundService` with `PARTIAL_WAKE_LOCK` and monotonic clock (`SystemClock.elapsedRealtime()`), local session history, write-only **Google Health Connect** integration (`WRITE_MINDFULNESS` / `MindfulnessSessionRecord`), offline Watch → Phone sync via `Wearable Data Layer`, and **English / Italian** localizations.
