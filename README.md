# TerminalWidget für Android

Native Android-App (Kotlin, Jetpack Compose) nach dem Vorbild des Desktop-Widgets [TerminalWidget](https://github.com/therealwootwoot/TerminalWidget). Bis Dezember 2026 lag sie dort im Ordner `android/`; die Geschichte ist hier übernommen. Kurse kommen wie am Desktop von Yahoo Finance.

## Funktionen

- **Watchlist** im Desktop-Raster: Ticker, 5-Tage-Sparkline, Kurs, Tag %, Ext % (vor-/nachbörslich), RSI, Abstand zum 52-Wochen-Hoch, Marktstatus. Werte über die Yahoo-Suche hinzufügen, Spaltenkopf antippen sortiert, lange tippen zum Verschieben oder Entfernen
- **Chart** wie am Desktop: 1T bis 5J, Linie, Kerzen oder Heikin-Ashi, SMA 20/50, VWAP, Bollinger, RSI, Volumen, vor-/nachbörsliche Phasen, Vortageslinie, Fadenkreuz mit O/H/L/C
- **Depot** mit Depotwert, Tages- und Gesamt-G/V, Umrechnung in EUR, USD, CHF oder GBP
- **Alarme** (alle Desktop-Bedingungen, auch Depot-Alarme, Kombinationen, Ablauf, Schlummern, erneut scharf) mit Android-Benachrichtigung, geprüft bei jeder Aktualisierung
- **Buchungen**: Kauf, Verkauf, Dividende mit realisiertem Gewinn, Jahresübersicht, Positionen aus Buchungen berechnen
- **CSV-Import** von Broker-Exporten (Spalten werden erkannt, ISIN wird zum Symbol aufgelöst, Doppelte übersprungen)
- **Analyse**: Wertentwicklung (zeitgewichtet) mit Vergleichsindex, XIRR p.a., maximaler Rückgang, Aufteilung nach Position und Währung, Monatsrenditen, Dividenden je Jahr und Vorschau
- **IBKR**: Flex-Bericht per Token und Query-ID abrufen oder als XML-Datei laden, Vorschau, Import als Buchungen und Cash-Bewegungen, Abgleich mit den IBKR-Positionen. Nur lesend; der Token wird mit einem Schlüssel im Android-Keystore verschlüsselt gespeichert
- **Cash-Konto** wie am Desktop (`cash.json`): Einzahlung, Auszahlung, Zinsen, Gebühr, Stand setzen, optional Käufe/Verkäufe abbuchen; Ein-/Auszahlungen und Zinsen aus IBKR und CSV landen dort
- **Datensicherung**: alle App-Daten in eine Datei speichern und wieder laden (z. B. für ein neues Handy)
- **Import vom Desktop**: `portfolio.json`, `transactions.json`, `alerts.json`, `cash.json` und `config.json` (Watchlist) aus `%LOCALAPPDATA%\TerminalWidget`
- **Homescreen-Widget** "Terminal Ticker" mit den ersten 8 Werten der Watchlist, Aktualisierung etwa alle 15 Minuten, ⟳ lädt sofort

Bewusst nicht dabei: News.

## Installieren

Die neueste APK liegt immer unter der Vorabversion **[android-preview](https://github.com/therealwootwoot/TerminalWidget-Android/releases/tag/android-preview)**: auf dem Handy `TerminalWidget.apk` herunterladen, öffnen und installieren (einmalig "Unbekannte Apps installieren" für den Browser erlauben). Jeder Push baut sie neu.

Versionierte Stände (zuletzt **1.1.0-rc16**) stehen unter [Releases](https://github.com/therealwootwoot/TerminalWidget-Android/releases) mit Release-Notes aus `release-notes/`. Ein neuer `twVersionName` in `gradle.properties` und ein Commit mit `[release]` in der Nachricht veröffentlichen die nächste Version.

Alle Builds tragen dieselbe Signatur, darum lässt sich eine neue Version einfach über die alte installieren; die Daten bleiben. Signiert wird mit einem festen Debug-Schlüssel aus dem Repo (`app/debug.keystore`, Passwort `android`), das reicht für den eigenen Gebrauch. Für einen privaten Schlüssel die Umgebungsvariablen `TW_KEYSTORE`, `TW_KEYSTORE_PASSWORD`, `TW_KEY_ALIAS` und `TW_KEY_PASSWORD` setzen; dann lässt sich die neue Version aber nicht über eine mit dem Debug-Schlüssel signierte installieren.

## Aufbau

| Ordner | Inhalt |
|---|---|
| `core/` | Reine Kotlin-Logik ohne Android: Yahoo-Antworten, Währungen, Depotbewertung, Formatierung, Speicherformat (JSON wie `portfolio.json`). Mit Tests. |
| `app/` | Android-App: Compose-Oberfläche, Datenabruf, Speicherung, Glance-Widget, WorkManager |

## Bauen

```bash
./gradlew :core:test                 # Tests der Logik
./gradlew :app:assembleDebug         # APK (braucht Android SDK, z. B. über Android Studio)
TW_CORE_ONLY=1 ./gradlew :core:test  # nur core, ohne Android SDK
```
