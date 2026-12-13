# Regole ProGuard / R8 per il modulo :wear (Still Watch)
#
# Non sono necessarie regole -keep manuali o package-wide:
# - Jetpack Compose, Wear OS Tiles, ProtoLayout, Watchface Complications e Play Services Wearable
#   includono già le proprie consumer rules ufficiali negli AAR.
# - I componenti Android (Activity, Service, TileService, ComplicationDataSourceService) sono
#   preservati automaticamente dalle regole generate da AAPT2 a partire da AndroidManifest.xml.
