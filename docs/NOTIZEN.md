# Notizen auf Android

Die Android-App zeigt Notizen unter „Apps“, auf dem Startbildschirm und am
Arbeitsplatz an, wenn die vorhandene NAS-Kopplung sie für dieses Konto meldet.
Die App richtet Notizen nicht am NAS ein. (Nod gab es bis 1.10; TitanOS 1.92
hat ihn entfernt, die App seit 1.11 auch.)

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

Die Änderungen setzen kein NAS-Update zusätzlich zu TitanOS 1.71 voraus.
Zum Testen ein eigenes Konto mit installierten Notizen verwenden, mit einem zweiten Konto die Trennung prüfen.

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
