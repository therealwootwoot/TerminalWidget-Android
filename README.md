# TerminalWidget für Android

Native Android-App (Kotlin, Jetpack Compose) nach dem Vorbild des Desktop-Widgets. Kurse kommen wie am Desktop von Yahoo Finance.

## Funktionen

- **Watchlist** im Desktop-Raster: Ticker, 5-Tage-Sparkline, Kurs, Tag %, Ext % (vor-/nachbörslich), RSI, Abstand zum 52-Wochen-Hoch, Marktstatus. Werte über die Yahoo-Suche hinzufügen, lange tippen zum Sortieren oder Entfernen
- **Chart** wie am Desktop: 1T bis 5J, Linie, Kerzen oder Heikin-Ashi, SMA 20/50, VWAP, Bollinger, RSI, Volumen, vor-/nachbörsliche Phasen, Vortageslinie, Fadenkreuz mit O/H/L/C
- **Depot** mit Depotwert, Tages- und Gesamt-G/V, Umrechnung in EUR, USD, CHF oder GBP
- **Alarme** (alle Desktop-Bedingungen, auch Depot-Alarme, Kombinationen, Ablauf, Schlummern, erneut scharf) mit Android-Benachrichtigung, geprüft bei jeder Aktualisierung
- **Buchungen**: Kauf, Verkauf, Dividende mit realisiertem Gewinn, Jahresübersicht, Positionen aus Buchungen berechnen
- **CSV-Import** von Broker-Exporten (Spalten werden erkannt, ISIN wird zum Symbol aufgelöst, Doppelte übersprungen)
- **Analyse**: Wertentwicklung (zeitgewichtet) mit Vergleichsindex, XIRR p.a., maximaler Rückgang, Aufteilung nach Position und Währung, Monatsrenditen, Dividenden je Jahr und Vorschau
- **IBKR**: Flex-Bericht per Token und Query-ID abrufen oder als XML-Datei laden, Vorschau, Import als Buchungen, Abgleich mit den IBKR-Positionen. Nur lesend; der Token wird mit einem Schlüssel im Android-Keystore verschlüsselt gespeichert
- **Import vom Desktop**: `portfolio.json`, `transactions.json`, `alerts.json` und `config.json` (Watchlist) aus `%LOCALAPPDATA%\TerminalWidget`
- **Homescreen-Widget** "Terminal Ticker" mit den ersten 8 Werten der Watchlist, Aktualisierung etwa alle 15 Minuten, ⟳ lädt sofort

Bewusst nicht dabei: News. Cash-Bewegungen aus IBKR (Einzahlungen, Zinsen) werden nur gezählt, da die App kein Verrechnungskonto führt.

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
