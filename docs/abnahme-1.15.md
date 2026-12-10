# Programm- und Geräteabnahme für Android 1.15

## Katalog und Einstiege

Der Vertragsabgleich gegen den TitanOS-Server prüft 22 Systemziele im Web-Desktop, 29 Sitzungsrouten und 13 Wear-Berechtigungen. Die [Systemtabelle für 1.13](programm-matrix.md#systemprogramme) führt die einzelnen Ziele und zugehörigen Rollen auf. Der aktuelle Vergleich verwendet [TitanOS bei 909c38e](https://github.com/ra5on/TitanOS/tree/909c38e3d0fe148ebb80aefe3072c58d8422d933).

| Bestand | Wer bestimmt das Angebot? | Prüfung |
|---|---|---|
| Systemprogramme | Der NAS-Katalog, die Rolle und die eingeschalteten Dienste. Apps, Suche, Home/Dock und Arbeitsplatz verwenden die vorhandenen Programmkennungen. | Vertragsabgleich über alle 22 Kennungen. Regressionstests für die Suche mit eingeschränkter Rolle und abgeschalteten Diensten. Ein Einzelstart jeder System-Unterseite auf jeder Displaygröße steht aus. |
| Kyce | Eigener Android-Einstieg beim Dienst `kyceApp`. Der aktuelle Web-Desktop blendet Kyce aus. | Der Android-Begleiter bleibt erreichbar. [Web-Sichtbarkeit](https://github.com/ra5on/TitanOS/blob/909c38e3d0fe148ebb80aefe3072c58d8422d933/web/src/lib/kyce/visible.ts) |
| Persönliche Docker-Apps | `GET /api/v1/apps/mine` liefert die diesem Konto zugänglichen Installationen. Die Fernansicht läuft auf dem gekoppelten NAS. | Das Testkonto erhielt eine leere Liste. Katalog- und Fernansichtverträge wurden mit synthetischen Modellen geprüft. Einen laufenden Container haben wir in dieser Abnahme nicht bedient. |
| Nod | Besitzer oder Administratoren aktivieren „Eigener Nod“ für ein bestimmtes Konto. Der NAS-Katalog liefert dessen persönliche Installation. | Eigener Abgleich mit TitanOS 2.01, siehe „Nod je Konto“. |
| Installierte Web-Apps | `GET /api/v1/webapps` des direkt gekoppelten NAS mit Status, Version, Vertrauensstatus und Dateitypen. | 14 installierte, bereite Pakete auf zwei isolierten NAS-Ständen. Die folgenden Bedienwege liefen am regulär gekoppelten Labor-NAS bei [f6114ad](https://github.com/ra5on/TitanOS/tree/f6114addb58c5e098cb9737d8d1de543217015df). Auf 909c38e wurde das Katalogergebnis unabhängig überprüft. |
| Web-App eines entfernten Cluster-Knotens | Die Office-Dateisitzung benötigt die direkte Kopplung mit dem Knoten. | App-Liste, Suche und Arbeitsplatz bieten die NAS-Auswahl an. Dort kann eine vorhandene Kopplung gewählt oder die normale Kopplung gestartet werden. Melden zwei NAS denselben Hostnamen und denselben Kontonamen, zeigt die Auswahl eine unterscheidbare gekoppelte Adresse an, sofern vorhanden. |

## Nod je Konto

TitanOS hat Nod mit 1.98 wieder aufgenommen. Auf [NAS-Stand 2080226](https://github.com/ra5on/TitanOS/blob/20802269d10b1b9f8b4ff039ba752d165d2d7568/docs/NOD.md) liefert `GET /api/v1/apps/mine` dem angemeldeten Konto seinen Nod mit Titel `Nod`, `stream=nod` und dem Namen `nod-<Kontokennung>`. Der NAS-Server entscheidet über die Listung und prüft das Recht für die Fernansicht beim Verbindungsaufbau und während der Sitzung. Die Desktop-Schlüssel aus TitanOS 2.01 sind für Nods eigenständige Desktop-App vorgesehen. [Katalog](https://github.com/ra5on/TitanOS/blob/20802269d10b1b9f8b4ff039ba752d165d2d7568/backend/internal/api/app_access.go#L299) · [Kontoauswahl](https://github.com/ra5on/TitanOS/blob/20802269d10b1b9f8b4ff039ba752d165d2d7568/backend/internal/api/nod.go#L404) · [Fernansicht](https://github.com/ra5on/TitanOS/blob/20802269d10b1b9f8b4ff039ba752d165d2d7568/backend/internal/api/viewer.go#L171)

| Android-Einstieg | Laufender, vom NAS gelisteter Nod | Beleg |
|---|---|---|
| Start und Dock | Im Raster nach der persönlichen Anordnung, sofern sichtbar. Im bearbeitbaren Dock anheftbar. | Rastertest mit persönlicher Nod-Kennung, eigener Docktest für dynamische Programme. |
| Apps | Unter „Alle“ und „Docker-Apps“ als persönliches Programm. Bei gesperrtem Konto, fehlgeschlagenem Start, Stillstand, Start, Installation oder Update wird der vom NAS gemeldete Zustand angezeigt. | Compose-Test für Konto ohne Docker-Verwaltung und für die Verwaltungsansicht. Ein Klick auf den laufenden Eintrag liefert seine persönliche Programmkennung. |
| Schnell finden | Der Katalog des ausgewählten NAS liefert den Treffer „Nod“ mit derselben persönlichen Programmkennung. | Codepfad `loadPaletteDynamic` und `openPaletteEntry`. Ein Suchklick mit echter Nod-Instanz ist offen. |
| Arbeitsplatz | Im Programmmenü unter „Docker“. Das Fenster öffnet die native Fernansicht für die Kennung der Installation. | Arbeitsplatz-Katalog und Android-Fernansichtsclient mit synthetischer Gegenstelle geprüft. |

Der authentifizierte Abruf am isolierten Entwicklungs-NAS mit einem neu angelegten Testkonto ergab HTTP 200 für `/apps/mine` und `/nod/mine`, null persönliche Apps und keine Nod-Instanz. Der Entwicklungsmodus startet keine Nod-Container. Es gab dort keinen echten Nod zum Öffnen und keinen Bild- oder Eingabenachweis über den echten Nod-Proxy. Der getrennte Android-Protokolltest verwendet einen synthetischen WebSocket-Server auf Loopback. Er liefert eine bekannte Bildkachel über `/api/v1/viewer/<persönliche Kennung>/stream`. [Entwicklungsmodus](https://github.com/ra5on/TitanOS/blob/20802269d10b1b9f8b4ff039ba752d165d2d7568/backend/cmd/titand/wiring_nod.go#L24)

## Office auf dem Fold-Emulator

Android 16 (API 36), Play-Systembild und emulierter Grafikadapter mit einer maximalen Texturseite von 4096 Pixeln. Alle 14 Einträge wurden über die Android-App geöffnet. Für Programme mit Dateizuordnung wurde eine konkrete Beispieldatei gewählt. Eigene Projektformate in dieser Tabelle belegen den Startversuch. Ohne gestarteten Editor ist keine Aussage über den Dateiimport möglich.

| Programm | Paket | Tatsächlicher Bedienweg und Ergebnis |
|---|---|---|
| T-Exel | 1.8.0 | XLSX geöffnet, in A2 den Wert 11 und in A3 die Formel `=A2*3` eingegeben. Nach Prozessneustart über Apps frisch geöffnet. Die unabhängig ausgelesene OOXML-Datei enthält 11, die Formel und das berechnete Ergebnis 33. |
| T-PDF | 1.8.0 | AcroForm-PDF geöffnet, das Formularfeld geändert, gespeichert und nach Prozessneustart über Apps frisch geöffnet. Der Feldwert war sichtbar und wurde unabhängig mit Poppler aus der gespeicherten PDF gelesen. Freies Bearbeiten von Seitentext wurde nicht geprüft. |
| T-Light | 1.7.0 | Die Begrüßungsseite erschien. Import und Bearbeitung einer Fotobibliothek wurden nicht geprüft. |
| T-Word | 1.8.0 | Mit gültiger DOCX vor der Bearbeitungsansicht am Grafiklimit gescheitert. Für den separaten Paketkandidaten siehe unten. |
| T-Deck | 1.8.0 | Mit einer LibreOffice-Präsentation (PPTX) vor der ersten Folie am Grafiklimit gescheitert. |
| T-Vector | 1.7.0 | Mit einer SVG vor der Zeichenfläche am Grafiklimit gescheitert. |
| T-CAD | 1.7.0 | DXF gewählt, Grafikfehler vor der Bearbeitung. |
| T-Fig | 1.7.0 | FIGCRAFT gewählt, Grafikfehler vor der Bearbeitung. |
| T-Film | 1.7.0 | FCPROJ gewählt, Grafikfehler vor der Bearbeitung. |
| T-Design | 1.7.0 | IDML gewählt, Grafikfehler vor der Bearbeitung. |
| T-Effect | 1.7.0 | ECPROJ gewählt, Grafikfehler vor der Bearbeitung. |
| T-Sound | 1.7.0 | WAV gewählt, Grafikfehler vor der Bearbeitung. |
| T-Texture | 1.7.0 | OBJ gewählt, Grafikfehler vor der Bearbeitung. |
| T-Material | 1.7.0 | SBS gewählt, Grafikfehler vor der Bearbeitung. |

T-Deck und T-Vector forderten sowohl beim regulären Einstieg als auch mit dem WebGL-Schalter des jeweiligen Office-Pakets eine maximale Texturseite von 8192 Pixeln. Der Adapter meldete in beiden Versuchen 4096. Der Fehler entstand auf der Seite des jeweiligen Editors. Der Android-Host bietet bei einem gemeldeten Grafikfehler einen Browser-Einstieg an. Dieser öffnet allein die Programmseite auf dem ausgewählten NAS. Browseranmeldung und Zertifikatsprüfung erfolgen im Browser. Ob der dortige Grafikadapter den Editor ausführen kann, hängt vom Gerät ab.

DOCX-Bearbeitung auf dem 4096-Pixel-Adapter benötigt ein angepasstes T-Word-Paket. Der eigene [Office-PR 14](https://github.com/ra5on/TitanOS-Office/pull/14) enthält die Korrektur. Der Labor-Editor verwendete die bytegleichen Programmdateien des PR-Artefakts bei Commit `8f0532c`. Er öffnete eine echte DOCX, speicherte den geänderten Text `Worttest115` und zeigte ihn nach Prozessneustart beim frischen Öffnen erneut. Unabhängig bestätigt in `word/document.xml`, SHA-256 der gespeicherten DOCX `59448cdc6fc2d8a429496efe26b030366af998ece9f94d96ceac9f2ca4f1c9d5`. In einem separaten Fold-Durchlauf blieb ein ungespeicherter DOCX-Text im halb geöffneten und geöffneten Zustand sichtbar. Beim Zuklappen übernahm Androids Sperrbildschirm. Der Speichernachweis stammt aus dem separaten Schreibdurchlauf. Das Android-Paket enthält keine Office-Binärdateien. Für die anderen oben genannten Grafikfehler wurde kein angepasster Office-Build geprüft.

## Weiterarbeiten, Display und Eingabe

- Auf dem Fold wurde in Dateien ein Text bearbeitet, ohne ihn ans NAS zu speichern. Nach App-Neustart zeigte „Weiterarbeiten“ sowohl den Entwurf als auch die zuletzt geöffnete Arbeitsmappe. Das erneute Öffnen stellte den vollständigen Entwurf einschließlich der per externer Tastatureingabe ergänzten Zeichen wieder her. Die ursprüngliche Textdatei auf dem NAS blieb bei ihrem ursprünglichen Inhalt. Nach dem Wechsel in ein zweites regulär gekoppeltes Laborprofil hatte dessen leere Startseite keinen Verlauf des ersten Profils.
- Auf dem emulierten Außendisplay (1080 × 2092), bei halb geöffnetem Fold und auf der Innenseite blieb die laufende Editor-Aufgabe mit ihrer ungespeicherten Eingabe erhalten. Nach dem Entfernen einer virtuellen Zusatzanzeige (1600 × 1000) war dieselbe Aufgabe mit fokussiertem Textfeld wieder auf dem Fold sichtbar. Wenn das System nach einem Displaywechsel „Swipe up to continue“ anzeigte, wurde normal gewischt. Maus und Tastatur konnten den vorhandenen Entwurf ergänzen.
- Android meldete TitanOS und Einstellungen gleichzeitig als sichtbare Aufgaben im geteilten Fenster. Beim Auswählen der TitanOS-Hälfte blieb der Entwurf lesbar. Der Test wählte die TitanOS-Hälfte mit einem Mausklick knapp links vom Textfeld. Danach lag der Fokus außerhalb des Feldes. Auch nach Rückkehr auf die natürliche Innengröße von 2208 × 1840 blieb der Entwurf erhalten.
- Alle Display-Ergebnisse stammen von einem Emulator. Die Prüfung umfasst weder ein physisches Fold noch einen über USB-C angeschlossenen Monitor oder eine Bluetooth-Tastatur.

## Installationskanäle

Der In-App-Weg wurde bereits mit einer installierten GitHub-Testfassung von 1.14 und einem neueren, gleich test-signierten Paket am Einstieg „Über die App“ geprüft. Android erlaubte dieser Quelle auf dem isolierten Testgerät keine Paketinstallation. Der Test endete dort vor einer Paketinstaller-Sitzung. Ein vollständiges In-App-Upgrade und der Datenerhalt über genau diesen Installerpfad sind offen. Die Play-Variante verwendet ihren eigenen Updateweg. Ein Update mit echten Release-APKs setzt die Veröffentlichung im signierten GitHub-Kanal voraus.
