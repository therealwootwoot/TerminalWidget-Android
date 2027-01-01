# TerminalWidget für Android

[![Aktuelle APK herunterladen](https://img.shields.io/badge/Android-APK%20herunterladen-16833B?style=for-the-badge&logo=android&logoColor=white)](https://github.com/therealwootwoot/TerminalWidget-Android/releases/latest/download/TerminalWidget.apk)

Native Android-App (Kotlin, Jetpack Compose) nach dem Vorbild des Desktop-Widgets [TerminalWidget](https://github.com/therealwootwoot/TerminalWidget). Bis Dezember 2026 lag sie dort im Ordner `android/`; die Geschichte ist hier übernommen. Primäre Kursquelle ist Yahoo Finance. Die App benötigt kein kostenpflichtiges Marktdatenabo.

## Neu in 3.1.0

- **Optionale KI** mit Gemini Nano, Gemini API oder Ollama für Chart, Strategie, Nachrichten, Depotrisiko und Simulationen. [Einrichtung und Datenschutz](docs/android-3.1.md#optionale-ki)
- **Persönliche Startseite** mit Favoriten, Schnellzugriff, sortierbarer Navigation und regelbasierten Hinweisen. Expertenmodus und freie Schriftwahl.
- **Auswertung** mit realisiertem und offenem Ergebnis, Risikowarnungen, Marktgewinnern und -verlierern sowie einem Vergleich der Desktop-Simulationen.
- **Unterwegs** mit zwei neuen Widgets, lokalen Suchtreffern, gespeicherten Charts und gebündeltem Abgleich nach der Wiederverbindung.

[Versionshinweise](release-notes/3.1.0.md) · [Berechnung, Migration und Gerätetest](docs/android-3.1.md)

## Neu in 3.0.0

- **Sechs neue Designs**: Nordlicht, Kristall, Schwarzgold, Klar, Zeitung und Terminal. Die vier bunten bleiben.
- **Aufgeräumt**: Einstellungen mit Suche, Watchlist mit zehn Werten auf einen Blick, Depot in vier Gruppen, ein Knopf „Werkzeuge“ im Chart.
- **Einfacher**: Alarm als Linie im Chart ziehen, Buchen mit Kalender und eingesetztem Kurs, Trend als Satz, Heatmap nach Depotanteil.
- **Puls** hat je Figur ein eigenes Kunststück und begrüßt dich beim Öffnen, abschaltbar.

[Versionshinweise](release-notes/3.0.0.md)

## Neu in 2.6.0

- **Puls im Chart** mit sieben Stimmungen und Sprüchen auf Tipp. Die Rakete übernimmt, wenn bisher die Linie gewählt war.
- **Mini-Puls** als Standbild neben dem Aktiennamen in der normalen Watchlist.
- **Wochenstory am Sonntag** mit drei Seiten für Depot, Watchlist und Fazit, auf Wunsch abschaltbar.

[Versionshinweise](release-notes/2.6.0.md)

## Neu in 2.5.0

- **Startseite „Ein Blick“** mit Puls, Depot und ganzer Watchlist und einer Zeile, was heute los ist. Die Übersicht mit Kacheln bleibt wählbar.
- **Sprüche zum Tag**, ein Regler für die Verspieltheit und ein eigener Ton für schlechte Tage.
- **Puls** als Komet, Roboter oder Rakete, dazu weiter die Linie aus 2.0.

[Versionshinweise](release-notes/2.5.0.md)

## Neu in 2.0.0

- **Puls**, das Maskottchen aus dem App-Symbol, tanzt, döst oder zittert mit dem Depot. Abschaltbar.
- **Vier bunte Designs** neben den vier bisherigen, **Animationen** für Kurven, Kurse und Seiten, **feine Vibration** zum Abschalten.
- Letzte Kurse stehen beim Öffnen sofort da, auch im Marktüberblick.
- Aus dem Test auf dem Handy: klarere Sync-Vorschau bei Löschungen, Cash in Depotwährung, freie Sicht auf die Positionen, verständlichere Alarme.

[Versionshinweise](release-notes/2.0.0.md)

## Neu in 1.9.0

- **Depot → Labor** mit Depot-Check, Krisentest, Finanzplanung, Zeitreise für Sparpläne und Rückspielung des eigenen Depots.
- **Barrierefreiheit**: Namen für die Sprachausgabe, lesbare Knöpfe bei großer Schrift, geprüfte Kontraste in allen Farbschemas.
- **Diagnose** zeigt Startzeit, Speicher und Arbeit im Hintergrund.
- Jeder Bau prüft das Update von der letzten Veröffentlichung im Emulator und vergleicht die Bilder aller Seiten.

[Versionshinweise](release-notes/1.9.0.md)

## Neu in 1.8.0

- **Deutsch und Englisch** in App, Widgets, Benachrichtigungen und Fehlermeldungen, umschaltbar unter **Einstellungen → Anzeige**.
- **Benachrichtigungen** je Art abschaltbar, mit einstellbaren Uhrzeiten, Test aus dem Hintergrund und Verlauf, ob sie wirklich ankamen.
- **Sicherung** als ZIP oder JSON, auf Wunsch mit Passwort verschlüsselt.
- **Sync-Verlauf** und Gerätename, **helles Farbschema** und eine **Suche** über alles auf dem Handy.

[Versionshinweise](release-notes/1.8.0.md)

## Neu in 1.7.0

- **Echte Datenbank** statt einer einzigen Einstellungsdatei: Eine Änderung schreibt nur noch die betroffenen Einträge, ganz oder gar nicht.
- Die Daten aus 1.6 werden beim ersten Start übernommen und danach verglichen. Klappt das nicht, läuft die bisherige Speicherung weiter.
- Etwa einmal täglich entsteht eine interne Sicherheitskopie, aus der sich die App nach einem Schaden selbst wiederherstellt. **Einstellungen → Diagnose** zeigt den Zustand.

[Aufbau der Datenbank](docs/database.md) · [Versionshinweise](release-notes/1.7.0.md)

## Neu in 1.6.0

- **Depot** verwaltet mehrere Depots. Mit verbundener Cloud kommen die Depots vom PC dazu und sind am Handy bearbeitbar, neue Depots vom Handy werden am PC angelegt.
- **Langer Druck auf das App-Symbol** öffnet Watchlist, Depot, Alarme oder eine neue Buchung.
- **Alarm-Meldungen** haben Knöpfe für Chart oder Depot, eine Stunde Pause und Pause bis morgen. Der Tagesbericht führt zu Terminen, Märkten und Alarmen.
- Widgets, Tagesberichte und Depot-Alarme zeigen immer das Hauptdepot.

[Versionshinweise](release-notes/1.6.0.md)

## Neu in 1.5.0

- **Chart → Optionen** zeigt alle Laufzeiten mit impliziter Volatilität, Griechen, Break-even, erwarteter Bewegung, Put/Call-Verhältnis und Max Pain. **Chart → Risiko** zeigt Renditen, Schwankung, größten Rückgang, Tagesverlust, Beta und Korrelation zum S&P 500.
- **Einstellungen → Sync → Desktop im Überblick** zeigt alle Depots und beide Simulatoren des PCs, nur lesend und auch offline.
- **Einstellungen → Diagnose** prüft Kurse, Hintergrunddienst, Alarme, Cloud, Sicherung und Schlüsselspeicher auf dem Gerät.
- Aktiensplits zählen beim Neuberechnen und Importieren von Positionen. Alarme beider Geräte halten den Cloud-Sync nicht mehr an.

[Gemeinsame Regeln für PowerShell, Android und C#](docs/ecosystem.md) · [Versionshinweise](release-notes/1.5.0.md)

## Neu in 1.4.0

- **Markt** zeigt nach Tagesänderung sortierte Indexkacheln und die Marktbreite von elf US-Sektor-ETFs. **Start → Anpassen** ergänzt Marktbreite und Depotstreuung.
- **Chart** bietet EMA 20, einen erklärbaren Trendwert, Ausreißerprüfung, Renditedifferenzen und neue Zeichnungen. Unternehmensprofil, Kennzahlen, Nachrichten und verfügbare Optionen werden erst beim Öffnen geladen.
- **Listen → Eigene Filter** kombiniert Tagesänderung, RSI, relatives Volumen und Mindestkurs. Filter und Sortierung können lokal als Vorlagen gespeichert werden.
- **Markt → Termine** trennt Quartalszahlen und Dividenden. **US-Konjunktur** zeigt geplante Veröffentlichungen des Bureau of Labor Statistics in Gerätezeit.
- **Einstellungen → Anzeige → Marktdaten** konfiguriert Yahoo-Ausweichserver, Frankfurter und Coinbase. Beide externen Referenzdienste sind zunächst ausgeschaltet.
- **Einstellungen → Widgets** bietet jetzt auch transparente Hintergründe. Alle sechs Widgets enthalten eine Launcher-Vorschau.

[Marktdaten, Berechnungen und Grenzen](docs/market-intelligence.md) · [Versionshinweise](release-notes/1.4.0.md)

## Übersicht und Darstellung

- **Start → Anpassen** blendet Depot, Märkte, Watchlist, Alarme, Termine und Sync einzeln ein oder aus. Die Pfeile ändern die Reihenfolge. Auf breiten Bildschirmen stehen die Karten nebeneinander.
- **Menü oben rechts → Anzeige** bietet drei dunkle Farbschemata, vier Akzente und zwei Informationsdichten.
- **Menü → Widgets** konfiguriert jedes platzierte Widget separat. Auf dem Startbildschirm lange drücken, um die Größe zu ändern. Eigene Yahoo-Symbole bleiben lokal und ändern keine Watchlist.

## Funktionen

- **Watchlist** im Desktop-Raster: Ticker, 5-Tage-Sparkline, Kurs, Tag %, Ext % (vor-/nachbörslich), RSI, Abstand zum 52-Wochen-Hoch, Marktstatus. Mehrere Watchlists, Werte über die Yahoo-Suche oder die Schnellauswahl hinzufügen, sortieren, im Bearbeiten-Modus per Ziehen ordnen, lange tippen für Alarm, Position, Verschieben oder Entfernen
- **Chart** wie am Desktop: 1T bis 5J, Linie, Kerzen oder Heikin-Ashi, SMA 20/50, VWAP, Bollinger, RSI, Volumen, vor-/nachbörsliche Phasen, Vortageslinie, Fadenkreuz mit O/H/L/C, Zoomen und Verschieben mit zwei Fingern, Vollbild im Querformat
- **Depot** mit Depotwert, Tages- und Gesamt-G/V, Umrechnung in EUR, USD, CHF oder GBP, sortierbar nach Wert, Tag, G/V oder Name; „Beträge ausblenden“ per Augen-Symbol
- **Alarme** (alle Desktop-Bedingungen, auch Depot-Alarme, Kombinationen, Ablauf, Schlummern, erneut scharf) mit Android-Benachrichtigung, geprüft bei jeder Aktualisierung
- **Buchungen**: Kauf, Verkauf, Dividende mit realisiertem Gewinn, Filter nach Art und Symbol, Jahresübersicht mit Dividenden pro Monat, Positionen aus Buchungen berechnen
- **CSV-Import** von Broker-Exporten (Spalten werden erkannt, ISIN wird zum Symbol aufgelöst, Doppelte übersprungen)
- **Analyse**: Wertentwicklung (zeitgewichtet) mit Vergleichsindex, XIRR p.a., maximaler Rückgang, Aufteilung nach Position und Währung, Monatsrenditen, Dividenden je Jahr und Vorschau
- **IBKR**: Flex-Bericht per Token und Query-ID abrufen oder als XML-Datei laden, Vorschau, Import als Buchungen und Cash-Bewegungen, Abgleich mit den IBKR-Positionen. Nur lesend; der Token wird mit einem Schlüssel im Android-Keystore verschlüsselt gespeichert
- **Cash-Konto** wie am Desktop (`cash.json`): Einzahlung, Auszahlung, Zinsen, Gebühr, Stand setzen, optional Käufe/Verkäufe abbuchen; Ein-/Auszahlungen und Zinsen aus IBKR und CSV landen dort
- **Datensicherung**: alle App-Daten in eine Datei speichern und wieder laden (z. B. für ein neues Handy), auf Wunsch täglich automatisch in einen gewählten Ordner (die letzten 14 bleiben)
- **App-Sperre** mit Fingerabdruck, Gesicht oder Displaysperre
- **Import vom Desktop**: `portfolio.json`, `transactions.json`, `alerts.json`, `cash.json` und `config.json` (Watchlist) aus `%LOCALAPPDATA%\TerminalWidget`
- **Homescreen-Widgets** für Ticker, Depot, Märkte, Mini-Charts, Alarme und Tagesbericht. Automatische Aktualisierung etwa alle 15 Minuten bei Netzwerkverbindung. Android kann Termine verzögern. Ein Tipp auf ↻ fordert eine Aktualisierung an.

## Cloud-Sync

Der Abgleich ist freiwillig und zunächst ausgeschaltet. Bestehende Daten, JSON-Sicherungen und der Desktop-Ordner bleiben lokal verfügbar. Für die Erprobung ein separates Supabase-Testprojekt und Beispieldaten verwenden.

1. Das Projekt nach der [Anleitung des PowerShell-Widgets](https://github.com/therealwootwoot/TerminalWidget/blob/8892d36/docs/CLOUD.md) einrichten. Der PC legt den ersten Stand an. Android installiert kein SQL und legt keine neue Cloud-Datenbank an.
2. Handy-Daten exportieren. In **Einstellungen → Sync → Cloud-Sync** die Projekt-ID oder URL, den öffentlichen Publishable- oder anon-Schlüssel, E-Mail und Passwort eingeben. `main` bezeichnet das Hauptdepot. Für ein anderes bestehendes Depot dessen ID eintragen. Das Handy verbindet jeweils ein Depot. **Verbindung testen** prüft Projekt und Schlüssel ohne Anmeldung.
3. **Anmelden und vergleichen** lädt die Vorschau. Mit **Alle Cloud-Daten behalten** alle Unterschiede für den Download auswählen oder pro Bereich entscheiden. Die Auswahl ersetzt den gesamten Bereich auf der Gegenseite, einschließlich fehlender Einträge. Positionen, Buchungen, Cash und Sparpläne bilden eine Einheit. Bei Unsicherheit beide Stände sichern und den Abgleich offen lassen.
4. Über **Auswahl prüfen** die Richtung und mögliche Löschungen kontrollieren. Danach **Übernehmen** oder ausdrücklich **Upload bestätigen** wählen. **Jetzt prüfen** öffnet später erneut die Vorschau. Wer die Automatik aktiviert, erhält einen Abgleich beim App-Start und etwa alle 15 Minuten bei Netzwerkverbindung. Android kann Hintergrundarbeit verzögern. Konflikte und Löschungen halten die Automatik bis zur Prüfung an.
5. Die letzte Kopie vor einem Cloud-Schreibvorgang lässt sich über die Cloud-Einstellungen mit dem vorhandenen Wiederherstellungsdialog laden. Eine Wiederherstellung pausiert die Automatik. **Lokal abmelden** entfernt die verschlüsselte Sitzung. Lokale Daten bleiben erhalten.

Die Hauptliste entspricht der Watchlist am PC. Weitere Listen entsprechen benannten Gruppen. Beim Hochladen übernimmt die Hauptliste auch Gruppensymbole, weil der PC Gruppen als Filter verwendet. Eindeutige Gruppennamen verwenden. Eigene Ziel- und Gewichtungsalarme bleiben auf Android. Das PC-Widget unterstützt diese Bedingungen noch nicht. Die Anwendung führt keine Orders aus.

[Technik, Datenschutz und Grenzen](docs/cloud-sync.md)

## Installieren

[TerminalWidget.apk herunterladen](https://github.com/therealwootwoot/TerminalWidget-Android/releases/latest/download/TerminalWidget.apk) und auf dem Android-Gerät öffnen. Vor einem Update eine Sicherung erstellen. Paketname und Signatur müssen übereinstimmen, der Versionscode darf nicht sinken. Bei einer Installationssperre die vorhandene App nicht deinstallieren. Der bisherige Signaturschlüssel ist öffentlich. APKs nur aus dem offiziellen Repository beziehen.

## Veröffentlichungen

Für eine neue Version `twVersionName` in `gradle.properties` auf `X.Y.Z` erhöhen. Hinweise unter `release-notes/X.Y.Z.md` sind optional. Nach erfolgreichen Tests, Lint und Signaturprüfung veröffentlicht der Workflow neue Versionen auf `main` automatisch. Ein passender Git-Tag `vX.Y.Z` kann eine geprüfte Version auch separat freigeben. Pull Requests liefern ausschließlich Testartefakte. Die einmalige Freigabe von 1.4.0 ist zusätzlich an den exakten Entwicklungszweig, Versionswert und Freigabe-Commit im Workflow gebunden.

Der Workflow prüft die heruntergeladene APK und gibt den direkten Link in der Zusammenfassung aus. Frühere Versionen liegen unter [Releases](https://github.com/therealwootwoot/TerminalWidget-Android/releases).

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
