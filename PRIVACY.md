# Privacy Policy — Still (Informativa sulla Privacy)

[🇮🇹 Versione Italiana](#-versione-italiana) | [🇬🇧 English Version](#-english-version) | [🌐 Website (EN)](https://sanluca.github.io/Still/) | [🌐 Sito (IT)](https://sanluca.github.io/Still/it/) | [🌐 Web App](https://sanluca.github.io/Still/app/) | [📖 README](README.md) | [📋 Changelog](CHANGELOG.md)

*Ultimo aggiornamento / Last updated: 22 Dicembre 2026 / December 22, 2026*

---

## 🇮🇹 Versione Italiana

Questa informativa sulla privacy descrive come l'applicazione **Still** (per smartphone Android, smartwatch Wear OS e la Web App offline) gestisce i dati dell'utente, con particolare riferimento ai dati relativi al benessere, all'integrazione con **Google Salute (Health Connect)**, al sensore opzionale del battito cardiaco su Wear OS, ai file audio locali opzionali e all'archiviazione locale nel browser.

### 1. Filosofia e Trasparenza
**Still** è un'applicazione open source per la meditazione progettata nel pieno rispetto della privacy dell'utente:
- **100% Offline (nessun permesso `INTERNET` né `ACCESS_NETWORK_STATE`)**: nessuno dei moduli dell'applicazione dichiara permessi di accesso o lettura dello stato della rete; tutti i suoni `.ogg` e i materiali grafici 3D PBR (Google Filament) sono interamente inclusi in locale nel pacchetto dell'app.
- **Nessun account esterno richiesto**: non è richiesta alcuna registrazione o creazione di profilo.
- **Nessun server proprietario**: Still non possiede server proprietari e non trasmette alcun dato a server di terze parti o servizi analytics.
- **Nessuna pubblicità o tracker**: l'app non contiene annunci pubblicitari, librerie di profilazione o strumenti di tracciamento o analytics di terze parti.

### 2. Dati di Google Salute (Health Connect) e Sensore Battito Cardiaco (Wear OS)

#### Google Salute (Health Connect — Smartphone)
Still si integra con Google Salute (Health Connect) per permettere agli utenti di registrare le proprie sessioni di meditazione.
- **Permessi richiesti**: Still richiede esclusivamente il permesso di **scrittura** per le sessioni di mindfulness (`WRITE_MINDFULNESS` / `MindfulnessSessionRecord`).
- **Nessuna lettura da Health Connect**: Still **non legge**, non accede e non monitora alcun dato personale o sanitario presente nel tuo account Google Salute (come frequenza cardiaca, sonno, calorie, passi, ecc.).
- **Scopo dell'utilizzo**: L'accesso in scrittura viene utilizzato unicamente per salvare data, orario di inizio, orario di fine, durata e tipologia di pratica Mindfulness completata (meditazione silenziosa, respirazione guidata o movimento consapevole dei 5 Riti), al solo fine di mantenere aggiornato il registro del benessere dell'utente.
- **Condivisione**: I dati inviati a Health Connect rimangono gestiti direttamente da Google e dalle policy di sicurezza del sistema operativo Android. Still non vende, non condivide e non trasferisce tali dati a terzi.

#### Sensore Battito Cardiaco Opzionale (`BODY_SENSORS` — Wear OS)
L'app per smartwatch Wear OS dichiara esclusivamente il permesso locale opzionale `android.permission.BODY_SENSORS` per accedere al sensore hardware dell'orologio (nessun permesso né accesso ai record `HeartRate` di Google Salute / Health Connect):
- **Raccolta opzionale e locale**: solo se abilitata nelle impostazioni dell'orologio (*Rileva battito: On*) ed espressamente autorizzata dall'utente, l'orologio legge in modo intermittente e locale il sensore del battito cardiaco (`Sensor.TYPE_HEART_RATE`) esclusivamente durante una sessione di meditazione attiva (dopo l'eventuale preparazione) per calcolare i valori sintetici della sessione (iniziale, finale e medio in BPM).
- **Nessuna visualizzazione invasiva e nessuna condivisione**: i valori BPM non vengono mostrati sullo schermo dell'orologio durante la pratica, **non vengono inviati a Google Salute (Health Connect)** e **non vengono mai trasmessi a server esterni**. Vengono conservati unicamente nello storico locale della sessione sullo smartphone abbinato.
- **Utilizzo facoltativo**: l'utente può disattivare il rilevamento in qualsiasi momento dalle impostazioni dell'orologio (*Rileva battito: Off*) oppure rifiutare/revocare il permesso di sistema; in tal caso il sensore non viene attivato e tutte le funzioni di meditazione su Wear OS continuano a funzionare regolarmente senza alcuna limitazione.

### 3. Dati Memorizzati sul Dispositivo, File Locali e Backup
- **Preferenze, Impostazioni, Preset, Pratiche Guidate e Promemoria**: le preferenze dell'app su smartphone e smartwatch (es. pratica scelta tra Meditazione, Respirazione, 5 Riti o 5 Riti + Meditazione, ritmo di respirazione, opzioni dei 5 Riti, sintesi vocale locale TTS offline, durata del timer, stile visivo, timbro e volume delle campane, numero di rintocchi/vibrazioni di inizio, intermedi e fine, sottofondo sonoro e relativo volume, intervallo campane, attivazione automatica Non Disturbare su smartphone, tema colori), gli eventuali **preset di meditazione** salvati su smartphone (nome e parametri configurati) e la configurazione opzionale dei **promemoria di meditazione** (stato attivo/disattivo, orario, frequenza e giorni scelti) vengono salvati esclusivamente in locale nella memoria privata del dispositivo tramite `SharedPreferences`. L'eventuale guida vocale utilizza esclusivamente il motore **Android Text-to-Speech locale sul dispositivo** senza alcun accesso a Internet né nuovi permessi.
- **Promemoria di Meditazione Locali (Opzionale — Smartphone)**: disabilitati di default. Se abilitati dall'utente, Still pianifica notifiche esclusivamente locali sul dispositivo tramite `AlarmManager` e il permesso di sistema `RECEIVE_BOOT_COMPLETED` (usato solo per riprogrammare il promemoria locale dopo un riavvio del dispositivo o cambio di orario/fuso orario) e `POST_NOTIFICATIONS` per mostrare la notifica silenziosa. Prima di inviare il promemoria, Still verifica localmente sullo storico del dispositivo se l'utente ha già meditato oggi. Non vengono usati server push, Firebase Cloud Messaging o servizi di rete esterni.
- **File Audio Personali (Opzionale — Smartphone)**: se l'utente sceglie una propria traccia di sottofondo (`.mp3` o `.ogg`) nelle impostazioni globali o in un preset tramite il selettore file di sistema di Android (*Storage Access Framework* / `OpenDocument`), Still salva localmente solo l'URI persistente e il nome del file per riprodurlo in locale sul dispositivo. Still non accede ad altri file del telefono e non carica né condivide mai i file audio selezionati.
- **Storico Locale**: l'elenco delle sessioni completate (inclusi gli eventuali dati BPM rilevati dall'orologio) viene conservato esclusivamente in locale sul dispositivo. L'utente può eliminare in qualsiasi momento le singole sessioni dallo storico interno dell'app.
- **Esportazione e Importazione Manuale (Backup CSV)**: dallo storico dello smartphone l'utente può esportare o reimportare manualmente l'intero storico delle sessioni in un file **CSV UTF-8** utilizzando il selettore file di sistema di Android (*Storage Access Framework*). Il file esportato contiene le sessioni registrate (inclusi gli eventuali valori BPM associati) e viene salvato esclusivamente nella posizione scelta dall'utente; in fase di importazione i duplicati vengono filtrati automaticamente.
- **Stato Temporaneo Locale (Non Disturbare e Ripristino Volume — Smartphone)**: durante una sessione attiva o un'anteprima audio su smartphone, Still salva temporaneamente in file locali dedicati lo stato precedente della modalità Non Disturbare (`still_dnd_state.xml`, se la funzione è abilitata dall'utente) e il precedente livello del volume multimediale con il tipo generico di uscita audio (`still_volume_guard_state.xml`: altoparlante, cavo o cuffie Bluetooth, qualora il volume di sistema fosse basso o azzerato) al solo scopo di applicare il limite protettivo per l'udito in cuffia e ripristinare automaticamente le impostazioni originarie del telefono al termine della riproduzione o dopo un'eventuale chiusura imprevista. Still non richiede alcun permesso Bluetooth (`BLUETOOTH` / `BLUETOOTH_CONNECT`) e non legge né memorizza mai nomi, indirizzi MAC o identificativi dei dispositivi audio collegati.
- **Backup di Sistema Android**:
  - Su **smartphone (`:app`)**, se l'utente ha abilitato il backup del dispositivo nelle impostazioni di Android, solo `still_prefs.xml` (impostazioni, preset, promemoria e storico locale) viene incluso nel servizio di backup cifrato di Google (Google Drive o trasferimento verso un nuovo dispositivo), mentre gli stati tecnici temporanei del dispositivo (`still_dnd_state.xml` e `still_volume_guard_state.xml`) rimangono esclusi.
  - Su **smartwatch (`:wear`)**, il backup di sistema è disabilitato (`allowBackup="false"`).

### 4. Comunicazione Locale di Sistema: Smartwatch (Wear OS) e Aggiornamenti Play Store
- **Smartphone e Smartwatch (Wear OS)**: la comunicazione tra l'app per smartwatch (Wear OS) e l'app per smartphone avviene esclusivamente in modo locale e sicuro tramite i servizi ufficiali di Google (`Google Play Services Wearable Data Layer`), via Bluetooth o rete locale sicura. Il canale viene utilizzato **unicamente per trasferire le sessioni completate dall'orologio allo smartphone** (durata, timestamp di inizio/fine, tipo di pratica mindfulness ed eventuali valori BPM opzionali rilevati durante la sessione) ai fini dell'archiviazione nello storico locale e dell'invio della sola sessione mindfulness a Health Connect. Non viene effettuata alcuna sincronizzazione automatica delle impostazioni tra i due dispositivi.
- **Verifica Aggiornamenti In-App (Google Play)**: su smartphone con Google Play Store installato, Still utilizza esclusivamente l'API locale di sistema `Google Play In-App Updates` (IPC locale verso l'app Google Play Store, senza alcun permesso di rete nell'app Still) per verificare all'avvio se è disponibile una versione aggiornata dell'app, senza trasmettere dati personali o di meditazione.

### 5. Web App (`https://sanluca.github.io/Still/app/`)
La versione web di Still è un'applicazione statica client-side (PWA) che gira interamente nel browser:
- **Nessun server proprietario e nessun cookie**: Still Web non utilizza account, server proprietari, cookie né strumenti di analytics o tracciamento. Le pagine sono ospitate come sito statico su **GitHub Pages**; come ogni servizio di hosting web, GitHub può registrare tecnicamente i log di accesso HTTP secondo la propria informativa sulla privacy.
- **`localStorage` solo sul dispositivo**: preferenze (lingua, tema stagionale OLED, durata, campana principale e intermedia, rintocchi e sottofondo) e storico locale delle sessioni vengono salvati unicamente nel `localStorage` del tuo browser e non lasciano mai il dispositivo. Puoi eliminare le singole sessioni dallo storico o cancellare i dati del sito dalle impostazioni del browser in qualsiasi momento; l'esportazione e l'importazione CSV operano esclusivamente su file locali scelti da te nel browser.
- **Cache offline tramite Service Worker**: un Service Worker memorizza localmente nella cache del browser i file dell'interfaccia e i file audio per consentire l'uso offline; non raccoglie né trasmette alcun dato personale.
- **Nessun accesso a dati sanitari**: la Web App non accede a Health Connect né a sensori biometrici; durante la sessione attiva utilizza esclusivamente la *Screen Wake Lock API* del browser per evitare lo spegnimento dello schermo.

### 6. Controllo dell'Utente e Cancellazione dei Dati
- L'utente ha il pieno controllo sui permessi di Health Connect, che possono essere revocati in qualsiasi momento tramite le *Impostazioni di Sistema Android > Sicurezza e Privacy > Connessione Salute*.
- I promemoria di meditazione su smartphone possono essere disattivati in qualsiasi momento dalle impostazioni di Still oppure silenziati/gestiti tramite le *Impostazioni di Sistema Android > App > Still > Notifiche*.
- Il rilevamento del battito cardiaco su Wear OS può essere attivato o disattivato in qualsiasi momento dalle *Impostazioni dell'app sull'orologio (Rileva battito: Off / On)*, e il relativo permesso locale (`BODY_SENSORS`) può essere concesso o revocato dalle *Impostazioni dell'orologio > App > Autorizzazioni*.
- Le sessioni registrate su Health Connect possono essere visualizzate o eliminate direttamente dall'app di sistema Health Connect / Google Salute.
- La disinstallazione dell'applicazione Still comporta la cancellazione automatica di tutti i dati memorizzati localmente sul dispositivo (a meno che non vengano successivamente ripristinati tramite il backup di sistema Google Android o tramite un file CSV esportato manualmente dall'utente). Per la Web App è sufficiente cancellare i dati del sito dalle impostazioni del browser.

### 7. Contatti
Per domande relative alla privacy o al codice sorgente dell'applicazione, è possibile aprire una segnalazione (issue) direttamente sul repository GitHub del progetto:
[https://github.com/sanluca/still](https://github.com/sanluca/still)

---

## 🇬🇧 English Version

This Privacy Policy describes how the **Still** application (for Android smartphones, Wear OS smartwatches, and the offline Web App) handles user data, particularly concerning wellness data, integration with **Google Health Connect**, the optional Wear OS heart rate sensor, optional local audio files, and local browser storage.

### 1. Core Principles
**Still** is an open-source meditation timer built with privacy as a foundational principle:
- **100% Offline (No `INTERNET` or `ACCESS_NETWORK_STATE` Permission)**: None of the application modules declares Internet access or network-state permissions; all `.ogg` audio recordings and 3D PBR visual materials (Google Filament) are bundled 100% offline inside the app package.
- **No Account Required**: No account creation, login, or personal profile is needed.
- **No Proprietary Servers**: Still does not operate remote servers and never transmits user data to any external backend or third-party analytics service.
- **Zero Ads & Trackers**: The application contains no advertisements, analytics SDKs, tracking libraries, or profiling services.

### 2. Google Health Connect Data & Optional Heart Rate Sensor (Wear OS)

#### Google Health Connect (Smartphone)
Still integrates with Google Health Connect solely to allow users to sync their meditation sessions.
- **Permissions Requested**: Still exclusively requests **write-only** permission for mindfulness sessions (`WRITE_MINDFULNESS` / `MindfulnessSessionRecord`).
- **No Read Access to Health Connect**: Still **never reads**, accesses, or inspects any personal or health records stored in Google Health Connect (such as heart rate, sleep data, calories, step counts, etc.).
- **Data Usage Purpose**: Write permission is used exclusively to record the start time, end time, duration, and mindfulness practice type (silent meditation, guided breathing, or Five Tibetan Rites mindful movement) of completed sessions in Health Connect.
- **Data Sharing**: Data written to Health Connect is managed by Google according to Android's privacy framework. Still does not sell, share, or disclose health data to any third party.

#### Optional Heart Rate Sensor (`BODY_SENSORS` — Wear OS)
The Wear OS smartwatch app declares exclusively the optional local `android.permission.BODY_SENSORS` permission to access the watch hardware sensor (no permission and no access to `HeartRate` records in Google Health Connect):
- **Optional Local-Only Sampling**: Only when enabled in watch settings (*Heart rate: On*) and explicitly granted by the user, the watch performs lightweight, intermittent local readings from the heart rate sensor (`Sensor.TYPE_HEART_RATE`) strictly during an active meditation session (after preparation) to compute session summary metrics (start, end, and average BPM).
- **Silent & Never Shared Externally**: BPM figures are never displayed on the watch screen during meditation, **are never written to Google Health Connect**, and **are never sent to external servers**. They are saved strictly within the local session history on the paired smartphone.
- **Fully Optional**: Users can switch heart rate tracking off anytime in watch settings (*Heart rate: Off*) or deny/revoke the system permission; when off, the sensor is never activated and all meditation features on Wear OS continue working normally without restriction.

### 3. Local Data Storage, User Files & Backups
- **Settings, Preferences, Guided Practices, Presets & Reminders**: User configurations on phone and watch (such as selected practice among Meditation, Breathing, 5 Rites, or 5 Rites + Meditation, breathing rhythm, Five Rites options, local offline TTS toggle, timer duration, visual style, bell sound and volume, start/intermediate/end strike and vibration counts, ambient soundscape and volume, interval chime settings, Auto Do Not Disturb on smartphone, and color theme), any **meditation presets** saved on smartphone (preset name and configured parameters), and optional **meditation reminder** preferences (enabled state, time, frequency, and selected days) are stored strictly locally in Android's private `SharedPreferences`. Optional voice guidance uses strictly Android's on-device **Text-to-Speech** engine with zero Internet access and no additional permissions.
- **Local Meditation Reminders (Optional — Smartphone)**: Disabled by default. When enabled by the user, Still schedules strictly on-device local notifications via Android `AlarmManager`, using `RECEIVE_BOOT_COMPLETED` solely to restore the local schedule after a reboot or time/timezone change and `POST_NOTIFICATIONS` to display the silent reminder. Before posting a reminder, Still checks only the on-device session history to skip the alert if the user has already meditated today. No push servers, Firebase Cloud Messaging, or external network services are used.
- **Custom Local Audio Files (Optional — Smartphone)**: If the user selects a personal background track (`.mp3` or `.ogg`) in global settings or in a preset via Android's system file picker (*Storage Access Framework* / `OpenDocument`), Still stores only the persistable file URI and display name locally to play the file on-device. Still cannot access any other files on the device and never uploads or shares selected audio files.
- **Session History**: Meditation logs (including any optional BPM values recorded from the watch) are saved solely on the local device. Users can manually delete any session record from the history screen at any time.
- **Manual CSV Backup (Export / Import)**: From the smartphone history screen, users can manually export or import their complete session history in **UTF-8 CSV** format via Android's system file picker (*Storage Access Framework*). Exported CSV files include any BPM data saved in local history and are written only to the location chosen by the user; duplicate sessions are automatically skipped on import.
- **Temporary Local Device State (Do Not Disturb & Volume Restore — Smartphone)**: During an active session or audio preview on smartphones, Still temporarily stores in dedicated local files the previous Do Not Disturb filter (`still_dnd_state.xml`, when enabled by the user) and the device's previous media stream volume together with a generic audio route category (`still_volume_guard_state.xml`: speaker, wired, or Bluetooth headset, when phone media volume was low or muted) solely to apply a hearing-safe headphone volume cap and automatically restore the phone's original settings after playback or upon recovery from an unexpected process termination. Still requests no Bluetooth permissions (`BLUETOOTH` / `BLUETOOTH_CONNECT`) and never reads or stores names, MAC addresses, or identifiers of connected audio devices.
- **Android System Backup**:
  - On **smartphones (`:app`)**, if the user has enabled device backup in Android settings, only `still_prefs.xml` (preferences, presets, reminders, and local session history) is included in Google's encrypted system backup service (Google Drive or device-to-device transfer), while temporary device runtime state files (`still_dnd_state.xml` and `still_volume_guard_state.xml`) are excluded.
  - On **smartwatches (`:wear`)**, system backup is disabled (`allowBackup="false"`).

### 4. Local System Communication: Wear OS Sync & Google Play In-App Updates
- **Watch and Phone Communication (Wear OS)**: Communication between the Wear OS watch and paired Android phone takes place locally and securely via official Google Play Services (`Wearable Data Layer`) over Bluetooth or local Wi-Fi. This channel is strictly limited to **transferring completed sessions from the watch to the phone** (duration, start/end timestamps, mindfulness practice type, and any optional BPM metrics recorded during the session) for local history logging and writing the mindfulness session to Health Connect. No automatic synchronization of app settings occurs between devices.
- **Google Play In-App Updates**: On smartphones with Google Play Store installed, Still uses solely the official local system IPC (`Google Play In-App Updates`, requiring no network permissions in Still) on idle startup to check whether a newer app version is available, without transmitting any personal or meditation data.

### 5. Web App (`https://sanluca.github.io/Still/app/`)
The web version of Still is a static, client-side Progressive Web App (PWA) running entirely inside your browser:
- **No Proprietary Servers & Zero Cookies**: Still Web uses no accounts, no proprietary backend, no cookies, and no analytics or tracking tools. Pages are hosted as static files on **GitHub Pages**; as with any static web host, GitHub may process standard HTTP access logs in accordance with GitHub's own privacy statement.
- **Device-Only `localStorage`**: Preferences (language, seasonal OLED theme, duration, main and intermediate bell sounds, strike counts, and ambient soundscape) and local session history are stored strictly in your browser's `localStorage` and are never transmitted off your device. You can delete individual entries from the history list or clear site data in your browser settings at any time; CSV export and import operate strictly on local files chosen by you in your browser.
- **Offline Cache via Service Worker**: A Service Worker caches interface assets and audio files locally in your browser so the Web App works offline; it never collects or sends personal data.
- **No Health Data Access**: The Web App does not access Health Connect or biometric sensors; during an active session it uses only the browser's *Screen Wake Lock API* to keep the screen awake.

### 6. User Rights and Data Deletion
- Users can revoke Health Connect permissions at any time via Android *Settings > Security & Privacy > Health Connect*.
- Smartphone meditation reminders can be disabled at any time in Still settings or muted/managed via Android *Settings > Apps > Still > Notifications*.
- Wear OS heart rate tracking can be switched on or off anytime directly in watch app settings (*Heart rate: Off / On*), and the corresponding local system permission (`BODY_SENSORS`) can be granted or revoked via watch *Settings > Apps > Permissions*.
- Sessions saved to Health Connect can be viewed or deleted at any time through the Android Health Connect system interface.
- Uninstalling the application deletes all locally stored preferences and history from the device (unless subsequently restored via Android's Google system backup or a user-exported CSV backup file). For the Web App, simply clear site data in your browser settings.

### 7. Contact
For any inquiries regarding this policy or the application source code, please open an issue on the project GitHub repository:
[https://github.com/sanluca/still](https://github.com/sanluca/still)
