# Gemeinsame Regeln für PowerShell, Android und C#

## Rollen

| Teil | Aufgabe | Schreibt in die Cloud |
| --- | --- | --- |
| PowerShell-Widget | Führt Depots, Simulatoren und die geschlossene Feldliste (Schema 43) | Ganze Revision |
| Android-App | Ein Depot, Listen, Alarme, Zeichnungen, Notizen, Ziele. Weitere Depots und Simulatoren nur lesend | Geänderte Bereiche, übrige Inhalte bleiben unverändert |
| C#-Projekt | Zukünftiger Nachfolger der Berechnungen auf dem PC | Noch nicht |

Das Datenformat steht in [cloud-sync.md](cloud-sync.md). Das Handy startet keinen Simulator, plant keine Aufträge und hat keinen Zugang zu einem Broker.

## Rechenkern

`PaperEngine.kt` überträgt die reinen Regeln aus `core/45-Paper.ps1`: Kontobewertung, Prüfung der Kurszeit, simulierte Ausführung mit Slippage und Spread, Gebühren und das Optionsmodell. Die App nutzt davon Kontobewertung und Optionsmodell. Ausführung und Gebühren sind für einen gemeinsamen Kern vorbereitet und werden in der App nicht aufgerufen.

`core/src/test/resources/engine-contract-v1.json` enthält Eingaben und Ergebnisse, die die PowerShell-Funktionen selbst berechnet haben. `PaperEngineTest` vergleicht Android damit. Eine C#-Umsetzung kann dieselbe Datei verwenden.

Neu erzeugen, nachdem sich `45-Paper.ps1` geändert hat:

```
pwsh tools/engine-contract.ps1 -Desktop <Pfad zu TerminalWidget>
```

Ändern sich nur Zahlen, ist es eine Abweichung, die beide Seiten klären müssen. Ändern sich Felder oder Bedeutung, bekommt der Vertrag eine neue Version.

## Offen

- Der C#-Kern hat noch keinen Test gegen diese Datei. Das gehört ins Desktop-Repository.
- Das Buchen von Ausführungen (`Add-PaperSettlement`), Risikogrenzen und Finanzierung sind nicht Teil von Version 1.
- Die App bearbeitet weiterhin genau ein Depot.
