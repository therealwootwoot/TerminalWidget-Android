# TerminalWidget für Android

Native Android-App (Kotlin, Jetpack Compose) nach dem Vorbild des Desktop-Widgets. Kurse kommen wie am Desktop von Yahoo Finance.

## Stand (erste Version)

- **Watchlist** mit Kurs, Tagesänderung und Intraday-Sparkline; Werte über die Yahoo-Suche hinzufügen, lange tippen zum Sortieren oder Entfernen
- **Chart** mit Zeiträumen 1T bis 5J, Vortageslinie, Hoch/Tief und Fadenkreuz (Finger auf den Chart legen)
- **Depot** mit Depotwert, Tages- und Gesamt-G/V, Anteil je Position, Umrechnung in EUR, USD, CHF oder GBP
- **Import vom Desktop**: `portfolio.json` (Depot) und `config.json` (Watchlist) aus `%LOCALAPPDATA%\TerminalWidget`
- **Homescreen-Widget** "Terminal Ticker" mit den ersten 8 Werten der Watchlist, Aktualisierung etwa alle 15 Minuten, ⟳ lädt sofort

Geplant in weiteren Schritten: Alarme, News, Analyse, Buchungen und CSV-Import, IBKR.

## Installieren

Jeder Push baut die APK in GitHub Actions (Workflow **Android**). Unter dem Lauf liegt das Artefakt `TerminalWidget-apk`; darin die `app-release.apk` aufs Handy kopieren und installieren ("Unbekannte Apps installieren" erlauben). Die APK ist mit dem Debug-Schlüssel signiert, also nur für den eigenen Gebrauch.

## Aufbau

| Ordner | Inhalt |
|---|---|
| `core/` | Reine Kotlin-Logik ohne Android: Yahoo-Antworten, Währungen, Depotbewertung, Formatierung, Speicherformat (JSON wie `portfolio.json`). Mit Tests. |
| `app/` | Android-App: Compose-Oberfläche, Datenabruf, Speicherung, Glance-Widget, WorkManager |

## Bauen

```bash
cd android
./gradlew :core:test                 # Tests der Logik
./gradlew :app:assembleDebug         # APK (braucht Android SDK, z. B. über Android Studio)
TW_CORE_ONLY=1 ./gradlew :core:test  # nur core, ohne Android SDK
```
