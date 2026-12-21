# Marktdaten und Auswertungen in 1.4.0

## Quellen und Zeitangaben

Die angezeigte Kurszeit stammt vom Anbieter. „Abruf“ bezeichnet die Zeit der Datenabfrage, nicht den Zeitpunkt eines Handels. Die App zeigt bis 15 Minuten, verzögert, älter als 24 Stunden oder unbekannte Zeit an. Börsenpausen können das Alter erklären. Die App kann Preise auf Plausibilität und Symbolzuordnung prüfen. Eine unabhängige Bestätigung oder Echtzeitgarantie gibt es nicht. Ein Strich oder „nicht verfügbar“ bedeutet fehlende Daten.

| Quelle | Abdeckung | Verwendung |
| --- | --- | --- |
| Yahoo Finance | Aktien, ETFs, Indizes, Währungspaare, Krypto und je nach Symbol weitere Instrumente | Kurse, Historie, Unternehmensdaten, Kalender, Nachrichten und verfügbare Optionen |
| Frankfurter | Unterstützte Währungspaare wie EUR/USD | Optionaler täglicher Referenzkurs mit Datum |
| Coinbase Exchange | BTC, ETH und SOL in USD sowie BTC und ETH in EUR | Optionaler Referenzpreis des jeweiligen Handelsplatzes |
| US Bureau of Labor Statistics | US-Arbeitsmarkt, Inflation und weitere geplante Veröffentlichungen | Öffentlicher [Veröffentlichungskalender](https://www.bls.gov/schedule/news_release/bls.ics) mit lokaler Zeitumrechnung |

Die optionalen Dienste erhalten beim Ausfall der Primärquelle nur die passenden fehlenden Symbole. Aktivierung unter **Einstellungen → Anzeige → Marktdaten**. Die Auswahl wird auf dem Gerät gespeichert. Referenzkurse haben keine künstlich ergänzten Tagesänderungen. Sie können im Depot angezeigt werden, lösen keine Kursalarme aus und ersetzen keine Umrechnungskurse des Depots. Bereits zwischengespeicherte Werte bleiben bis zur nächsten erfolgreichen Abfrage sichtbar.

Übersichtskurse werden in Gruppen von bis zu 15 Symbolen abgefragt. Für vollständige Balkendaten, Volumen und Alarme werden einzelne Kursverläufe mit begrenzter Parallelität geladen. Nach HTTP 429 oder 503 pausiert die App Abrufe pro Dienst. Die beiden Yahoo-Server teilen sich die Pause. Kurse und der Marktüberblick haben lokale Caches. Der zusätzliche Recherche-Cache im Arbeitsspeicher hält höchstens 24 Ergebnisse. Es gibt keine automatische Bestellung eines Datenabos.

## Einordnung der Kennzahlen

- **Marktbreite** verwendet die elf US-Sektor-ETFs, ohne den zusätzlichen Halbleiter-ETF. Die Tagesänderungen werden gleich gewichtet. Mindestens neun Kurse mit verwertbarer Änderung und höchstens 24 Stunden Alter sind für eine Einschätzung erforderlich. Zwei Drittel müssen im Plus bzw. Minus liegen und der Mittelwert muss dazu passen. Andernfalls gilt der Markt als gemischt. Das ist eine Stichprobe, keine marktweite Aktienzählung.
- **Trendwert** verwendet mindestens 22 zeitlich geordnete Schlusskurse des gewählten Chartzeitraums. Je ein Punkt mit Vorzeichen für Kurs gegen EMA 20, Momentum über zehn Balken und RSI 14 über 55 oder unter 45. Ein nicht berechenbarer RSI entfällt. Der Wert beschreibt den beobachteten Zeitraum. Er liefert keine Kauf- oder Verkaufsempfehlung.
- **Ausreißer** werden anhand der letzten prozentualen Balkenrendite und der 20 vorherigen Renditen ermittelt. Ein Betrag des z-Werts ab 3 ist auffällig. Ohne messbare Streuung bleibt der z-Wert leer. Der letzte Balken kann noch laufen.
- **Vergleiche** verwenden den ersten und letzten gemeinsamen Datenpunkt. Der Abstand der Kursrenditen wird in Prozentpunkten gezeigt. Tracking Error entspricht der Stichproben-Standardabweichung der täglichen Renditedifferenzen mal √252. Korrelationen setzen gemeinsame Kurstage und von null verschiedene Streuung voraus.
- **Depotstreuung** ist der Kehrwert der Summe quadrierter Marktwertgewichte nach Symbol. Ohne vollständige Positionswerte entfällt die Kennzahl. Historische Risikomaße verwenden die heutigen Gewichte und Kurse in lokaler Währung. Cash, Steuern, Kosten und künftige Wechselkurse werden nicht simuliert.
- **Unternehmensdaten und Nachrichten** hängen von der Freigabe durch Yahoo ab. Der Ton einer Überschrift wird lokal aus einem kleinen deutschen und englischen Wortschatz geschätzt. Die Treffer werden angezeigt. Ohne passende Wörter oder bei erkannten Verneinungen entfällt die Einschätzung. Sie berücksichtigt weder den Artikelinhalt noch Ironie. Ein Tipp auf die Meldung öffnet die HTTPS-Seite der Quelle.
- **Optionen** erscheinen im Chart des Basiswerts. Die Ansicht zeigt die gelieferte Laufzeit und je Seite bis zu zwölf Strikes, nach Nähe zum verfügbaren Basispreis ausgewählt. Fehlende Kurse bleiben leer. Es gibt keine Ausführung von Aufträgen.
- **Termine** sind geplante Veröffentlichungen. Quartalszahlen können als Zeitfenster vorliegen. Aus Vorjahresdaten abgeleitete Ex-Tage sind als erwartet gekennzeichnet. Die App liefert keine erfundenen Makroprognosen oder Konsenswerte.

## Technische Schnittstellen

`QuoteProvider` liefert eine partielle Symbolzuordnung. `QuoteChain` gibt nur offene Symbole weiter und lehnt unpassende Symbole oder ungültige Preise ab. `MarketStudy<T>` nimmt eine Balkenliste und eine Zeitgrenze in Epochensekunden entgegen. `TrendStudy` verwirft spätere Balken. Für eine spätere historische Auswertung müssen Aufrufer ausschließlich zum jeweiligen Zeitpunkt bereits abgeschlossene Balken übergeben. Weder Bot noch Livehandel sind aktiviert.

Neue Darstellungseinstellungen, Recherche und Filter bleiben lokal. Zeichnungen verwenden die bestehenden Typen H, T, R, F und N im PowerShell-Format. Die Supabase-Synchronisierung behält Schema 43 und die bisherigen Zustimmungsregeln.
