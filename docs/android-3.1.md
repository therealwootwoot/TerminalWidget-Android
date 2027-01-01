# Android 3.1.0

Ausgangspunkt ist der getestete Stand 3.0.0 aus PR #12 (`17213ac`). Der letzte veröffentlichte Stand bei Entwicklungsbeginn war 2.6.0.

## Daten und Berechnungen

- Das Depot bewertet offene Positionen in der Depotwährung. Realisiert ist die Summe der gespeicherten Verkaufsergebnisse. Nettodividenden sind Bruttozahlungen abzüglich einbehaltener Steuer. Die beiden Summen nutzen alle zugehörigen Buchungen und heutige Devisenkurse. Ein fehlender Umrechnungskurs macht die jeweilige Summe unverfügbar. Bei unvollständiger Buchungshistorie bilden sie nur den erfassten Zeitraum ab.
- Die Risikoanzeige benötigt einen vollständig bewerteten Bestand mit positiven Marktwerten. Sie bündelt gleiche Ticker und berücksichtigt kein Cash. Für den Tagesverlust müssen alle Vortageskurse verfügbar sein. Benachrichtigungen sind zunächst aus. Sie laufen mit der vorhandenen Kursaktualisierung und den Ruhezeiten des Kanals Kursalarme. Android kann Hintergrundarbeit verzögern. Kein Echtzeitdienst.
- Ranglisten und Risikohinweise schließen Referenzkurse, unbekannte Zeitstempel und Kurse über 24 Stunden aus. Die Ranglisten umfassen nur die angezeigte Marktauswahl oder die konfigurierte Widget-Liste. Die technische Analyse beschreibt historische Kursbalken. Hinweise beruhen auf festen Regeln. Der Nachrichtenfilter zählt Begriffe in Überschriften, ohne Artikelinhalte zu interpretieren. Es ist kein KI-Dienst eingebunden.
- Der Chart-Cache enthält bis zu 16 öffentliche Yahoo-Antworten im privaten Cache-Verzeichnis. Die URL trennt Symbole, Intervalle und Handelssitzungen. Android darf die Dateien entfernen. Bei Abruffehlern wird der letzte verfügbare Hauptchart gekennzeichnet. Fehlgeschlagene Vergleichsreihen liefern keine relative Rendite. Kursalarme verwenden diese Dateien nie.
- Simulationsrendite ist das Nettoergebnis relativ zum Startkapital. Gebühren werden separat als Anteil am Startkapital ausgewiesen. Kein Jahresvergleich. Die Startzeitpunkte können abweichen. Die Rangliste lässt nicht finanzierte Varianten und Varianten ohne vollständige Kurse aus. Die Einzelansicht kennzeichnet eine Bewertung zum Einstand.

## Migration und Abgleich

Kein SQL, keine Änderung der Android-Datenbank oder der Anmeldung. Die neuen lokalen Darstellungs- und Warnoptionen liegen in `tw_ui`. Bestehende Reihenfolgen bleiben erhalten. Die Karte für Signale kann bei einer eigenen Kartenliste unter „Anpassen“ aktiviert werden. Alte Filtervorlagen bleiben ohne neue Grenzen gültig. Die App behält Paketname und Signatur der bisherigen Builds.

Bei aktivierter Automatik wird nach einer Änderung ein gemeinsamer, netzgebundener Arbeitsauftrag mit 20 Sekunden Startverzögerung vorgemerkt. Die Daten bleiben im bestehenden lokalen Speicher. Der periodische Auftrag bleibt als Rückfall erhalten. Änderungen während einer Prüfung, Löschungen und Konflikte unterliegen weiter den Regeln in [cloud-sync.md](cloud-sync.md). Bei einer offenen Vorschau wartet die Automatik. Erfolgreich abgeglichene, bereits geladene Revisionen aktualisieren auch die lokale Desktop-Ansicht. Sie ist an das Konto gebunden und wird bei Abmeldung gelöscht.

## Separates PowerShell-Projekt

Schema 43 bleibt unverändert. Für Depots, Gruppen, Alarme, Zielkurse, Zielgewichte, Notizen und Zeichnungen ist keine Änderung auf dem Desktop erforderlich. Android liest die Varianten und Bücher aus `bot/state.json` und `intraday/state.json` ohne Rückschreiben. Es erwirbt keine Handelsfreigabe. Die neuen Favoriten, die Navigation, lokale Filter und berechnete Signale gehören nicht zur vereinbarten Feldliste. Ein geräteübergreifender Austausch dieser Einstellungen, eigenständiger Strategieparameter oder einer Signalhistorie erfordert eine gemeinsam versionierte Erweiterung der Feldliste und Tests beider Clients. Keine Zugangsdaten in Dateien oder Diagnoseprotokolle kopieren.

## Prüfung auf dem Gerät vor der Freigabe

1. Sicherung erstellen, über 3.0.0 installieren, Anmeldung, Konten, Buchungen und biometrische Sperre prüfen.
2. Auf Handy und Tablet mit großer Schrift Tabs verschieben, Favoriten setzen, Startkarten und Expertenmodus ändern. Neustart und beide neuen Widgets prüfen.
3. Depotwerte gegen bekannte Buchungen abgleichen. Warnungen aktivieren, Ruhezeiten und Aktionen aus einer Benachrichtigung testen.
4. Chart und Vergleich laden. Zwei und drei Jahre, Zoom, Indikatoren und Alarm prüfen. Flugmodus einschalten und gespeicherten Chart sowie Suche prüfen.
5. Mit Testkonto offline die Liste ändern, am PC einen Konflikt erzeugen, wieder verbinden und die Vorschau kontrollieren. Simulatorwerte mit der Desktop-Ansicht abgleichen.

Der vorhandene Workflow veröffentlicht stabile Versionen bei Push auf `main` oder einen Versions-Tag automatisch. Bis zur manuellen Freigabe auf dem Entwicklungszweig bleiben und den Release-Entwurf unveröffentlicht lassen.
