# Still — Minimal Zen Timer

[🇮🇹 Versione Italiana](#-versione-italiana) | [🇬🇧 English Version](#-english-version) | [🌐 Website (EN)](https://sanluca.github.io/Still/) | [🌐 Sito (IT)](https://sanluca.github.io/Still/it/) | [🌐 Web App](https://sanluca.github.io/Still/app/) | [▶ Google Play](https://play.google.com/store/apps/details?id=com.sanluca.still) | [🔒 Privacy](PRIVACY.md) | [📋 Changelog](CHANGELOG.md)

---

# 🇮🇹 Versione Italiana

## Cos'è Still?
Still è un'applicazione open source, **100% offline** (priva dei permessi `INTERNET` e `ACCESS_NETWORK_STATE`) per Android e Wear OS, disponibile su **[Google Play Store](https://play.google.com/store/apps/details?id=com.sanluca.still)** e sul sito **[sanluca.github.io/Still/it/](https://sanluca.github.io/Still/it/)**, concepita per **Meditazione silenziosa** (Mindfulness e Vipassana), **Respirazione Guidata** e **5 Riti Tibetani**. È inoltre disponibile una **[Web App offline (PWA)](https://sanluca.github.io/Still/app/)** leggera e 100% client-side, utilizzabile direttamente da browser desktop o mobile senza account né installazione obbligatoria. A differenza di molti altri timer commerciali, Still si concentra sul minimalismo assoluto, sull'affidabilità del conteggio a schermo spento o attivo e sull'integrazione nativa e trasparente con **Google Salute (Health Connect)**.

> 📋 La cronologia completa delle versioni (app Android/Wear OS e Web App) è disponibile in **[CHANGELOG.md](CHANGELOG.md)**.

---

## Screenshot

### Smartphone (Android)
| Timer | Candela 3D | Clessidra 3D | Impostazioni | Statistiche e Storico |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/assets/screenshots/phone_timer.png" width="155" alt="Timer Smartphone" /> | <img src="docs/assets/screenshots/phone_candle.png" width="155" alt="Candela 3D Smartphone" /> | <img src="docs/assets/screenshots/phone_hourglass.png" width="155" alt="Clessidra 3D Smartphone" /> | <img src="docs/assets/screenshots/phone_settings.png" width="155" alt="Impostazioni Smartphone" /> | <img src="docs/assets/screenshots/phone_stats.png" width="155" alt="Statistiche Smartphone" /> |

### Smartwatch (Wear OS)
| Timer Wear OS | Sessione Attiva Wear OS | Impostazioni Wear OS |
| :---: | :---: | :---: |
| <img src="docs/assets/screenshots/wear_timer.png" width="150" alt="Timer Wear OS" /> | <img src="docs/assets/screenshots/wear_timer_active.png" width="150" alt="Sessione Attiva Wear OS" /> | <img src="docs/assets/screenshots/wear_settings.png" width="150" alt="Impostazioni Wear OS" /> |

---

## Come funziona l'App

### 📱 App Smartphone (Android)
- **4 Pratiche Unificate in Impostazioni → Stile (Meditazione, Respirazione, 5 Riti & 5 Riti + Meditazione)**: oltre alla meditazione silenziosa, Still include la **Respirazione Guidata** con il **Vaso di Quiete 3D PBR (*Kumbhaka*)** su **Google Filament** (vetro fumé, liquido luminoso continuo reattivo all'accelerometro che si placa a specchio in *Kumbhaka*, particelle 3D *Anicca*, fallback 2D Canvas, ritmi *Coerente 5-5*, *Box 4-4-4-4*, *Rilassamento 4-7-8* con aptica ritmica e meditazione silenziosa finale opzionale), i **5 Riti Tibetani** fedeli a *The Eye of Revelation* (3–21 ripetizioni dispari, Rito 1 a *Ripetizioni* / *A tempo* / *Salta*, pausa tradizionale con mani sui fianchi e figure calligrafiche fluide **Sumi-e** con cinematica ancorata a terra, curve di Bézier, scia d'inchiostro uniforme e morphing morbido) e il flusso concatenato **5 Riti + Meditazione**, affiancati da una **guida vocale offline (TTS)** opzionale basata esclusivamente sulle voci locali del dispositivo. Tocca la pratica attiva per nascondere o mostrare le etichette in dissolvenza Zen.
- **4 Stili Visivi 3D PBR (Essenziale, Ruota Zen, Clessidra & Candela)**: scegli nelle impostazioni tra **Essenziale** (predefinito), **Ruota Zen** (stagno con increspature e goccia luminosa), **Clessidra** (fisica 3D della sabbia e 40 granelli indipendenti) e **Candela** (portacandela in ottone spazzolato, cera traslucida con *subsurface scattering*, fiamma volumetrica reattiva all'inclinazione, scintille e fumo allo spegnimento), tutti renderizzati in 3D PBR tramite **Google Filament** a ~40 fps (con fallback 2D Canvas e arresto automatico del loop in pausa/stop/dialog). Tocca il timer in corso per nascondere o mostrare le cifre.
- **Impostazioni a 4 Schede Adattive**: le opzioni sono organizzate in 4 sezioni chiare (**Campane**, **Ambiente**, **Stile**, **Sistema**) con adattamento automatico per smartphone compatti, standard e tablet.
- **4 Temi Stagionali OLED**: scegli nelle impostazioni tra **Primavera**, **Estate**, **Autunno** e **Inverno**, calibrati su sfondo nero OLED per ridurre l'affaticamento visivo e il consumo energetico.
- **Regolazione del Tempo (Anche a Sessione Avviata)**: imposta la durata o seleziona **∞ (Infinito)** per una sessione senza limiti. Puoi usare i pulsanti `-5m`, `-1m`, `+1m` e `+5m` sia prima di partire sia **in tempo reale durante la meditazione** (o in pausa) per allungare o accorciare la sessione senza interromperla, con indicazione del tempo iniziale sotto il timer.
- **Ritardo Iniziale (Preparazione)**: imposta un tempo di preparazione in secondi dalle impostazioni: Still gestisce il conto alla rovescia (*"Preparati"*) direttamente nel Foreground Service prima di far suonare il gong di inizio sessione.
- **13 Campane Tibetane Reali, Rintocchi Personalizzabili & Modalità Avviso**: 13 registrazioni reali `.ogg` di campane e ciotole tibetane (da **Pixabay**, condivise nel modulo `:core`) riprodotte tramite `MediaPlayer` con sovrapposizione naturale dei rintocchi (**Ciotola tibetana**, **Campanella pura**, **Gong tibetano**, **Campana del tempio**, **Campana Zen acuta**, **Campana armonica**, **Ciotola calda**, **Ciotola in Mi♭**, **Gong del monaco**, **Tocco chiaro**, **Campana profonda**, **Ciotola grave**, **Ciotola naturale**), regolazione del volume a step (`−`/`+`, 20%–100%, curva quadratica percettiva e portante audio indipendente dal volume multimediale basso/muto del telefono, con limite protettivo in cuffia e ripristino automatico del volume originario a fine sessione), modalità di avviso (*Entrambi*, *Campane*, *Vibrazione*), scelta separata del numero di rintocchi/vibrazioni (**1, 2 o 3**) all'inizio (default `1`), negli intervalli intermedi (default `1`) e alla fine (default `3`), e vibrazione aptica morbida a impulsi modulati.
- **Sottofondo Sonoro (Tracce Pixabay, Bordone 136.1 Hz & File Personale)**: scegli dalle impostazioni tra *Spento*, 6 ambienti reali `.ogg` in loop continuo (*Pioggia leggera*, *Pioggia dolce*, *Uccelli e pioggia*, *Onde*, *Fiume*, *Foresta* — da **Pixabay**), il *Bordone* sintetizzato a 136.1 Hz oppure un **file audio personale (`.mp3` / `.ogg`)** scelto dal telefono via *Storage Access Framework*. Il sottofondo entra con dissolvenza morbida dopo la preparazione, si attenua dolcemente durante i rintocchi delle campane e sfuma gradualmente in pausa o allo stop, con regolazione volume a step (`−`/`+`, 10%–100%).
- **Campana Intermedia con Timbro e Rintocchi Dedicati**: se attivata dalle impostazioni (es. ogni 5, 10 o 15 minuti), puoi scegliere tra tutti i 13 timbri il richiamo intermedio dedicato (predefinito su **Campanella pura**) e il numero di rintocchi/vibrazioni (**1, 2 o 3**, default `1`), indipendenti dalla campana di inizio/fine meditazione.
- **Preset di Meditazione (`P`)**: gestisci i tuoi profili nelle **Impostazioni** (*Gestisci Preset*) con supporto a tutti i parametri dell'app (inclusi i rintocchi/vibrazioni di inizio, intermedi e fine, tutti opzionali con fallback sulle impostazioni globali e scorciatoia *Usa attuali* / *Tutto globale*) e selezionali dalla barra superiore con **`P`** (oppure **Nessuno** per i globali). L'avvio resta sempre manuale tramite *Inizia Meditazione* o toccando Candela, Clessidra, Ruota Zen o Essenziale.
- **Non Disturbare Automatico (DND)**: se abilitato e autorizzato nelle impostazioni di sistema, Still attiva automaticamente la modalità Non Disturbare all'avvio della sessione e salva il filtro precedente in un file dedicato (`still_dnd_state`, escluso dal backup) per ripristinarlo in sicurezza in pausa, allo stop o al rientro dopo una chiusura forzata.
- **Promemoria di Meditazione (Opzionali e Silenziosi)**: disabilitati di default e configurabili nelle **Impostazioni** con orario e frequenza (*Ogni giorno*, *Giorni scelti*, *Ogni 2 giorni*, *Ogni 3 giorni*). Utilizzano un canale Android nativo silenzioso di default (senza suono né vibrazione, personalizzabile dalle impostazioni di sistema di Android), si riprogrammano localmente dopo riavvii o cambi d'orario senza usare server esterni, saltano automaticamente l'avviso se hai già meditato nella giornata e aprono Still al tocco per scegliere liberamente come meditare.
- **Overtime (Minuti Extra)**: al raggiungimento del tempo previsto vengono riprodotti i rintocchi/vibrazioni finali configurati (**1, 2 o 3**, predefiniti a `3`). Il timer continua a conteggiare i minuti extra (Overtime), consentendoti di decidere se salvare solo il tempo pianificato oppure includere i minuti extra.
- **Schermo Attivo, Foreground Service `StateFlow` & Protezione Back**: durante la sessione lo schermo rimane attivo (`FLAG_KEEP_SCREEN_ON`) e il tasto/gesto Indietro è bloccato (`BackHandler`) per evitare interruzioni accidentali. Il *Foreground Service* (`StillTimerService`, tipo `mediaPlayback`) con `PARTIAL_WAKE_LOCK` dinamico, icona monocromatica dedicata, stato esposto via `StateFlow` e chiusura differita dopo la dissolvenza audio garantisce conteggio rigoroso su `SystemClock.elapsedRealtime()` e riaggancio automatico della UI anche se l'Activity viene ricreata dal sistema.
- **Calendario Mensile, Storico Locale, BPM & Backup CSV**: ogni sessione viene registrata nello **Storico Locale (`≡`)** con statistiche, serie di giorni consecutivi (attuale e record), media complessiva del battito cardiaco, **calendario mensile interattivo** con dettaglio giornaliero (inclusi gli eventuali BPM rilevati dall'orologio) e funzioni di **Esporta / Importa in CSV UTF-8** tramite selettore di sistema (supporto `,` e `;` per Excel/Calc e deduplicazione automatica).
- **Coda di Sincronizzazione & Risincronizzazione Google Salute**: se Google Salute è collegato, ogni sessione viene sincronizzata senza duplicati (`clientRecordId`); se temporaneamente non disponibile o proveniente dall'orologio, viene accodata e inviata automaticamente al rientro. Con **"Risincronizza storico"** puoi inviare tutto lo storico pregresso in un solo tocco.
- **Aggiornamenti In-App (Play Store)**: all'apertura (solo quando nessuna meditazione è in corso), l'app verifica in modo silenzioso la presenza di aggiornamenti su Google Play proponendo il download flessibile in background.

### ⌚ App Orologio (Wear OS)
- **Tutte e 4 le Pratiche al Polso & Interfaccia Circolare**: navigazione fluida a pagine (`VerticalPager` e `HorizontalPager`) con supporto a **Meditazione**, **Respirazione Guidata** (Vaso *Kumbhaka*), **5 Riti Tibetani** (silhouette Sumi-e) e **5 Riti + Meditazione**, anello di avanzamento / sigillo a segmenti, pulsanti `[-]` / `[+]`, supporto alla **corona rotante / ghiera**, protezione dal gesto Indietro durante la sessione e **persistenza dell'ultima durata selezionata** (inclusa modalità `∞`).
- **13 Campane Tibetane Reali, Intervalli & Rintocchi Personalizzabili**: riproduzione tramite `MediaPlayer` di tutte e 13 le campane reali `.ogg` dal modulo condiviso `:core` con anteprima al tocco, rispetto del volume di sistema e rintocco aptico morbido con rampa graduale (`triggerHapticGong`: configurabile a **1, 2 o 3** rintocchi/vibrazioni per inizio, intervalli intermedi e fine sessione, con fallback multi-impulso sui dispositivi senza controllo d'ampiezza).
- **Impostazioni Complete da Polso**: scorrendo accedi alla selezione **Pratica** (ritmo respiro, ripetizioni/Rito 1/cadenza/pausa 5 Riti, opzione schermo attivo durante pratiche guidate), **Modalità avviso** (*Entrambi*, *Campane*, *Vibraz.*, che nasconde automaticamente volume e lista campane per un menu ancora più essenziale), **Volume campana** (20%–100%), **Rintocchi inizio** (`1` / `2` / `3`), **Rintocchi fine** (`1` / `2` / `3`), **Intervallo intermedio** (`Off`, `1m`–`60m` + **Rintocchi intermedie** `1` / `2` / `3`), selettore **Rileva battito** (`Off` / `On`), selettore completo dei **13 timbri**, **Tema stagionale** e **Ritardo di preparazione**.
- **Rilevazione Silenziosa del Battito Cardiaco (Opzionale)**: attivabile o disattivabile in qualsiasi momento dalle impostazioni dell'orologio. Quando è attiva e autorizzata (permesso locale `BODY_SENSORS`), `StillTimerService` esegue un campionamento leggero e intermittente del sensore cardiaco durante la meditazione attiva, senza mai mostrare numeri sull'orologio; quando è spenta il sensore non viene registrato e la sessione viene sincronizzata senza BPM. Alla chiusura della sessione, gli eventuali valori sintetici (iniziale, finale, medio) vengono inviati allo storico locale del telefono tramite `Wearable Data Layer` (mai a Health Connect).
- **Modalità Ambient & Risparmio Energetico**:
  - L'Activity implementa `AmbientModeSupport` (Always-on a 1 Hz su sfondo nero puro `Color.Black` con protezione anti-burn-in OLED).
  - `StillTimerService` utilizza `PARTIAL_WAKE_LOCK` dinamico, notifica con icona dedicata di Still e *Ongoing Activity* sul quadrante per rientrare subito nella sessione.
- **Scheda Rapida (Tile) OLED & Complicazione Quadrante**: include la **Scheda rapida Wear OS** (`StillTileService`) su sfondo OLED nero puro `#000000` con anello perimetrale semantico a segmenti, riepilogo leggibile della pratica corrente e **cambio pratica in un tocco**, oltre alla **Complicazione per il quadrante** (`StillComplicationService`, tipi `SHORT_TEXT` e `MONOCHROMATIC_IMAGE`).

---

## 🔒 Integrazione con Google Salute (Health Connect) & Privacy

Still adotta un approccio rigoroso e trasparente alla tutela dei dati personali:

- **100% Offline, Zero Permessi di Rete (`INTERNET` e `ACCESS_NETWORK_STATE`)**: nessuno dei moduli dichiara `INTERNET` né `ACCESS_NETWORK_STATE`; nessun server, nessun account, zero pubblicità e zero tracker.
- **Mindfulness Nativa (Non come Esercizio)**: le sessioni vengono salvate come record nativi `MindfulnessSessionRecord` (`MINDFULNESS_SESSION_TYPE_MEDITATION`, `MINDFULNESS_SESSION_TYPE_BREATHING` o `MINDFULNESS_SESSION_TYPE_MOVEMENT`, `Metadata.activelyRecorded`) nella sezione **Mindfulness / Benessere mentale** di Google Salute.
- **Permessi Minimi di Sola Scrittura su Health Connect**: Still richiede unicamente `WRITE_MINDFULNESS` (`android.permission.health.WRITE_MINDFULNESS`) e **non legge alcun dato** da Health Connect.
- **Battito Cardiaco Opzionale Solo Locale su Wear OS**: se l'utente concede il permesso locale `BODY_SENSORS` sull'orologio, i BPM sono letti solo localmente dal sensore hardware durante la sessione e salvati nello storico locale del telefono, senza invio a Health Connect o a terze parti.
- **Informativa sui Permessi di Sistema**: supporta gli intent nativi `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE` (Android 13) e `android.intent.action.VIEW_PERMISSION_USAGE` protetto da `START_VIEW_PERMISSION_USAGE` (Android 14+).
- L'informativa completa è consultabile in [PRIVACY.md](PRIVACY.md).

---

## 🛠️ Scelte Tecniche e Architettura
- **Versioni e Rilasci**: le versioni correnti per [Google Play](https://play.google.com/store/apps/details?id=com.sanluca.still) (Android e Wear OS) e la [Web App (PWA)](https://sanluca.github.io/Still/app/) sono documentate in [CHANGELOG.md](CHANGELOG.md).
- **Architettura 100% Offline, Ottimizzazione Memoria R8 & Compatibilità Play Store**: nessun permesso `INTERNET` né `ACCESS_NETWORK_STATE` in `:core`, `:app` e `:wear`; `targetSdk 36` (Android 16) su `:app` e `targetSdk 35` su `:wear`, shrinking R8 full-mode basato sulle consumer rules ufficiali degli AAR (zero regole `PACKAGE_WIDE`), asset grafici alle densità native (`drawable-xxxhdpi` `432×432 px` e `drawable-nodpi`) senza upsampling in RAM, Predictive Back (`enableOnBackInvokedCallback="true"`), orientamento adattivo runtime (verticale su smartphone, libero su tablet/pieghevoli `sw >= 600dp` e in multi-finestra con `android.hardware.screen.portrait` `required="false"`), librerie native `.so` allineate a pagine da **16 KB**; backup selettivo su `:app` (`still_prefs.xml` incluso, `still_dnd_state.xml` e `still_volume_guard_state.xml` esclusi) e `allowBackup="false"` su `:wear`.
- **Struttura Modulare (`:core`, `:app`, `:wear`)**:
  - **`:core`** (`com.sanluca.still.core`, `minSdk 26`): libreria condivisa tra telefono e orologio con `BellAudioPlayer` (catalogo 13 campane `.ogg`, `MediaPlayer` con sovrapposizione e risorse localizzate EN/IT/ES/FR/DE), `HapticUtils` (`triggerHapticGong`, `triggerGuidedHaptic`, `cancelGongVibration`), `StillCoreUtils` (`PracticeMode`, `formatTime`, costanti `ALERT_MODE_*` e Data Layer), `BreathingEngine`, `FiveRitesEngine` e `PoseModel` (cinematica 2D Sumi-e dei 5 Riti).
  - **`:app`**: `MainActivity`, `StillScreenStateHolder`, `StillTimerService`, `AmbientSoundPlayer`, `AudioPreviewController`, `SystemMediaVolumeGuard`, `StillTtsCoach`, `StillTopBar`, `StillTimerCenterStage`, `StillBottomControls`, `StillBellDropdown`, `StillAdaptiveDialog`, `StillSettingsDialog`, `GuidedPracticeOptionsDialog`, `StillStatsDialog`, `StillInfoDialogs`, `StillPresetListDialogs`, `StillPresetEditorDialog`, `StillReminderDialog`, `MeditationReminder`, `StillPreferences`, `SessionHistoryStore`, `SessionPresetStore`, `DoNotDisturb`, `HealthConnectManager`, `HealthSync`, `WearListenerService`, `GuidedPracticeGraphics`, `EssentialTimerGraphic`, `ZenWheelGraphic`, `HourglassGraphic`, `CandleGraphic`, `FilamentSceneCommon`, `FilamentEssentialScene`, `FilamentZenWheelScene`, `FilamentHourglassScene`, `FilamentCandleScene`, `FilamentKumbhakaVesselScene`.
  - **`:wear`**: `MainActivity`, `WearScreenStateHolder`, `StillTimerService`, `WearHeartRateTracker`, `WearOngoingActivityHelper`, `WearGuidedGraphics`, `WearTimerPage`, `WearSettingsPage`, `WearSettingsComponents`, `WearPreferences`, `PhoneSync`, `StillTileService`, `StillComplicationService`.
- **UI Dichiarativa, Stato `@Immutable` & Motore 3D PBR**: realizzata con **Jetpack Compose Material 3**, data class `@Immutable` per stati/azioni UI e rendering **Google Filament 3D PBR (`1.75.1`)** su smartphone per tutti e 4 gli stili timer e per il **Vaso di Quiete Kumbhaka** (con fallback 2D `Canvas` e loop `withFrameNanos` limitati a ~40 fps che si arrestano automaticamente in pausa, stop o quando coperti da un dialog).
- **Test Unitari**: una suite di unit test JVM distribuita sui tre moduli (`:core`, `:app`, `:wear`) a copertura di catalogo campane, pattern aptici, formattazione tempi, gestione volume indipendente, storico/CSV, preset, promemoria, preferenze, step intervalli e impaginazione Wear OS, calcolo BPM e logica di sincronizzazione.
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

Tutti i file audio `.ogg` integrati nell'app Android/Wear OS e nella **[Web App](https://sanluca.github.io/Still/app/)** (`docs/assets/audio/`) provengono da **[Pixabay](https://pixabay.com/)** e sono distribuiti secondo la **Pixabay Content License** (separata dalla licenza GPLv3 del codice sorgente).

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
**Still** is a **100% offline** (zero `INTERNET` and `ACCESS_NETWORK_STATE` permissions), open-source companion for **Silent Meditation** (Mindfulness and Vipassana), **Guided Breathing**, and the **Five Tibetan Rites** on Android smartphones and Wear OS smartwatches, available on **[Google Play Store](https://play.google.com/store/apps/details?id=com.sanluca.still)** and on **[sanluca.github.io/Still](https://sanluca.github.io/Still/)**. A lightweight, 100% client-side **[offline Web App (PWA)](https://sanluca.github.io/Still/app/)** is also available right in desktop and mobile browsers with zero accounts or mandatory installation. Unlike bloated commercial apps, Still focuses on absolute minimalism, rock-solid background timing, and native, privacy-first integration with **Google Health Connect**.

> 📋 Full release history (Android/Wear OS app and Web App) is available in **[CHANGELOG.md](CHANGELOG.md)**.

---

## Screenshots

### Smartphone (Android)
| Timer | 3D Candle | 3D Hourglass | Settings | Statistics & History |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/assets/screenshots/phone_timer.png" width="155" alt="Smartphone Timer" /> | <img src="docs/assets/screenshots/phone_candle.png" width="155" alt="Smartphone 3D Candle" /> | <img src="docs/assets/screenshots/phone_hourglass.png" width="155" alt="Smartphone 3D Hourglass" /> | <img src="docs/assets/screenshots/phone_settings.png" width="155" alt="Smartphone Settings" /> | <img src="docs/assets/screenshots/phone_stats.png" width="155" alt="Smartphone Statistics" /> |

### Smartwatch (Wear OS)
| Wear OS Timer | Wear OS Active Session | Wear OS Settings |
| :---: | :---: | :---: |
| <img src="docs/assets/screenshots/wear_timer.png" width="150" alt="Wear OS Timer" /> | <img src="docs/assets/screenshots/wear_timer_active.png" width="150" alt="Wear OS Active Session" /> | <img src="docs/assets/screenshots/wear_settings.png" width="150" alt="Wear OS Settings" /> |

---

## How It Works

### 📱 Smartphone App (Android)
- **4 Unified Practices in Settings → Style (Meditation, Breathing, 5 Rites & 5 Rites + Meditation)**: alongside silent meditation, Still includes **Guided Breathing** featuring a **3D PBR Google Filament Kumbhaka Vessel** (smoked glass, continuous accelerometer-tilted luminous liquid that settles mirror-still in *Kumbhaka*, 3D *Anicca* light motes, 2D Canvas fallback, *Coherent 5-5*, *Box 4-4-4-4*, and *Relax 4-7-8* rhythms with rhythmic haptics and optional follow-up silent meditation), the **Five Tibetan Rites** faithful to *The Eye of Revelation* (3–21 odd reps, Rite 1 *Reps* / *Timed* / *Skip*, traditional hands-on-hips rest, and ground-locked fluid **Sumi-e** calligraphy with Bézier curves, uniform ink trail, and smooth stage morphing), and the chained **5 Rites + Meditation** flow, complemented by optional **100% offline device voice guidance (TTS)**. Tap the active practice to smoothly fade labels in and out in Zen mode.
- **4 3D PBR Visual Timer Styles (Essential, Zen Wheel, Hourglass & Candle)**: choose in settings between **Essential** (default), **Zen Wheel** (rippled pond with luminous droplet), **Hourglass** (3D sand physics and 40 independent grains), and **Candle** (brushed-brass chamberstick, subsurface-scattered wax, tilt-reactive volumetric flame, rising sparks, and extinguishing smoke wisp), all rendered in 3D PBR via **Google Filament** at ~40 fps (with 2D Canvas fallback and automatic loop pause when stopped/paused/covered by dialogs). Tap the active timer to hide or show digits.
- **4-Tab Adaptive Settings**: options are neatly grouped into 4 sections (**Bells**, **Ambient**, **Style**, **System**) adapting cleanly from compact phones to tablets.
- **4 Seasonal OLED Themes**: choose between **Spring**, **Summer**, **Autumn**, and **Winter**, calibrated on pure OLED dark backgrounds to minimize eye strain and battery usage.
- **Live Duration Controls**: select **∞ (Unlimited)** for an open-ended session or adjust the timer using `-5m`, `-1m`, `+1m`, and `+5m` buttons both before starting and **live while meditating** (or paused), with the initial planned time displayed underneath the main digits.
- **Preparation Delay**: configure a custom preparation countdown in seconds handled directly inside the Foreground Service before the opening chime sounds.
- **13 Real Tibetan Bells, Customizable Strike Counts & Alert Modes**: 13 real `.ogg` Tibetan bowl and bell recordings (from **Pixabay**, shared via `:core`) played via `MediaPlayer` with natural overlapping chimes (**Tibetan Bowl**, **Pure Bell**, **Tibetan Gong**, **Temple Bowl**, **High Zen Bell**, **Harmonic Bowl**, **Warm Bowl**, **E-Flat Bowl**, **Monk's Gong**, **Bright Strike**, **Deep Bowl**, **Low Bowl**, **Natural Bowl**), stepped volume control (`−`/`+`, 20%–100%, perceptual quadratic curve with an independent audio carrier when phone media volume is low/muted, a hearing-safe headphone cap, and automatic restoration of the phone's original volume after playback), selectable alert mode (*Both*, *Bell*, *Vibrate*), independently configurable **1, 2, or 3** strikes/vibrations at start (default `1`), intermediate intervals (default `1`), and completion (default `3`), and gentle ramped haptic pulses.
- **Ambient Soundscapes (Pixabay Tracks, 136.1 Hz Drone & Custom File)**: choose in settings between *Off*, 6 real gapless `.ogg` environments (*Light Rain*, *Gentle Rain*, *Birds & Rain*, *Ocean*, *River*, *Forest* — from **Pixabay**), the synthesized 136.1 Hz *Drone*, or a **local audio file (`.mp3` / `.ogg`)** picked via Android's *Storage Access Framework*. Ambient audio fades in smoothly after preparation, ducks gently during bell chimes, and fades out gracefully on pause or stop, with stepped volume controls (`−`/`+`, 10%–100%).
- **Intermediate Bell with Dedicated Timbre & Strike Count**: when an interval in minutes (> 0) is active, pick any of the 13 bells specifically for intermediate interval chimes (defaulting to **Pure Bell**) and configure **1, 2, or 3** intermediate strikes/vibrations (default `1`), independently of the main start/end bell.
- **Meditation Presets (`P`)**: manage named setups in **Settings** (*Manage Presets*) supporting every app parameter (including start, intermediate, and end strike/vibration counts, each optional with fallback to global settings, plus *Use current* / *All global* shortcuts) and recall them from the top bar **`P`** button (or pick **None** to use global settings). Starting the session always remains manual via *Start Meditation* or by tapping Candle, Hourglass, Zen Wheel, or Essential.
- **Automatic Do Not Disturb (DND)**: when enabled and authorized in system settings, Still activates Do Not Disturb on start and stores the previous filter in a dedicated backup-excluded preference file (`still_dnd_state`) to safely restore it on pause, stop, or recovery after a forced process kill.
- **Meditation Reminders (Optional & Silent)**: disabled by default and configurable in **Settings** with custom time and frequency (*Every day*, *Selected days*, *Every 2 days*, *Every 3 days*). Delivered through a native Android notification channel that is silent by default (no sound or vibration, customizable in Android system settings), rescheduled locally across reboots or time changes without external servers, automatically skipped if you have already meditated today, and tapping opens Still so you can freely choose how to meditate.
- **Overtime (Extra Minutes)**: when planned time completes, the configured closing chimes/vibrations (**1, 2, or 3**, defaulting to `3`) play. Instead of abruptly stopping, the timer counts extra minutes (Overtime), letting you save either only the planned duration or include the extra time.
- **Keep Screen On, `StateFlow` Foreground Service & Back Protection**: keeps the display awake (`FLAG_KEEP_SCREEN_ON`) and guards against accidental Back gestures (`BackHandler`) while active. `StillTimerService` (`mediaPlayback`) pairs a dynamic `PARTIAL_WAKE_LOCK`, `SystemClock.elapsedRealtime()`, a dedicated monochrome Still notification icon, deferred foreground shutdown after audio fade-out, and a `StateFlow` Single Source of Truth so UI reattaches seamlessly even after Activity recreation.
- **Monthly Calendar, Local History, BPM & CSV Backup**: every completed session is logged in **Local History (`≡`)** with stats, current/best streak, overall heart-rate average, an **interactive monthly calendar** with daily details (including optional watch BPM metrics), and manual **UTF-8 CSV Export / Import** via the system picker (supporting `,` and `;` for Excel/Calc with deterministic deduplication).
- **Smart Health Connect Sync**: syncs completed sessions with deterministic `clientRecordId` deduplication, automatically queues offline/watch writes, and offers one-tap **"Resync history"** in settings.
- **Google Play In-App Updates**: silently checks for Play Store updates on launch (only when idle) using flexible background downloads.

### ⌚ Smartwatch App (Wear OS)
- **All 4 Practices on Wrist & Circular Display UI**: smooth page navigation (`VerticalPager` & `HorizontalPager`) supporting **Meditation**, **Guided Breathing** (*Kumbhaka* Vessel), **Five Tibetan Rites** (Sumi-e silhouettes), and **5 Rites + Meditation**, circular progress / segmented Zen seal ring, `[-]` / `[+]` duration buttons, **rotary crown / bezel** support, Back protection while active, and **persisted last selected duration** (including `∞`).
- **13 Real Tibetan Bells, Intervals & Customizable Strike Counts**: `MediaPlayer` playback of all 13 real `.ogg` bells from the shared `:core` module with tap preview, respect for system volume, and gentle ramped wrist vibration (`triggerHapticGong`: configurable to **1, 2, or 3** strikes/vibrations for start, intermediate intervals, and completion, with multi-pulse fallback on devices without amplitude control).
- **Full On-Wrist Settings**: swipe to configure **Practice** (breathing rhythm, Five Rites reps/Rite 1/pace/rest, keep-screen-on option for interactive guided sessions), **Alert mode** (*Both*, *Bell*, *Vibrate* — automatically hiding bell volume and bell list for an even cleaner menu), **Bell volume** (20%–100%), **Start strikes** (`1` / `2` / `3`), **End strikes** (`1` / `2` / `3`), **Intermediate interval** (`Off`, `1m`–`60m` + **Interval strikes** `1` / `2` / `3`), **Heart rate** toggle (`Off` / `On`), all **13 bell sounds**, **Seasonal theme**, and **Preparation delay**.
- **Silent Heart Rate Sampling (Optional)**: can be toggled on or off anytime directly in watch settings. When enabled and granted (local `BODY_SENSORS` permission), `StillTimerService` performs intermittent background heart-rate sampling during active meditation without ever displaying numbers on the watch; when turned off, the sensor is never registered and sessions sync without BPM. Upon completion, any summary BPM values (start, end, average) are sent to the phone's local history via `Wearable Data Layer` (never written to Health Connect).
- **Ambient Mode & Battery Efficiency**: supports `AmbientModeSupport` (pure black OLED background in Always-On mode with burn-in protection), dynamic `PARTIAL_WAKE_LOCK`, dedicated Still notification icon, and *Ongoing Activity* return chip.
- **Interactive OLED Tile & Watch Face Complication**: ships with a pure-black (`#000000`) Wear OS **Tile** (`StillTileService`) with semantic perimeter segments, glanceable summary of the active practice, and **one-tap practice switching**, alongside a **Watch Face Complication** (`StillComplicationService`, supporting `SHORT_TEXT` and `MONOCHROMATIC_IMAGE`).

---

## 🔒 Google Health Connect Integration & Privacy
- **100% Offline, Zero Network Permissions (`INTERNET` & `ACCESS_NETWORK_STATE`)**: no module declares `INTERNET` or `ACCESS_NETWORK_STATE`; no servers, no accounts, zero ads, zero trackers.
- **Native Mindfulness Records**: completed sessions are written as native `MindfulnessSessionRecord` entries (`MINDFULNESS_SESSION_TYPE_MEDITATION`, `MINDFULNESS_SESSION_TYPE_BREATHING`, or `MINDFULNESS_SESSION_TYPE_MOVEMENT`, `Metadata.activelyRecorded`).
- **Write-Only Health Connect Permission**: Still requests **only** `WRITE_MINDFULNESS` (`android.permission.health.WRITE_MINDFULNESS`) and **never reads** any Health Connect data.
- **Optional Local-Only Watch Heart Rate**: when the local `BODY_SENSORS` permission is granted on Wear OS, heart-rate readings are read strictly from the watch hardware sensor and kept locally in the phone's session history, never sent to Health Connect or external servers.
- Full policy available in [PRIVACY.md](PRIVACY.md).

---

## 🛠️ Technical Architecture & Requirements
- **Versions & Releases**: current releases across [Google Play](https://play.google.com/store/apps/details?id=com.sanluca.still) (Android & Wear OS) and the [Web App (PWA)](https://sanluca.github.io/Still/app/) are tracked in [CHANGELOG.md](CHANGELOG.md).
- **100% Offline, R8 Memory Optimization & Play Store Compatibility**: no `INTERNET` or `ACCESS_NETWORK_STATE` permission in `:core`, `:app`, or `:wear`; `targetSdk 36` (Android 16) on `:app` and `targetSdk 35` on `:wear`, full-mode R8 shrinking relying strictly on official AAR consumer rules (zero `PACKAGE_WIDE` keep rules), native-density bitmap assets (`drawable-xxxhdpi` `432×432 px` and `drawable-nodpi`) preventing runtime upsampling in RAM, Predictive Back (`enableOnBackInvokedCallback="true"`), adaptive runtime orientation (portrait on phones, unlocked on tablets/foldables `sw >= 600dp` and in multi-window with `android.hardware.screen.portrait` `required="false"`), **16 KB** ELF page alignment across native `.so` libraries; selective Auto Backup on `:app` (`still_prefs.xml` included, `still_dnd_state.xml` and `still_volume_guard_state.xml` excluded) and `allowBackup="false"` on `:wear`.
- **Modular Structure (`:core`, `:app`, `:wear`)**:
  - **`:core`** (`com.sanluca.still.core`, `minSdk 26`): shared Android library containing `BellAudioPlayer` (13 `.ogg` bells, `MediaPlayer` overlapping chime playback, localized EN/IT/ES/FR/DE bell names), `HapticUtils` (`triggerHapticGong`, `triggerGuidedHaptic`, `cancelGongVibration`), `StillCoreUtils` (`PracticeMode`, `formatTime`, `ALERT_MODE_*`, and Data Layer constants), `BreathingEngine`, `FiveRitesEngine`, and `PoseModel` (2D Sumi-e kinematics for the Five Tibetan Rites).
  - **`:app`**: `MainActivity`, `StillScreenStateHolder`, `StillTimerService`, `AmbientSoundPlayer`, `AudioPreviewController`, `SystemMediaVolumeGuard`, `StillTtsCoach`, `StillTopBar`, `StillTimerCenterStage`, `StillBottomControls`, `StillBellDropdown`, `StillAdaptiveDialog`, `StillSettingsDialog`, `GuidedPracticeOptionsDialog`, `StillStatsDialog`, `StillInfoDialogs`, `StillPresetListDialogs`, `StillPresetEditorDialog`, `StillReminderDialog`, `MeditationReminder`, `StillPreferences`, `SessionHistoryStore`, `SessionPresetStore`, `DoNotDisturb`, `HealthConnectManager`, `HealthSync`, `WearListenerService`, `GuidedPracticeGraphics`, `EssentialTimerGraphic`, `ZenWheelGraphic`, `HourglassGraphic`, `CandleGraphic`, `FilamentSceneCommon`, `FilamentEssentialScene`, `FilamentZenWheelScene`, `FilamentHourglassScene`, `FilamentCandleScene`, `FilamentKumbhakaVesselScene`.
  - **`:wear`**: `MainActivity`, `WearScreenStateHolder`, `StillTimerService`, `WearHeartRateTracker`, `WearOngoingActivityHelper`, `WearGuidedGraphics`, `WearTimerPage`, `WearSettingsPage`, `WearSettingsComponents`, `WearPreferences`, `PhoneSync`, `StillTileService`, `StillComplicationService`.
- **UI, `@Immutable` State & 3D PBR Engine**: Jetpack Compose Material 3, `@Immutable` UI state/action models, and **Google Filament 3D PBR (`1.75.1`)** across all 4 smartphone timer styles and the **Kumbhaka Vessel** (with 2D `Canvas` fallbacks and ~40 fps `withFrameNanos` loops that halt completely when paused, stopped, or obscured by dialogs).
- **Unit Tests**: a JVM unit test suite across `:core`, `:app`, and `:wear` covering bell catalog mapping, haptic fallback timings, time formatting, independent media volume guard, history/CSV import-export, presets, reminders, preferences, Wear OS interval steps and settings pagination, heart-rate summary stats, and sync logic.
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

All built-in `.ogg` audio files bundled in the Android/Wear OS app and in the **[Web App](https://sanluca.github.io/Still/app/)** (`docs/assets/audio/`) are sourced from **[Pixabay](https://pixabay.com/)** and licensed under the **Pixabay Content License** (separate from the GPLv3 source code license).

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
