# Notizen und Nod auf Android

Die Android-App zeigt beide Programme unter „Apps“, auf dem Startbildschirm und
am Arbeitsplatz an, wenn die vorhandene NAS-Kopplung sie für dieses Konto
meldet. Es sind zwei getrennte Programme; Nod ersetzt nicht den eingebauten
KI-Agenten. Die App richtet weder Notizen noch Nod am NAS ein.

- **Notizen:** Sichtbar, wenn das NAS `/services/state` mit `notes: true`
  beantwortet. Die App nutzt die vorhandene Notizen-Schnittstelle für eigene
  und geteilte Notizen, Ordner, Volltextsuche, Anlegen, Textbearbeitung,
  Kontrollkästchen und das Speichern unverschlüsselter Anhänge über die
  Android-Dateiauswahl. Sie speichert Notiztext nicht in App-Dateien. Der
  Server entscheidet über Schreibrechte und prüft beim Speichern die
  Versionsnummer. Bei einem Konflikt bleibt der Entwurf in der geöffneten
  Ansicht. Verschlüsselte Notizen und spezielle Blöcke (z. B. Zeichnungen,
  Rechner, PDF-Ausschnitte und Präsentationen) bleiben vollständig im
  Browser. Weitergeleitete Cluster-Zugriffe können serverseitig abgelehnt
  werden; dann die Kopplung zum jeweiligen NAS verwenden.
- **Nod:** Sichtbar, wenn `/nod/mine` dem gekoppelten Konto eine eigene
  Instanz meldet. Bei laufendem Nod verwendet Android den kurzlebigen
  Einmalzugang der TitanOS-App-Freigabe. Die App übernimmt das vorhandene
  Nod-Programm, nicht dessen Einrichtung oder Verwaltung. Der HTTPS-Name
  der App muss erreichbar sein und Android muss dem Zertifikat vertrauen.
  Die Browser-Option benutzt ausschließlich die öffentliche HTTPS-Adresse
  ohne Einmalzugang und kann eine Anmeldung erfordern. Es gibt keine
  TitanOS-Fernansicht für Nod.

Die Änderungen setzen kein NAS-Update zusätzlich zu TitanOS 1.71 voraus.
Zum Testen ein eigenes Konto mit installierten Notizen und eigenem Nod
verwenden, mit einem zweiten Konto die Trennung prüfen.

## Auf dem Pixel testen

Im Android-Dialog den angeschlossenen Bildschirm **erweitern**, nicht spiegeln.
TitanOS auf dem externen Desktop öffnen, falls nötig maximieren. Der
Arbeitsplatz erscheint im Automatikmodus ab 900 dp auf einem externen
Bildschirm; alternativ in den App-Einstellungen „Arbeitsplatz“ → „Immer“.

Für eigene Docker-/Web-Apps das eigene Dock statt der Standard-Navigationsleiste
auswählen. Ein Programm lange drücken, ins Dock ziehen und dort umsortieren.
Beim Lösen eines Eintrags bleibt die App auf dem NAS unangetastet. Die Deckkraft
des Handy-Docks lässt sich unter „Startbildschirm und Dock“ einstellen; der
Arbeitsplatz hat dafür seine eigene Dock-Einstellung.
