"use strict";

(function () {
  const PREFS_KEY = "still_web_prefs_v1";
  const HISTORY_KEY = "still_web_history_v1";
  const STRIKE_INTERVAL_MS = 2300;
  const RING_RADIUS = 116;
  const RING_CIRCUMFERENCE = 2 * Math.PI * RING_RADIUS;
  const MIN_TIMED_SEC = 60;
  const MAX_TIMED_SEC = 240 * 60;

  const THEME_META_COLORS = {
    autumn: "#0b1711",
    spring: "#091712",
    summer: "#072436",
    winter: "#071624"
  };

  const BELLS = [
    { id: "classic_bowl", file: "../assets/audio/bell_classic_bowl.ogg", freq: 432, en: "Tibetan Bowl (432 Hz)", it: "Ciotola tibetana (432 Hz)" },
    { id: "pure_bell", file: "../assets/audio/bell_pure_bell.ogg", freq: 880, en: "Pure Bell", it: "Campanella pura" },
    { id: "tibetan_gong", file: "../assets/audio/bell_tibetan_gong.ogg", freq: 216, en: "Tibetan Gong", it: "Gong tibetano" },
    { id: "temple_bowl", file: "../assets/audio/bell_temple_bowl.ogg", freq: 528, en: "Temple Bowl (528 Hz)", it: "Campana del tempio (528 Hz)" },
    { id: "high_zen", file: "../assets/audio/bell_high_zen.ogg", freq: 880, en: "High Zen Bell", it: "Campana Zen acuta" },
    { id: "harmonic_bowl", file: "../assets/audio/bell_harmonic_bowl.ogg", freq: 392, en: "Harmonic Bowl", it: "Campana armonica" },
    { id: "warm_bowl", file: "../assets/audio/bell_warm_bowl.ogg", freq: 256, en: "Warm Bowl", it: "Ciotola calda" },
    { id: "eflat_bowl", file: "../assets/audio/bell_eflat_bowl.ogg", freq: 311.13, en: "E-Flat Bowl", it: "Ciotola in Mi♭" },
    { id: "monk_gong", file: "../assets/audio/bell_monk_gong.ogg", freq: 196, en: "Monk's Gong", it: "Gong del monaco" },
    { id: "bright_strike", file: "../assets/audio/bell_bright_strike.ogg", freq: 740, en: "Bright Strike", it: "Tocco chiaro" },
    { id: "deep_bowl", file: "../assets/audio/bell_deep_bowl.ogg", freq: 174, en: "Deep Bowl", it: "Campana profonda" },
    { id: "low_bowl", file: "../assets/audio/bell_low_bowl.ogg", freq: 146.83, en: "Low Bowl", it: "Ciotola grave" },
    { id: "natural_bowl", file: "../assets/audio/bell_natural_bowl.ogg", freq: 293.66, en: "Natural Bowl", it: "Ciotola naturale" }
  ];

  const AMBIENT_FILES = {
    light_rain: "../assets/audio/ambient_light_rain.ogg",
    ocean: "../assets/audio/ambient_ocean.ogg",
    river: "../assets/audio/ambient_river.ogg"
  };

  const I18N = {
    en: {
      page_title: "Still Web — Offline Meditation Timer",
      skip_to_main: "Skip to timer",
      back_to_site: "← Overview",
      wake_active: "Screen awake",
      status_timer: "Meditation Timer",
      status_preparing: "Prepare to meditate…",
      status_overtime: "Extra Meditation Time",
      status_no_limit: "Unlimited Mode",
      text_prepare: "Prepare",
      text_extra: "Extra",
      initial_format: "Initial {initial}",
      initial_adjusted_format: "Initial {initial} → {current}",
      btn_start: "Start Meditation",
      btn_pause: "Pause",
      btn_resume: "Resume",
      btn_reset: "Reset",
      btn_save_and_reset: "Save & Reset",
      btn_save_with_extra: "Save with Extra (+{min}m)",
      btn_save_planned: "Save Planned Only",
      impermanence_quote: "“Remember: everything is impermanent.”",
      settings_title: "Bells & Soundscape",
      offline_local_badge: "100% Local",
      offline_synth_badge: "100% Local · Web Audio",
      bell_label: "Start / end bell",
      interval_bell_label: "Intermediate bell sound",
      btn_preview: "Preview",
      bell_volume_label: "Bell volume",
      prep_label: "Preparation",
      opt_off: "Off",
      interval_label: "Intermediate interval",
      strikes_start_label: "Start strikes",
      strikes_interval_label: "Interval strikes",
      strikes_end_label: "End strikes",
      ambient_label: "Ambient soundscape",
      btn_test_ambient: "Test",
      btn_stop_test: "Stop",
      ambient_off: "Off",
      ambient_light_rain: "Light Rain",
      ambient_ocean: "Ocean Waves",
      ambient_river: "River Stream",
      ambient_drone: "136.1 Hz Om Drone",
      ambient_volume_label: "Ambient volume",
      history_title: "Local History",
      btn_import_csv: "Import CSV",
      btn_export_csv: "Export CSV",
      import_success: "Imported {added} sessions ({skipped} duplicates skipped)",
      import_none: "No new sessions imported ({skipped} duplicates skipped)",
      import_error: "Invalid CSV file or unable to import",
      stat_sessions_label: "Sessions",
      stat_minutes_label: "Minutes",
      stat_streak_label: "Streak",
      streak_unit: "d",
      history_empty: "No sessions saved in this browser yet.",
      native_note_body: "This Web App keeps your screen awake while active and stores data only in your browser. For screen-off background meditation, 3D Google Filament timers (Candle & Hourglass), standalone Wear OS smartwatch sync, and Google Health Connect logging, get the native Android app.",
      native_note_cta: "Get Still on Google Play →",
      footer_privacy: "Zero servers · Zero cookies · Data stored locally in your browser · Audio from Pixabay",
      footer_play_link: "Google Play",
      footer_readme_link: "README",
      footer_policy_link: "Privacy Policy",
      footer_changelog_link: "Changelog",
      theme_spring: "Spring",
      theme_summer: "Summer",
      theme_autumn: "Autumn",
      theme_winter: "Winter",
      delete_entry_label: "Delete session",
      min_unit: "min"
    },
    it: {
      page_title: "Still Web — Timer di Meditazione Offline",
      skip_to_main: "Vai al timer",
      back_to_site: "← Panoramica",
      wake_active: "Schermo attivo",
      status_timer: "Timer di Meditazione",
      status_preparing: "Preparati a meditare…",
      status_overtime: "Tempo Extra di Meditazione",
      status_no_limit: "Modalità Senza Limiti",
      text_prepare: "Preparati",
      text_extra: "Extra",
      initial_format: "Iniziale {initial}",
      initial_adjusted_format: "Iniziale {initial} → {current}",
      btn_start: "Inizia Meditazione",
      btn_pause: "Pausa",
      btn_resume: "Riprendi",
      btn_reset: "Resetta",
      btn_save_and_reset: "Salva e Resetta",
      btn_save_with_extra: "Salva con Extra (+{min}m)",
      btn_save_planned: "Salva solo Previsto",
      impermanence_quote: "“Ricordati: tutto è impermanente.”",
      settings_title: "Campane e Sottofondi",
      offline_local_badge: "100% Locale",
      offline_synth_badge: "100% Locale · Web Audio",
      bell_label: "Campana inizio / fine",
      interval_bell_label: "Campana intermedia",
      btn_preview: "Ascolta",
      bell_volume_label: "Volume campana",
      prep_label: "Preparazione",
      opt_off: "Off",
      interval_label: "Intervallo intermedio",
      strikes_start_label: "Rintocchi inizio",
      strikes_interval_label: "Rintocchi intermedi",
      strikes_end_label: "Rintocchi fine",
      ambient_label: "Suono ambientale",
      btn_test_ambient: "Prova",
      btn_stop_test: "Ferma",
      ambient_off: "Off",
      ambient_light_rain: "Pioggia leggera",
      ambient_ocean: "Onde",
      ambient_river: "Fiume",
      ambient_drone: "Bordone Om 136.1 Hz",
      ambient_volume_label: "Volume sottofondo",
      history_title: "Storico Locale",
      btn_import_csv: "Importa CSV",
      btn_export_csv: "Esporta CSV",
      import_success: "Importate {added} sessioni ({skipped} duplicati ignorati)",
      import_none: "Nessuna nuova sessione importata ({skipped} duplicati ignorati)",
      import_error: "File CSV non valido o impossibile da importare",
      stat_sessions_label: "Sessioni",
      stat_minutes_label: "Minuti",
      stat_streak_label: "Striscia",
      streak_unit: "g",
      history_empty: "Nessuna sessione salvata in questo browser.",
      native_note_body: "Questa Web App mantiene lo schermo acceso durante la pratica e salva i dati solo nel browser. Per meditare a schermo spento in background, con i timer 3D Google Filament (Candela e Clessidra), la sincronizzazione smartwatch Wear OS e Google Health Connect, scarica l'app Android nativa.",
      native_note_cta: "Scarica Still su Google Play →",
      footer_privacy: "Zero server · Zero cookie · Dati salvati solo nel tuo browser · Audio da Pixabay",
      footer_play_link: "Google Play",
      footer_readme_link: "README",
      footer_policy_link: "Informativa Privacy",
      footer_changelog_link: "Changelog",
      theme_spring: "Primavera",
      theme_summer: "Estate",
      theme_autumn: "Autunno",
      theme_winter: "Inverno",
      delete_entry_label: "Elimina sessione",
      min_unit: "min"
    }
  };

  function detectInitialLanguage() {
    const navLang = (navigator.language || "en").toLowerCase();
    return navLang.startsWith("it") ? "it" : "en";
  }

  function clampInt(val, min, max, fallback) {
    const parsed = Number.parseInt(String(val), 10);
    if (Number.isNaN(parsed)) {
      return fallback;
    }
    return Math.min(max, Math.max(min, parsed));
  }

  function loadPrefs() {
    const defaults = {
      lang: detectInitialLanguage(),
      theme: "autumn",
      selectedTimeSec: 600,
      lastTimedSec: 600,
      prepSec: 10,
      intervalMin: 0,
      startStrikes: 1,
      intervalStrikes: 1,
      endStrikes: 3,
      bellId: "classic_bowl",
      intervalBellId: "pure_bell",
      bellVolume: 80,
      ambientId: "off",
      ambientVolume: 45
    };
    try {
      const raw = localStorage.getItem(PREFS_KEY);
      if (!raw) {
        return defaults;
      }
      const parsed = JSON.parse(raw);
      let selectedTimeSec = defaults.selectedTimeSec;
      if (parsed.selectedTimeSec === -1) {
        selectedTimeSec = -1;
      } else if (typeof parsed.selectedTimeSec === "number") {
        selectedTimeSec = clampInt(parsed.selectedTimeSec, MIN_TIMED_SEC, MAX_TIMED_SEC, defaults.selectedTimeSec);
      } else if (typeof parsed.durationMin === "number") {
        selectedTimeSec = clampInt(parsed.durationMin * 60, MIN_TIMED_SEC, MAX_TIMED_SEC, defaults.selectedTimeSec);
      }

      const lastTimedSec = clampInt(
        parsed.lastTimedSec ?? (selectedTimeSec > 0 ? selectedTimeSec : defaults.lastTimedSec),
        MIN_TIMED_SEC,
        MAX_TIMED_SEC,
        defaults.lastTimedSec
      );

      return {
        lang: parsed.lang === "it" ? "it" : (parsed.lang === "en" ? "en" : defaults.lang),
        theme: THEME_META_COLORS[parsed.theme] ? parsed.theme : defaults.theme,
        selectedTimeSec,
        lastTimedSec,
        prepSec: [0, 5, 10, 15, 30].includes(Number(parsed.prepSec)) ? Number(parsed.prepSec) : defaults.prepSec,
        intervalMin: [0, 5, 10, 15, 20, 30].includes(Number(parsed.intervalMin)) ? Number(parsed.intervalMin) : defaults.intervalMin,
        startStrikes: clampInt(parsed.startStrikes, 1, 3, defaults.startStrikes),
        intervalStrikes: clampInt(parsed.intervalStrikes, 1, 3, defaults.intervalStrikes),
        endStrikes: clampInt(parsed.endStrikes, 1, 3, defaults.endStrikes),
        bellId: BELLS.some((b) => b.id === parsed.bellId) ? parsed.bellId : defaults.bellId,
        intervalBellId: BELLS.some((b) => b.id === parsed.intervalBellId) ? parsed.intervalBellId : defaults.intervalBellId,
        bellVolume: clampInt(parsed.bellVolume, 20, 100, defaults.bellVolume),
        ambientId: ["off", "light_rain", "ocean", "river", "drone_om"].includes(parsed.ambientId) ? parsed.ambientId : "off",
        ambientVolume: clampInt(parsed.ambientVolume, 10, 100, defaults.ambientVolume)
      };
    } catch (_err) {
      return defaults;
    }
  }

  function savePrefs() {
    try {
      localStorage.setItem(PREFS_KEY, JSON.stringify(prefs));
    } catch (_err) {
      // Ignore storage quota errors in restricted private browsing modes
    }
  }

  function loadHistory() {
    try {
      const raw = localStorage.getItem(HISTORY_KEY);
      if (!raw) {
        return [];
      }
      const arr = JSON.parse(raw);
      if (!Array.isArray(arr)) {
        return [];
      }
      return arr
        .filter((item) =>
          item &&
          typeof item.id === "string" &&
          typeof item.durationMinutes === "number" &&
          typeof item.startEpochSec === "number" &&
          typeof item.endEpochSec === "number"
        )
        .sort((a, b) => b.endEpochSec - a.endEpochSec);
    } catch (_err) {
      return [];
    }
  }

  function saveHistory() {
    try {
      localStorage.setItem(HISTORY_KEY, JSON.stringify(historyEntries));
    } catch (_err) {
      // Ignore quota errors
    }
  }

  const prefs = loadPrefs();
  let historyEntries = loadHistory();
  let feedbackTimerId = null;

  function t(key) {
    const dict = I18N[prefs.lang] || I18N.en;
    return dict[key] || I18N.en[key] || key;
  }

  // DOM References
  const elHtml = document.documentElement;
  const elMetaTheme = document.getElementById("meta-theme-color");
  const elBackSiteLink = document.getElementById("back-site-link");
  const elBackOverviewLink = document.getElementById("back-overview-link");
  const elWakeBadge = document.getElementById("wake-badge");
  const elStageStatus = document.getElementById("stage-status");
  const elDialWrap = document.getElementById("dial-wrap");
  const elTimerDial = document.getElementById("timer-dial");
  const elRingProgress = document.getElementById("essential-ring-progress");
  const elDialReadout = document.getElementById("dial-readout");
  const elDialKicker = document.getElementById("dial-kicker");
  const elTimerDigits = document.getElementById("timer-digits");
  const elDialInitial = document.getElementById("dial-initial");
  const elTimeStepRow = document.getElementById("time-step-row");
  const elBtnMinus5m = document.getElementById("btn-minus-5m");
  const elBtnMinus1m = document.getElementById("btn-minus-1m");
  const elBtnInfinity = document.getElementById("btn-infinity");
  const elBtnPlus1m = document.getElementById("btn-plus-1m");
  const elBtnPlus5m = document.getElementById("btn-plus-5m");
  const elMainActionBtn = document.getElementById("main-action-btn");
  const elSecondaryActionRow = document.getElementById("secondary-action-row");
  const elResetBtn = document.getElementById("reset-btn");
  const elSecondarySaveBtn = document.getElementById("secondary-save-btn");
  const elAudioBadge = document.getElementById("audio-engine-badge");
  const elBellSelect = document.getElementById("bell-select");
  const elPreviewBellBtn = document.getElementById("preview-bell-btn");
  const elIntervalBellSelect = document.getElementById("interval-bell-select");
  const elPreviewIntervalBellBtn = document.getElementById("preview-interval-bell-btn");
  const elBellVolume = document.getElementById("bell-volume");
  const elBellVolumeVal = document.getElementById("bell-volume-val");
  const elPrepSelect = document.getElementById("prep-select");
  const elIntervalSelect = document.getElementById("interval-select");
  const elAmbientSelect = document.getElementById("ambient-select");
  const elPreviewAmbientBtn = document.getElementById("preview-ambient-btn");
  const elAmbientVolume = document.getElementById("ambient-volume");
  const elAmbientVolumeVal = document.getElementById("ambient-volume-val");
  const elImportCsvBtn = document.getElementById("import-csv-btn");
  const elImportCsvInput = document.getElementById("import-csv-input");
  const elExportCsvBtn = document.getElementById("export-csv-btn");
  const elHistoryFeedback = document.getElementById("history-feedback");
  const elStatSessions = document.getElementById("stat-sessions");
  const elStatMinutes = document.getElementById("stat-minutes");
  const elStatStreak = document.getElementById("stat-streak");
  const elHistoryList = document.getElementById("history-list");
  const elHistoryEmpty = document.getElementById("history-empty");

  elRingProgress.style.strokeDasharray = RING_CIRCUMFERENCE.toFixed(2);

  // Audio Capability & Web Audio Engine
  const probeAudio = document.createElement("audio");
  const supportsOgg = Boolean(
    probeAudio &&
    typeof probeAudio.canPlayType === "function" &&
    probeAudio.canPlayType('audio/ogg; codecs="vorbis"') !== ""
  );

  let audioCtx = null;
  const activeBellTimers = [];
  const activeBellElements = [];
  let ambientDuckTimer = null;
  let isAmbientDucked = false;
  let isTestingAmbient = false;

  // Active ambient state (either HTMLAudioElement or Web Audio node graph)
  let ambientMediaEl = null;
  let ambientSynthCleanup = null;
  let ambientGainNode = null;

  function ensureAudioContext() {
    const Ctx = window.AudioContext || window.webkitAudioContext;
    if (!Ctx) {
      return null;
    }
    if (!audioCtx) {
      audioCtx = new Ctx();
    }
    if (audioCtx.state === "suspended") {
      audioCtx.resume().catch(() => {});
    }
    return audioCtx;
  }

  function perceptualGain(percent, maxScale) {
    const norm = Math.max(0, Math.min(1, percent / 100));
    return norm * norm * maxScale;
  }

  function getEffectiveAmbientGain() {
    const base = perceptualGain(prefs.ambientVolume, 0.85);
    return isAmbientDucked ? base * 0.35 : base;
  }

  function applyAmbientGainNow() {
    const target = getEffectiveAmbientGain();
    if (ambientMediaEl) {
      ambientMediaEl.volume = Math.max(0, Math.min(1, target));
    }
    if (ambientGainNode && audioCtx) {
      const now = audioCtx.currentTime;
      ambientGainNode.gain.cancelScheduledValues(now);
      ambientGainNode.gain.setTargetAtTime(target, now, 0.12);
    }
  }

  function duckAmbientTemporarily(strikeCount) {
    if (!ambientMediaEl && !ambientSynthCleanup) {
      return;
    }
    isAmbientDucked = true;
    applyAmbientGainNow();
    if (ambientDuckTimer !== null) {
      window.clearTimeout(ambientDuckTimer);
    }
    const duckDurationMs = (strikeCount - 1) * STRIKE_INTERVAL_MS + 3200;
    ambientDuckTimer = window.setTimeout(() => {
      isAmbientDucked = false;
      ambientDuckTimer = null;
      applyAmbientGainNow();
    }, duckDurationMs);
  }

  function playSynthTibetanStrike(freq, volumePercent) {
    const ctx = ensureAudioContext();
    if (!ctx) {
      return;
    }
    const now = ctx.currentTime;
    const masterGain = ctx.createGain();
    const peak = Math.max(0.03, perceptualGain(volumePercent, 0.42));
    masterGain.gain.setValueAtTime(0.0001, now);
    masterGain.gain.linearRampToValueAtTime(peak, now + 0.018);
    masterGain.gain.exponentialRampToValueAtTime(0.0001, now + 5.6);
    masterGain.connect(ctx.destination);

    // Rich Tibetan singing bowl partial ratios + subtle acoustic beating
    const partials = [
      { ratio: 1.0, amp: 0.56, decay: 5.5 },
      { ratio: 1.0018, amp: 0.24, decay: 5.2 },
      { ratio: 2.71, amp: 0.22, decay: 3.6 },
      { ratio: 4.18, amp: 0.09, decay: 2.2 },
      { ratio: 5.43, amp: 0.04, decay: 1.2 }
    ];

    for (const p of partials) {
      const osc = ctx.createOscillator();
      const pGain = ctx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(freq * p.ratio, now);
      pGain.gain.setValueAtTime(p.amp, now);
      pGain.gain.exponentialRampToValueAtTime(0.0001, now + p.decay);
      osc.connect(pGain);
      pGain.connect(masterGain);
      osc.start(now);
      osc.stop(now + p.decay + 0.08);
    }
  }

  function playSingleBellStrike(bellId, volumePercent) {
    const bell = BELLS.find((b) => b.id === bellId) || BELLS[0];
    if (!supportsOgg) {
      playSynthTibetanStrike(bell.freq, volumePercent);
      return;
    }

    try {
      const audio = new Audio(bell.file);
      audio.volume = Math.max(0.02, Math.min(1, perceptualGain(volumePercent, 1.0)));
      activeBellElements.push(audio);
      const cleanup = () => {
        const idx = activeBellElements.indexOf(audio);
        if (idx !== -1) {
          activeBellElements.splice(idx, 1);
        }
      };
      audio.addEventListener("ended", cleanup, { once: true });
      const playPromise = audio.play();
      if (playPromise && typeof playPromise.catch === "function") {
        playPromise.catch(() => {
          cleanup();
          playSynthTibetanStrike(bell.freq, volumePercent);
        });
      }
    } catch (_err) {
      playSynthTibetanStrike(bell.freq, volumePercent);
    }
  }

  function stopPendingBells() {
    while (activeBellTimers.length > 0) {
      window.clearTimeout(activeBellTimers.pop());
    }
    while (activeBellElements.length > 0) {
      const el = activeBellElements.pop();
      try {
        el.pause();
        el.currentTime = 0;
      } catch (_err) {
        // Ignore
      }
    }
  }

  function playBellSequence(bellId, strikes, volumePercent) {
    const count = clampInt(strikes, 1, 3, 1);
    ensureAudioContext();
    duckAmbientTemporarily(count);

    for (let i = 0; i < count; i += 1) {
      if (i === 0) {
        playSingleBellStrike(bellId, volumePercent);
      } else {
        const timerId = window.setTimeout(() => {
          playSingleBellStrike(bellId, volumePercent);
        }, i * STRIKE_INTERVAL_MS);
        activeBellTimers.push(timerId);
      }
    }
  }

  function createNoiseBuffer(ctx) {
    const length = ctx.sampleRate * 3;
    const buffer = ctx.createBuffer(1, length, ctx.sampleRate);
    const data = buffer.getChannelData(0);
    let b0 = 0;
    let b1 = 0;
    let b2 = 0;
    for (let i = 0; i < length; i += 1) {
      const white = Math.random() * 2 - 1;
      b0 = 0.99765 * b0 + white * 0.099046;
      b1 = 0.963 * b1 + white * 0.2965164;
      b2 = 0.57 * b2 + white * 1.0526913;
      data[i] = (b0 + b1 + b2 + white * 0.1848) * 0.08;
    }
    return buffer;
  }

  function startSynthAmbient(ambientId) {
    const ctx = ensureAudioContext();
    if (!ctx) {
      return;
    }
    const now = ctx.currentTime;
    const outGain = ctx.createGain();
    outGain.gain.setValueAtTime(0.0001, now);
    outGain.gain.setTargetAtTime(getEffectiveAmbientGain(), now, 0.35);
    outGain.connect(ctx.destination);
    ambientGainNode = outGain;

    if (ambientId === "drone_om") {
      // Warm 136.1 Hz Earth/Om Drone with subtle fifth and breathing LFO
      const freqs = [
        { hz: 136.1, amp: 0.42 },
        { hz: 136.35, amp: 0.22 },
        { hz: 204.15, amp: 0.11 },
        { hz: 272.2, amp: 0.07 }
      ];
      const nodes = [];
      for (const item of freqs) {
        const osc = ctx.createOscillator();
        const g = ctx.createGain();
        osc.type = "sine";
        osc.frequency.setValueAtTime(item.hz, now);
        g.gain.setValueAtTime(item.amp, now);
        osc.connect(g);
        g.connect(outGain);
        osc.start(now);
        nodes.push(osc);
      }
      ambientSynthCleanup = () => {
        const stopAt = ctx.currentTime + 0.25;
        outGain.gain.setTargetAtTime(0.0001, ctx.currentTime, 0.07);
        window.setTimeout(() => {
          for (const n of nodes) {
            try {
              n.stop();
              n.disconnect();
            } catch (_err) {
              // Ignore
            }
          }
          try {
            outGain.disconnect();
          } catch (_err) {
            // Ignore
          }
        }, Math.round((stopAt - ctx.currentTime) * 1000) + 60);
      };
      return;
    }

    // Filtered pink-noise fallback for Safari / non-OGG browsers
    const src = ctx.createBufferSource();
    src.buffer = createNoiseBuffer(ctx);
    src.loop = true;

    const filter = ctx.createBiquadFilter();
    let lfo = null;
    let lfoGain = null;

    if (ambientId === "ocean") {
      filter.type = "lowpass";
      filter.frequency.setValueAtTime(380, now);
      lfo = ctx.createOscillator();
      lfoGain = ctx.createGain();
      lfo.frequency.setValueAtTime(0.11, now);
      lfoGain.gain.setValueAtTime(240, now);
      lfo.connect(lfoGain);
      lfoGain.connect(filter.frequency);
      lfo.start(now);
    } else if (ambientId === "river") {
      filter.type = "bandpass";
      filter.frequency.setValueAtTime(620, now);
      filter.Q.setValueAtTime(0.55, now);
    } else {
      filter.type = "bandpass";
      filter.frequency.setValueAtTime(1150, now);
      filter.Q.setValueAtTime(0.45, now);
    }

    src.connect(filter);
    filter.connect(outGain);
    src.start(now);

    ambientSynthCleanup = () => {
      outGain.gain.setTargetAtTime(0.0001, ctx.currentTime, 0.06);
      window.setTimeout(() => {
        try {
          src.stop();
          src.disconnect();
          if (lfo) {
            lfo.stop();
            lfo.disconnect();
          }
          outGain.disconnect();
        } catch (_err) {
          // Ignore
        }
      }, 220);
    };
  }

  function stopAmbient() {
    isTestingAmbient = false;
    if (ambientDuckTimer !== null) {
      window.clearTimeout(ambientDuckTimer);
      ambientDuckTimer = null;
    }
    isAmbientDucked = false;

    if (ambientMediaEl) {
      try {
        ambientMediaEl.pause();
        ambientMediaEl.currentTime = 0;
      } catch (_err) {
        // Ignore
      }
      ambientMediaEl = null;
    }

    if (ambientSynthCleanup) {
      const fn = ambientSynthCleanup;
      ambientSynthCleanup = null;
      ambientGainNode = null;
      fn();
    }

    updateAmbientTestButtonLabel();
  }

  function startAmbient(ambientId) {
    stopAmbient();
    if (!ambientId || ambientId === "off") {
      return;
    }

    if (ambientId === "drone_om" || !supportsOgg || !AMBIENT_FILES[ambientId]) {
      startSynthAmbient(ambientId);
      return;
    }

    try {
      const audio = new Audio(AMBIENT_FILES[ambientId]);
      audio.loop = true;
      audio.volume = Math.max(0, Math.min(1, getEffectiveAmbientGain()));
      ambientMediaEl = audio;
      const playPromise = audio.play();
      if (playPromise && typeof playPromise.catch === "function") {
        playPromise.catch(() => {
          if (ambientMediaEl === audio) {
            ambientMediaEl = null;
            startSynthAmbient(ambientId);
          }
        });
      }
    } catch (_err) {
      startSynthAmbient(ambientId);
    }
  }

  // Screen Wake Lock
  let wakeLockSentinel = null;

  async function requestScreenWakeLock() {
    if (!("wakeLock" in navigator) || !navigator.wakeLock) {
      return;
    }
    if (wakeLockSentinel) {
      return;
    }
    try {
      wakeLockSentinel = await navigator.wakeLock.request("screen");
      elWakeBadge.hidden = false;
      wakeLockSentinel.addEventListener("release", () => {
        wakeLockSentinel = null;
        elWakeBadge.hidden = true;
      });
    } catch (_err) {
      wakeLockSentinel = null;
      elWakeBadge.hidden = true;
    }
  }

  function releaseScreenWakeLock() {
    if (wakeLockSentinel) {
      wakeLockSentinel.release().catch(() => {});
      wakeLockSentinel = null;
    }
    elWakeBadge.hidden = true;
  }

  // Timer State Machine (Monotonic timestamps for zero drift, aligned with Android StillTimerService)
  // phases: "idle" | "prep" | "active" | "overtime"
  const timerState = {
    phase: "idle",
    paused: false,
    digitsHidden: false,
    initialSelectedSec: prefs.selectedTimeSec,
    plannedDurationMs: prefs.selectedTimeSec > 0 ? prefs.selectedTimeSec * 1000 : -1,
    prepDurationMs: prefs.prepSec * 1000,
    phaseStartedMonoMs: 0,
    accumulatedElapsedMs: 0,
    meditationStartWallMs: 0,
    lastIntervalFiredIndex: 0,
    tickHandle: null
  };

  function getCurrentPhaseElapsedMs() {
    if (timerState.phase === "idle") {
      return 0;
    }
    if (timerState.paused) {
      return timerState.accumulatedElapsedMs;
    }
    return timerState.accumulatedElapsedMs + (performance.now() - timerState.phaseStartedMonoMs);
  }

  function formatMmSs(totalSeconds) {
    const clamped = Math.max(0, Math.floor(totalSeconds));
    const hours = Math.floor(clamped / 3600);
    const mins = Math.floor((clamped % 3600) / 60);
    const secs = clamped % 60;
    const mm = String(mins).padStart(2, "0");
    const ss = String(secs).padStart(2, "0");
    if (hours > 0) {
      return `${hours}:${mm}:${ss}`;
    }
    return `${mm}:${ss}`;
  }

  function setRingProgress(progressFraction, mode) {
    const p = Math.max(0, Math.min(1, progressFraction));
    const offset = RING_CIRCUMFERENCE * (1 - p);
    elRingProgress.style.strokeDashoffset = offset.toFixed(2);
    elRingProgress.classList.toggle("is-prep", mode === "prep");
    elRingProgress.classList.toggle("is-overtime", mode === "overtime");
  }

  function beginActiveMeditationPhase(carryOverMs) {
    const extraMs = Math.max(0, carryOverMs || 0);
    timerState.phase = "active";
    timerState.paused = false;
    timerState.accumulatedElapsedMs = extraMs;
    timerState.phaseStartedMonoMs = performance.now();
    timerState.meditationStartWallMs = Date.now() - extraMs;
    timerState.lastIntervalFiredIndex = 0;

    playBellSequence(prefs.bellId, prefs.startStrikes, prefs.bellVolume);
    if (prefs.ambientId !== "off") {
      startAmbient(prefs.ambientId);
    }
  }

  function enterOvertimePhase(carryOverMs) {
    const extraMs = Math.max(0, carryOverMs || 0);
    timerState.phase = "overtime";
    timerState.paused = false;
    timerState.digitsHidden = false;
    timerState.accumulatedElapsedMs = extraMs;
    timerState.phaseStartedMonoMs = performance.now();

    stopAmbient();
    playBellSequence(prefs.bellId, prefs.endStrikes, prefs.bellVolume);
  }

  function checkIntermediateBells(elapsedMs) {
    if (prefs.intervalMin <= 0) {
      return;
    }
    const intervalMs = prefs.intervalMin * 60 * 1000;
    const isUnlimited = timerState.plannedDurationMs <= 0;
    if (!isUnlimited && intervalMs >= timerState.plannedDurationMs) {
      return;
    }
    const currentIndex = Math.floor(elapsedMs / intervalMs);
    if (currentIndex > timerState.lastIntervalFiredIndex) {
      const milestoneMs = currentIndex * intervalMs;
      timerState.lastIntervalFiredIndex = currentIndex;
      // Avoid ringing an intermediate bell within 3s of the end bell on timed sessions
      if (isUnlimited || timerState.plannedDurationMs - milestoneMs >= 3000) {
        playBellSequence(prefs.intervalBellId, prefs.intervalStrikes, prefs.bellVolume);
      }
    }
  }

  function tickTimer() {
    if (timerState.phase === "idle" || timerState.paused) {
      renderTimerStage();
      return;
    }

    const elapsedMs = getCurrentPhaseElapsedMs();

    if (timerState.phase === "prep") {
      if (elapsedMs >= timerState.prepDurationMs) {
        const carry = elapsedMs - timerState.prepDurationMs;
        beginActiveMeditationPhase(carry);
      }
    } else if (timerState.phase === "active") {
      if (timerState.plannedDurationMs > 0 && elapsedMs >= timerState.plannedDurationMs) {
        const carry = elapsedMs - timerState.plannedDurationMs;
        enterOvertimePhase(carry);
      } else {
        checkIntermediateBells(elapsedMs);
      }
    }

    renderTimerStage();
  }

  function ensureTickerRunning() {
    if (timerState.tickHandle !== null) {
      return;
    }
    timerState.tickHandle = window.setInterval(tickTimer, 200);
  }

  function stopTicker() {
    if (timerState.tickHandle !== null) {
      window.clearInterval(timerState.tickHandle);
      timerState.tickHandle = null;
    }
  }

  function updateIdleTimeSelection(newSec) {
    if (timerState.phase !== "idle") {
      return;
    }
    if (newSec === -1) {
      prefs.selectedTimeSec = -1;
    } else {
      const clamped = clampInt(newSec, MIN_TIMED_SEC, MAX_TIMED_SEC, prefs.lastTimedSec);
      prefs.selectedTimeSec = clamped;
      prefs.lastTimedSec = clamped;
    }
    timerState.initialSelectedSec = prefs.selectedTimeSec;
    timerState.plannedDurationMs = prefs.selectedTimeSec > 0 ? prefs.selectedTimeSec * 1000 : -1;
    savePrefs();
    renderTimerStage();
  }

  function adjustActiveTimer(deltaSec) {
    if (timerState.phase !== "active" || timerState.plannedDurationMs <= 0 || deltaSec === 0) {
      return;
    }
    const elapsedMs = getCurrentPhaseElapsedMs();
    const minTargetMs = elapsedMs + 1000;
    const targetMs = Math.min(
      MAX_TIMED_SEC * 1000,
      Math.max(minTargetMs, timerState.plannedDurationMs + deltaSec * 1000)
    );
    timerState.plannedDurationMs = targetMs;
    renderTimerStage();
  }

  function handleStepDelta(deltaSec) {
    if (timerState.phase === "idle") {
      if (prefs.selectedTimeSec === -1) {
        if (deltaSec > 0) {
          updateIdleTimeSelection(deltaSec);
        }
      } else {
        const next = prefs.selectedTimeSec + deltaSec;
        if (next >= MIN_TIMED_SEC) {
          updateIdleTimeSelection(next);
        }
      }
    } else if (timerState.phase === "active" && timerState.plannedDurationMs > 0) {
      adjustActiveTimer(deltaSec);
    }
  }

  function startOrTogglePause() {
    ensureAudioContext();

    if (timerState.phase === "idle") {
      stopAmbient();
      stopPendingBells();
      timerState.initialSelectedSec = prefs.selectedTimeSec;
      timerState.plannedDurationMs = prefs.selectedTimeSec > 0 ? prefs.selectedTimeSec * 1000 : -1;
      timerState.prepDurationMs = prefs.prepSec * 1000;
      timerState.digitsHidden = false;

      if (timerState.prepDurationMs > 0) {
        timerState.phase = "prep";
        timerState.paused = false;
        timerState.accumulatedElapsedMs = 0;
        timerState.phaseStartedMonoMs = performance.now();
        timerState.meditationStartWallMs = 0;
      } else {
        beginActiveMeditationPhase(0);
      }

      requestScreenWakeLock();
      ensureTickerRunning();
      renderTimerStage();
      return;
    }

    if (timerState.phase === "prep" || timerState.phase === "active") {
      if (!timerState.paused) {
        timerState.accumulatedElapsedMs = getCurrentPhaseElapsedMs();
        timerState.paused = true;
        timerState.digitsHidden = false;
        stopPendingBells();
        stopAmbient();
        releaseScreenWakeLock();
      } else {
        timerState.phaseStartedMonoMs = performance.now();
        timerState.paused = false;
        if (timerState.phase === "active" && prefs.ambientId !== "off") {
          startAmbient(prefs.ambientId);
        }
        requestScreenWakeLock();
      }
      renderTimerStage();
    }
  }

  function resetToIdle() {
    stopTicker();
    stopPendingBells();
    stopAmbient();
    releaseScreenWakeLock();

    timerState.phase = "idle";
    timerState.paused = false;
    timerState.digitsHidden = false;
    timerState.initialSelectedSec = prefs.selectedTimeSec;
    timerState.plannedDurationMs = prefs.selectedTimeSec > 0 ? prefs.selectedTimeSec * 1000 : -1;
    timerState.accumulatedElapsedMs = 0;
    timerState.phaseStartedMonoMs = 0;
    timerState.meditationStartWallMs = 0;
    timerState.lastIntervalFiredIndex = 0;

    renderTimerStage();
  }

  function recordCompletedSession(durationSeconds, startWallMs, endWallMs) {
    const durationMinutes = Math.max(1, Math.round(durationSeconds / 60));
    const endEpochSec = Math.floor(endWallMs / 1000);
    const startEpochSec = startWallMs > 0
      ? Math.floor(startWallMs / 1000)
      : endEpochSec - durationMinutes * 60;

    const entry = {
      id: `${endEpochSec}_${Math.random().toString(36).slice(2, 7)}`,
      durationMinutes,
      startEpochSec,
      endEpochSec
    };

    historyEntries.unshift(entry);
    historyEntries.sort((a, b) => b.endEpochSec - a.endEpochSec);
    saveHistory();
    renderHistory();
  }

  function handleSaveAndReset(includeExtra) {
    if (timerState.phase === "overtime") {
      const plannedSec = Math.round(timerState.plannedDurationMs / 1000);
      const extraSec = includeExtra ? Math.round(getCurrentPhaseElapsedMs() / 1000) : 0;
      const totalSec = plannedSec + extraSec;
      const nowWall = Date.now();
      const startWall = timerState.meditationStartWallMs || (nowWall - totalSec * 1000);
      recordCompletedSession(totalSec, startWall, nowWall);
      resetToIdle();
      return;
    }

    if (timerState.phase === "active") {
      const elapsedSec = Math.round(getCurrentPhaseElapsedMs() / 1000);
      if (elapsedSec >= 10) {
        const nowWall = Date.now();
        const startWall = timerState.meditationStartWallMs || (nowWall - elapsedSec * 1000);
        recordCompletedSession(elapsedSec, startWall, nowWall);
      }
      resetToIdle();
      return;
    }

    resetToIdle();
  }

  function getInitialDurationLabel() {
    if (timerState.phase === "idle" || timerState.phase === "prep" || timerState.initialSelectedSec <= 0) {
      return "";
    }
    const plannedSec = Math.round(timerState.plannedDurationMs / 1000);
    if (plannedSec > 0 && plannedSec !== timerState.initialSelectedSec) {
      return t("initial_adjusted_format")
        .replace("{initial}", formatMmSs(timerState.initialSelectedSec))
        .replace("{current}", formatMmSs(plannedSec));
    }
    return t("initial_format").replace("{initial}", formatMmSs(timerState.initialSelectedSec));
  }

  // Rendering UI (Aligned with Android Essential Timer + StillBottomControls)
  function renderTimerStage() {
    const isIdle = timerState.phase === "idle";
    const isPrep = timerState.phase === "prep";
    const isActive = timerState.phase === "active";
    const isOvertime = timerState.phase === "overtime";
    const isRunning = !isIdle && !timerState.paused;
    const isUnlimited = isIdle ? prefs.selectedTimeSec === -1 : timerState.plannedDurationMs <= 0;

    // Header status (matches StillTopBar)
    elStageStatus.classList.toggle("is-prep", isPrep);
    elStageStatus.classList.toggle("is-overtime", isOvertime);
    if (isPrep) {
      elStageStatus.textContent = t("status_preparing");
    } else if (isOvertime) {
      elStageStatus.textContent = t("status_overtime");
    } else if (isUnlimited) {
      elStageStatus.textContent = t("status_no_limit");
    } else {
      elStageStatus.textContent = t("status_timer");
    }

    // Dial glow state
    elDialWrap.classList.toggle("is-running", isRunning && !isPrep);
    elDialWrap.classList.toggle("is-prep", isPrep);
    elDialWrap.classList.toggle("is-overtime", isOvertime);

    const elapsedMs = getCurrentPhaseElapsedMs();
    const remainingSec = isIdle
      ? (prefs.selectedTimeSec > 0 ? prefs.selectedTimeSec : 0)
      : (isActive && !isUnlimited ? Math.ceil(Math.max(0, timerState.plannedDurationMs - elapsedMs) / 1000) : 0);

    // Dial readout & Essential ring progress
    const hideDigits = (isActive && isRunning && timerState.digitsHidden) || (isOvertime && timerState.digitsHidden);
    elDialReadout.classList.toggle("is-hidden-digits", hideDigits);
    elDialKicker.classList.toggle("is-overtime", isOvertime);
    elTimerDigits.classList.remove("is-infinity", "is-prep", "is-overtime");

    if (isPrep) {
      const prepLeftSec = Math.ceil(Math.max(0, timerState.prepDurationMs - elapsedMs) / 1000);
      elDialKicker.hidden = false;
      elDialKicker.textContent = t("text_prepare");
      elTimerDigits.textContent = `${prepLeftSec}s`;
      elTimerDigits.classList.add("is-prep");
      elDialInitial.textContent = "\u00a0";
      elDialInitial.classList.remove("is-visible");
      setRingProgress(1, "prep");
    } else if (isOvertime) {
      const extraSec = Math.floor(elapsedMs / 1000);
      const initialLabel = getInitialDurationLabel();
      elDialKicker.hidden = false;
      elDialKicker.textContent = t("text_extra");
      elTimerDigits.textContent = `+${formatMmSs(extraSec)}`;
      elTimerDigits.classList.add("is-overtime");
      elDialInitial.textContent = initialLabel || "\u00a0";
      elDialInitial.classList.toggle("is-visible", Boolean(initialLabel));
      setRingProgress(1, "overtime");
    } else {
      elDialKicker.hidden = true;
      if (isIdle && isUnlimited) {
        elTimerDigits.textContent = "∞";
        elTimerDigits.classList.add("is-infinity");
        setRingProgress(1, "normal");
      } else if (isActive && isUnlimited) {
        const upSec = Math.floor(elapsedMs / 1000);
        elTimerDigits.textContent = formatMmSs(upSec);
        setRingProgress(1, "normal");
      } else if (isIdle) {
        elTimerDigits.textContent = formatMmSs(prefs.selectedTimeSec);
        setRingProgress(1, "normal");
      } else {
        elTimerDigits.textContent = formatMmSs(remainingSec);
        const remainingFrac = timerState.plannedDurationMs > 0
          ? Math.max(0, timerState.plannedDurationMs - elapsedMs) / timerState.plannedDurationMs
          : 1;
        setRingProgress(remainingFrac, "normal");
      }

      const initialLabel = getInitialDurationLabel();
      elDialInitial.textContent = initialLabel || "\u00a0";
      elDialInitial.classList.toggle("is-visible", Boolean(initialLabel));
    }

    // Time step row (-5m | -1m | ∞ | +1m | +5m)
    const canShowTimeRow = isIdle || (isActive && !isUnlimited);
    const basisSec = isIdle ? prefs.selectedTimeSec : remainingSec;
    elTimeStepRow.classList.toggle("is-faded", !canShowTimeRow);
    elBtnMinus5m.disabled = !canShowTimeRow || basisSec <= 300;
    elBtnMinus1m.disabled = !canShowTimeRow || basisSec <= 60;
    elBtnInfinity.disabled = !isIdle;
    elBtnInfinity.classList.toggle("is-active", isIdle && isUnlimited);
    elBtnInfinity.setAttribute("aria-pressed", isIdle && isUnlimited ? "true" : "false");
    elBtnPlus1m.disabled = !canShowTimeRow;
    elBtnPlus5m.disabled = !canShowTimeRow;

    // Main action button
    elMainActionBtn.classList.remove("is-running-btn", "is-overtime-btn");
    if (isOvertime) {
      const extraMin = Math.floor(elapsedMs / 60000);
      elMainActionBtn.textContent = t("btn_save_with_extra").replace("{min}", String(extraMin));
      elMainActionBtn.classList.add("is-overtime-btn");
    } else if (isRunning) {
      elMainActionBtn.textContent = t("btn_pause");
      elMainActionBtn.classList.add("is-running-btn");
    } else if (!isIdle) {
      elMainActionBtn.textContent = t("btn_resume");
    } else {
      elMainActionBtn.textContent = t("btn_start");
    }

    // Secondary action row (Reset + Save & Reset / Save Planned Only)
    const showSecondaryRow = isOvertime || (!isIdle && timerState.paused);
    elSecondaryActionRow.classList.toggle("is-visible", showSecondaryRow);
    elResetBtn.disabled = !showSecondaryRow;
    elSecondarySaveBtn.disabled = !showSecondaryRow;
    elResetBtn.textContent = t("btn_reset");

    if (isOvertime) {
      elSecondarySaveBtn.textContent = t("btn_save_planned");
      elSecondarySaveBtn.classList.remove("btn-primary");
      elSecondarySaveBtn.classList.add("btn-outlined");
    } else {
      elSecondarySaveBtn.textContent = t("btn_save_and_reset");
      elSecondarySaveBtn.classList.remove("btn-outlined");
      elSecondarySaveBtn.classList.add("btn-primary");
    }
  }

  function populateBellSelect(selectEl, selectedId) {
    selectEl.textContent = "";
    for (const bell of BELLS) {
      const opt = document.createElement("option");
      opt.value = bell.id;
      opt.textContent = prefs.lang === "it" ? bell.it : bell.en;
      if (bell.id === selectedId) {
        opt.selected = true;
      }
      selectEl.appendChild(opt);
    }
  }

  function formatDateLocalCsv(epochSec) {
    const d = new Date(epochSec * 1000);
    const yyyy = d.getFullYear();
    const mm = String(d.getMonth() + 1).padStart(2, "0");
    const dd = String(d.getDate()).padStart(2, "0");
    const hh = String(d.getHours()).padStart(2, "0");
    const min = String(d.getMinutes()).padStart(2, "0");
    return `${yyyy}-${mm}-${dd} ${hh}:${min}`;
  }

  function localDateKeyFromEpoch(epochSec) {
    const d = new Date(epochSec * 1000);
    const yyyy = d.getFullYear();
    const mm = String(d.getMonth() + 1).padStart(2, "0");
    const dd = String(d.getDate()).padStart(2, "0");
    return `${yyyy}-${mm}-${dd}`;
  }

  function computeCurrentStreakDays(entries) {
    if (!entries || entries.length === 0) {
      return 0;
    }
    const daySet = new Set();
    for (const item of entries) {
      daySet.add(localDateKeyFromEpoch(item.endEpochSec));
    }
    const cursor = new Date();
    cursor.setHours(12, 0, 0, 0);
    const todayKey = localDateKeyFromEpoch(Math.floor(cursor.getTime() / 1000));
    if (!daySet.has(todayKey)) {
      cursor.setDate(cursor.getDate() - 1);
      const yesterdayKey = localDateKeyFromEpoch(Math.floor(cursor.getTime() / 1000));
      if (!daySet.has(yesterdayKey)) {
        return 0;
      }
    }
    let streak = 0;
    while (true) {
      const key = localDateKeyFromEpoch(Math.floor(cursor.getTime() / 1000));
      if (!daySet.has(key)) {
        break;
      }
      streak += 1;
      cursor.setDate(cursor.getDate() - 1);
    }
    return streak;
  }

  function showHistoryFeedback(message) {
    if (!elHistoryFeedback) {
      return;
    }
    elHistoryFeedback.textContent = message;
    elHistoryFeedback.hidden = false;
    if (feedbackTimerId !== null) {
      window.clearTimeout(feedbackTimerId);
    }
    feedbackTimerId = window.setTimeout(() => {
      elHistoryFeedback.hidden = true;
      feedbackTimerId = null;
    }, 5500);
  }

  function renderHistory() {
    const totalSessions = historyEntries.length;
    const totalMinutes = historyEntries.reduce((sum, item) => sum + item.durationMinutes, 0);
    const streakDays = computeCurrentStreakDays(historyEntries);

    elStatSessions.textContent = String(totalSessions);
    elStatMinutes.textContent = String(totalMinutes);
    elStatStreak.textContent = `${streakDays} ${t("streak_unit")}`;
    elExportCsvBtn.disabled = totalSessions === 0;
    elHistoryEmpty.hidden = totalSessions > 0;

    elHistoryList.textContent = "";
    const recent = historyEntries.slice(0, 15);
    for (const item of recent) {
      const li = document.createElement("li");
      li.className = "history-item";

      const meta = document.createElement("span");
      meta.className = "history-item-meta";
      meta.textContent = formatDateLocalCsv(item.endEpochSec);

      const rightWrap = document.createElement("span");
      rightWrap.style.display = "inline-flex";
      rightWrap.style.alignItems = "center";
      rightWrap.style.gap = "0.45rem";

      const dur = document.createElement("span");
      dur.className = "history-item-dur";
      dur.textContent = `${item.durationMinutes} ${t("min_unit")}`;

      const delBtn = document.createElement("button");
      delBtn.type = "button";
      delBtn.className = "history-del-btn";
      delBtn.textContent = "×";
      delBtn.title = t("delete_entry_label");
      delBtn.setAttribute("aria-label", t("delete_entry_label"));
      delBtn.addEventListener("click", () => {
        historyEntries = historyEntries.filter((e) => e.id !== item.id);
        saveHistory();
        renderHistory();
      });

      rightWrap.appendChild(dur);
      rightWrap.appendChild(delBtn);
      li.appendChild(meta);
      li.appendChild(rightWrap);
      elHistoryList.appendChild(li);
    }
  }

  function exportHistoryCsv() {
    if (historyEntries.length === 0) {
      return;
    }
    // Identical UTF-8 CSV format to Still Android (SessionHistoryStore.kt) for seamless import
    const lines = ["date_time,duration_minutes,start_epoch_sec,end_epoch_sec,start_bpm,end_bpm,avg_bpm"];
    const chronological = historyEntries.slice().sort((a, b) => a.startEpochSec - b.startEpochSec);
    for (const entry of chronological) {
      const dt = formatDateLocalCsv(entry.startEpochSec);
      lines.push(`${dt},${entry.durationMinutes},${entry.startEpochSec},${entry.endEpochSec},,,`);
    }

    const csvContent = `${lines.join("\n")}\n`;
    const blob = new Blob([csvContent], { type: "text/csv;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const today = formatDateLocalCsv(Math.floor(Date.now() / 1000)).slice(0, 10);

    const a = document.createElement("a");
    a.href = url;
    a.download = `still-history-${today}.csv`;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  function importHistoryCsvText(rawText) {
    const cleanText = String(rawText || "").replace(/^\uFEFF/, "");
    const lines = cleanText.split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
    if (lines.length === 0) {
      showHistoryFeedback(t("import_error"));
      return;
    }

    const existingKeys = new Set(
      historyEntries.map((e) => `${e.startEpochSec}_${e.endEpochSec}_${e.durationMinutes}`)
    );

    let added = 0;
    let skipped = 0;
    let parsedAny = false;

    for (let i = 0; i < lines.length; i += 1) {
      const line = lines[i];
      if (i === 0 && /date_time|duration_minutes|start_epoch/i.test(line)) {
        continue;
      }
      const sep = line.includes(";") && !line.includes(",") ? ";" : ",";
      const cols = line.split(sep).map((c) => c.trim().replace(/^"|"$/g, ""));
      if (cols.length < 4) {
        continue;
      }

      const durationMinutes = Number.parseInt(cols[1], 10);
      const startEpochSec = Number.parseInt(cols[2], 10);
      const endEpochSec = Number.parseInt(cols[3], 10);
      if (
        !Number.isFinite(durationMinutes) || durationMinutes <= 0 ||
        !Number.isFinite(startEpochSec) || startEpochSec <= 0 ||
        !Number.isFinite(endEpochSec) || endEpochSec <= 0
      ) {
        continue;
      }

      parsedAny = true;
      const key = `${startEpochSec}_${endEpochSec}_${durationMinutes}`;
      if (existingKeys.has(key)) {
        skipped += 1;
        continue;
      }
      existingKeys.add(key);
      historyEntries.push({
        id: `${endEpochSec}_${Math.random().toString(36).slice(2, 7)}`,
        durationMinutes,
        startEpochSec,
        endEpochSec
      });
      added += 1;
    }

    if (!parsedAny) {
      showHistoryFeedback(t("import_error"));
      return;
    }

    if (added > 0) {
      historyEntries.sort((a, b) => b.endEpochSec - a.endEpochSec);
      saveHistory();
      renderHistory();
      showHistoryFeedback(
        t("import_success").replace("{added}", String(added)).replace("{skipped}", String(skipped))
      );
    } else {
      showHistoryFeedback(t("import_none").replace("{skipped}", String(skipped)));
    }
  }

  function updateAmbientTestButtonLabel() {
    elPreviewAmbientBtn.disabled = prefs.ambientId === "off" || timerState.phase !== "idle";
    elPreviewAmbientBtn.textContent = isTestingAmbient ? t("btn_stop_test") : t("btn_test_ambient");
  }

  function applyThemeToDom() {
    elHtml.setAttribute("data-theme", prefs.theme);
    if (elMetaTheme) {
      elMetaTheme.setAttribute("content", THEME_META_COLORS[prefs.theme] || "#0b1711");
    }
    const themeBtns = document.querySelectorAll("[data-theme-btn]");
    for (const btn of themeBtns) {
      const id = btn.getAttribute("data-theme-btn");
      const active = id === prefs.theme;
      btn.setAttribute("aria-pressed", active ? "true" : "false");
      const label = t(`theme_${id}`);
      btn.setAttribute("title", label);
      btn.setAttribute("aria-label", label);
    }
  }

  function applyStrikeButtonsToDom() {
    const segBtns = document.querySelectorAll("[data-strike-kind]");
    for (const btn of segBtns) {
      const kind = btn.getAttribute("data-strike-kind");
      const val = Number(btn.getAttribute("data-strike-val"));
      const current = kind === "start"
        ? prefs.startStrikes
        : (kind === "interval" ? prefs.intervalStrikes : prefs.endStrikes);
      btn.classList.toggle("is-active", val === current);
    }
  }

  function applyLanguageToDom() {
    elHtml.setAttribute("lang", prefs.lang);
    document.title = t("page_title");

    const landingHref = prefs.lang === "it" ? "../it/index.html" : "../index.html";
    elBackSiteLink.setAttribute("href", landingHref);
    elBackOverviewLink.setAttribute("href", landingHref);

    const langBtns = document.querySelectorAll("[data-lang-btn]");
    for (const btn of langBtns) {
      const active = btn.getAttribute("data-lang-btn") === prefs.lang;
      btn.setAttribute("aria-pressed", active ? "true" : "false");
    }

    const i18nNodes = document.querySelectorAll("[data-i18n]");
    for (const node of i18nNodes) {
      const key = node.getAttribute("data-i18n");
      if (key) {
        node.textContent = t(key);
      }
    }

    if (elAudioBadge) {
      elAudioBadge.textContent = supportsOgg ? t("offline_local_badge") : t("offline_synth_badge");
    }

    populateBellSelect(elBellSelect, prefs.bellId);
    populateBellSelect(elIntervalBellSelect, prefs.intervalBellId);
    applyThemeToDom();
    updateAmbientTestButtonLabel();
    renderHistory();
    renderTimerStage();
  }

  // Event Listeners
  document.querySelectorAll("[data-theme-btn]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const theme = btn.getAttribute("data-theme-btn");
      if (theme && THEME_META_COLORS[theme]) {
        prefs.theme = theme;
        savePrefs();
        applyThemeToDom();
      }
    });
  });

  document.querySelectorAll("[data-lang-btn]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const lang = btn.getAttribute("data-lang-btn");
      if (lang === "en" || lang === "it") {
        prefs.lang = lang;
        savePrefs();
        applyLanguageToDom();
      }
    });
  });

  elTimerDial.addEventListener("click", () => {
    if (timerState.phase === "idle") {
      startOrTogglePause();
    } else if ((timerState.phase === "active" && !timerState.paused) || timerState.phase === "overtime") {
      timerState.digitsHidden = !timerState.digitsHidden;
      renderTimerStage();
    }
  });

  elBtnMinus5m.addEventListener("click", () => handleStepDelta(-300));
  elBtnMinus1m.addEventListener("click", () => handleStepDelta(-60));
  elBtnPlus1m.addEventListener("click", () => handleStepDelta(60));
  elBtnPlus5m.addEventListener("click", () => handleStepDelta(300));
  elBtnInfinity.addEventListener("click", () => {
    if (timerState.phase !== "idle") {
      return;
    }
    if (prefs.selectedTimeSec === -1) {
      updateIdleTimeSelection(prefs.lastTimedSec);
    } else {
      updateIdleTimeSelection(-1);
    }
  });

  elMainActionBtn.addEventListener("click", () => {
    if (timerState.phase === "overtime") {
      handleSaveAndReset(true);
    } else {
      startOrTogglePause();
    }
  });

  elResetBtn.addEventListener("click", resetToIdle);
  elSecondarySaveBtn.addEventListener("click", () => handleSaveAndReset(false));

  elBellSelect.addEventListener("change", () => {
    prefs.bellId = elBellSelect.value;
    savePrefs();
  });

  elPreviewBellBtn.addEventListener("click", () => {
    stopPendingBells();
    playBellSequence(prefs.bellId, 1, prefs.bellVolume);
  });

  elIntervalBellSelect.addEventListener("change", () => {
    prefs.intervalBellId = elIntervalBellSelect.value;
    savePrefs();
  });

  elPreviewIntervalBellBtn.addEventListener("click", () => {
    stopPendingBells();
    playBellSequence(prefs.intervalBellId, 1, prefs.bellVolume);
  });

  elBellVolume.addEventListener("input", () => {
    prefs.bellVolume = clampInt(elBellVolume.value, 20, 100, 80);
    elBellVolumeVal.textContent = `${prefs.bellVolume}%`;
    savePrefs();
  });

  elPrepSelect.addEventListener("change", () => {
    prefs.prepSec = clampInt(elPrepSelect.value, 0, 30, 10);
    savePrefs();
  });

  elIntervalSelect.addEventListener("change", () => {
    prefs.intervalMin = clampInt(elIntervalSelect.value, 0, 30, 0);
    savePrefs();
  });

  document.querySelectorAll("[data-strike-kind]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const kind = btn.getAttribute("data-strike-kind");
      const val = clampInt(btn.getAttribute("data-strike-val"), 1, 3, 1);
      if (kind === "start") {
        prefs.startStrikes = val;
      } else if (kind === "interval") {
        prefs.intervalStrikes = val;
      } else if (kind === "end") {
        prefs.endStrikes = val;
      }
      savePrefs();
      applyStrikeButtonsToDom();
    });
  });

  elAmbientSelect.addEventListener("change", () => {
    prefs.ambientId = elAmbientSelect.value;
    savePrefs();
    if (timerState.phase === "active" && !timerState.paused) {
      if (prefs.ambientId === "off") {
        stopAmbient();
      } else {
        startAmbient(prefs.ambientId);
      }
    } else if (isTestingAmbient) {
      if (prefs.ambientId === "off") {
        stopAmbient();
      } else {
        startAmbient(prefs.ambientId);
        isTestingAmbient = true;
      }
    }
    updateAmbientTestButtonLabel();
  });

  elPreviewAmbientBtn.addEventListener("click", () => {
    if (timerState.phase !== "idle" || prefs.ambientId === "off") {
      return;
    }
    if (isTestingAmbient) {
      stopAmbient();
    } else {
      startAmbient(prefs.ambientId);
      isTestingAmbient = true;
      updateAmbientTestButtonLabel();
    }
  });

  elAmbientVolume.addEventListener("input", () => {
    prefs.ambientVolume = clampInt(elAmbientVolume.value, 10, 100, 45);
    elAmbientVolumeVal.textContent = `${prefs.ambientVolume}%`;
    applyAmbientGainNow();
    savePrefs();
  });

  elExportCsvBtn.addEventListener("click", exportHistoryCsv);
  elImportCsvBtn.addEventListener("click", () => {
    elImportCsvInput.value = "";
    elImportCsvInput.click();
  });
  elImportCsvInput.addEventListener("change", () => {
    const file = elImportCsvInput.files && elImportCsvInput.files[0];
    if (!file) {
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      importHistoryCsvText(reader.result);
    };
    reader.onerror = () => {
      showHistoryFeedback(t("import_error"));
    };
    reader.readAsText(file, "utf-8");
  });

  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") {
      if (timerState.phase !== "idle" && !timerState.paused) {
        tickTimer();
        requestScreenWakeLock();
      }
    }
  });

  // Initial Hydrate
  elBellVolume.value = String(prefs.bellVolume);
  elBellVolumeVal.textContent = `${prefs.bellVolume}%`;
  elPrepSelect.value = String(prefs.prepSec);
  elIntervalSelect.value = String(prefs.intervalMin);
  elAmbientSelect.value = prefs.ambientId;
  elAmbientVolume.value = String(prefs.ambientVolume);
  elAmbientVolumeVal.textContent = `${prefs.ambientVolume}%`;

  applyStrikeButtonsToDom();
  applyLanguageToDom();

  if ("serviceWorker" in navigator && (window.location.protocol === "https:" || window.location.protocol === "http:")) {
    window.addEventListener("load", () => {
      navigator.serviceWorker.register("sw.js").catch(() => {});
    });
  }
})();
