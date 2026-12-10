# Regole ProGuard / R8 per il modulo :app (Still)
#
# Non sono necessarie regole -keep manuali o package-wide:
# - Jetpack Compose, Health Connect, Media3, Play Services Wearable e Google Filament
#   (filament-android / filamat-android con annotazioni @UsedByNative / @UsedByReflection)
#   includono già le proprie consumer rules ufficiali negli AAR.
# - I componenti Android (MainActivity, StillTimerService, WearListenerService, BootReceiver)
#   sono preservati automaticamente dalle regole generate da AAPT2 da AndroidManifest.xml.

# Silenzia i riferimenti opzionali a filament-utils-android (KTX1Loader / HDRLoader), non usato da Still.
-dontwarn com.google.android.filament.utils.**
