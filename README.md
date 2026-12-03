# Lumen Launcher

Ein Android-Startbildschirm aus flachen Farbplatten: Uhr, App-Stapel, Steuerung, Notizen, Timer, Routinen,
Podcasts, LocalSend-kompatibles Teilen im WLAN und ein eigener Ruhebildschirm. **Vorabstand** – Fehler und
Änderungen sind zu erwarten.

## Bauen

Benötigt JDK 21 und das Android SDK 35 (minSdk 29). `local.properties` mit `sdk.dir` anlegen oder `ANDROID_HOME` setzen.

```
./gradlew testDebugUnitTest assembleRelease
```

## Signieren

`keystore.properties.example` als `keystore.properties` kopieren und ausfüllen (nicht einchecken). Ohne die
Datei wird mit dem lokalen Debug-Schlüssel signiert. Updates müssen immer mit demselben Schlüssel signiert sein.

## Shizuku

Einige Funktionen (Systemschalter, Hotspot, Teile der Routinen) brauchen [Shizuku](https://shizuku.rikka.app/).
Ohne Shizuku läuft Lumen, diese Funktionen bleiben dann aus oder öffnen die Android-Einstellungen.

## Daten und Netz

Netzwerk nutzt Lumen für Wetter, Podcasts (Suche über die iTunes Search API, Feeds und Audio beim jeweiligen
Anbieter) und LocalSend im eigenen WLAN.

**Wetterdaten: [Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0).** Die freie Open-Meteo-Schnittstelle
ist nur für nicht-kommerzielle Nutzung (Apps ohne Abos oder Werbung) und hat Abrufgrenzen: unter 10 000 pro
Tag, 5 000 pro Stunde, 600 pro Minute und 300 000 pro Monat (Stand laut https://open-meteo.com/en/terms,
abgerufen im Dezember 2026). Wer Lumen kommerziell nutzt, braucht ein Abo bei Open-Meteo oder eine andere Quelle.

## Lizenz

Apache License 2.0, siehe [LICENSE](LICENSE) und [NOTICE](NOTICE). Mitgelieferte Bibliotheken, Schrift und
Daten: [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md). In der App: Einstellungen → System → Lizenzen.

## English

Lumen Launcher is an Android home screen built from flat colour slabs, with notes, timers, routines, a podcast
player, LocalSend-compatible sharing and a screensaver. It is a **pre-release**. Build with JDK 21 and Android
SDK 35 (`./gradlew testDebugUnitTest assembleRelease`); sign releases via `keystore.properties`. Some features
need Shizuku. Weather data by [Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0); the free API is for
non-commercial use only and rate limited. Licensed under Apache 2.0.
