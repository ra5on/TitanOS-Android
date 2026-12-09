# Programme und Dateiformate in Android 1.13

Vergleichsstand ist [TitanOS 1.94.0](https://github.com/ra5on/TitanOS/tree/16a6dbfa6049bde29230366d1543c0a7b6b8774f). Die Listen beschreiben das Angebot dieses Stands. Bei jeder Verbindung entscheiden die Antworten des ausgewählten NAS und die Rechte des Kontos über die tatsächlich sichtbaren Programme.

## Systemprogramme

Android gleicht die 22 Einträge in der CI mit dem [Web-Desktop](https://github.com/ra5on/TitanOS/blob/16a6dbfa6049bde29230366d1543c0a7b6b8774f/web/src/lib/desktop/apps.ts) ab. Ein freigeschaltetes Programm erscheint in Apps, Suche und Arbeitsplatz. Home und Dock können es aus demselben Bestand anheften. Unterseiten prüfen zusätzlich die Rechte am NAS.

| Programm | Web-Ziel | Rolle und Schalter | Android-Ziel |
|---|---|---|---|
| Dateien | `/files` | angemeldetes Konto | native Ansicht |
| Freigaben | `/shares` | Inhaber / Admin | native Ansicht |
| Speicher | `/storage` | Inhaber / Admin | native Ansicht |
| Docker | `/docker` | Inhaber / Admin, Dienstschalter `docker` | native Ansicht |
| Virtuelle Maschinen | `/vms` | Inhaber / Admin, Dienstschalter `vms` | native Ansicht |
| LXC | `/lxc` | Inhaber / Admin, Dienstschalter `lxc` | native Ansicht |
| App-Center | `/apps` | Inhaber / Admin | Docker › Katalog |
| Sicherung | `/settings/backups` | Inhaber / Admin | Einstellungen › Sicherungen |
| Kamera / NVR | `/nvr` | angemeldetes Konto, Inhalte nach Kamerafreigaben | native Ansicht |
| Mail | `/mail` | angemeldetes Konto, persönlicher Zugriff auf Mail | native Ansicht |
| Kalender | `/calendar` | angemeldetes Konto, persönlicher Zugriff auf Kalender | native Ansicht |
| Kontakte | `/contacts` | angemeldetes Konto, persönlicher Zugriff auf Kontakte | native Ansicht |
| Notizen | `/notizen` | angemeldetes Konto, persönlicher Zugriff auf Notizen | native Ansicht |
| Kyce | `/kyce` | angemeldetes Konto, Dienstschalter `kyceApp` | separate Kyce-App oder Kyce-Seite des gekoppelten NAS |
| Monitor | `/tools/taskmanager` | Inhaber / Admin | Werkzeuge › Taskmanager |
| Protokolle | `/tools/logs` | Inhaber / Admin | Werkzeuge › Protokolle |
| Aufgabenplaner | `/tools/scripts` | Inhaber / Admin | Werkzeuge › Skripte |
| Terminal | `/terminal` | Inhaber / Admin | native Ansicht |
| Benutzer | `/users` | Inhaber / Admin | native Ansicht |
| Sicherheit | `/settings/firewall` | Inhaber / Admin | Einstellungen › Firewall |
| Mein Konto | `/account` | angemeldetes Konto | native Ansicht |
| Einstellungen | `/settings` | angemeldetes Konto | native Ansicht |

Die alte Desktop-Kennung `agent` bezeichnet im aktuellen Web-Desktop Kyce. Die separate Kyce-App bleibt ein eigener Einstieg. Alte Agent- und Nod-Programme werden nicht installiert. Android ergänzt Fotos, Mitteilungen und die lokalen Geräteeinstellungen.

## Web- und Office-Programme

Die App liest Installation, Version, Status und Dateitypen über `GET /api/v1/webapps`. Dokumente werden nur an einen bestätigten, vertrauenswürdigen Editor des ausgewählten NAS übergeben. Neu anlegen setzt einen schreibbaren Ordner voraus. Eine angebotene Endung allein belegt weder einen verlustfreien Export noch eine Schreibfunktion. [Serverkatalog](https://github.com/ra5on/TitanOS/blob/16a6dbfa6049bde29230366d1543c0a7b6b8774f/backend/internal/webapps/catalog.json)

| Programm | Paket | Vom NAS angebotene Öffnungsformate | Neuer-Datei-Einstieg in Android |
|---|---|---|---|
| T-Word | 1.8.0 | docx, doc, odt, rtf | neues Dokument |
| T-PDF | 1.8.0 | pdf | vorhandene Datei wählen |
| T-Exel | 1.8.0 | xlsx, xls, ods, csv | leere XLSX |
| T-Deck | 1.8.0 | pptx, potx, ppsx | vorhandene Datei wählen |
| T-CAD | 1.7.0 | dxf | vorhandene Datei wählen |
| T-Fig | 1.7.0 | figcraft | vorhandene Datei wählen |
| T-Film | 1.7.0 | fcproj | vorhandene Datei wählen |
| T-Light | 1.7.0 | ohne Dateizuordnung | Eigenständiges Werkzeug |
| T-Vector | 1.7.0 | svg, ai | vorhandene Datei wählen |
| T-Design | 1.7.0 | designcraft, idml | vorhandene Datei wählen |
| T-Effect | 1.7.0 | ecproj | vorhandene Datei wählen |
| T-Sound | 1.7.0 | scraftz, wav | vorhandene Datei wählen |
| T-Texture | 1.7.0 | tcraft, obj, glb, gltf, fbx, stl | vorhandene Datei wählen |
| T-Material | 1.7.0 | sbs | vorhandene Datei wählen |

Die 14 Vorgängerkennungen im Serverkatalog verweisen auf Nachfolger und erhalten keine zweite Kachel. Eine installierte Web-App auf einem entfernten Cluster-Knoten erfordert eine direkte Kopplung mit diesem NAS.

## Geprüfte Dokumentwege

Die folgenden Prüfungen liefen mit einer regulär gekoppelten Android-App und einem isolierten TitanOS 1.94.0 mit synthetischem Konto. Das Labor-NAS installierte alle 14 aktuellen Programme mit den hinterlegten Größen und SHA-256-Werten. Ein separater Prüflauf verwendete ausschließlich für T-Word den ausdrücklich gekennzeichneten Office-PR-Kandidaten.

| Programm und Format | Bedienweg und Ergebnis |
|---|---|
| T-Exel 1.8.0, XLSX | Über Apps im Testvolume neu angelegt. A1 enthielt 7, A2 die Formel =A1*6. Nach Speichern und Schließen öffnete Dateien die Arbeitsmappe erneut. Das gespeicherte OOXML enthielt Zellwert, Formel und Ergebnis 42. |
| T-PDF 1.8.0, PDF | Vorhandene einseitige Labor-PDF über Apps und Ordnerauswahl geöffnet. Der Seiteninhalt war lesbar. PDF-Schreiben wurde nicht geprüft. |
| T-Word 1.8.0, DOCX | Zwei API-36-Emulatoren mit 4096 Pixel maximaler Texturseite meldeten den Startfehler bereits vor der Dokumentanlage. Der getrennte [Office-Kandidat](https://github.com/ra5on/TitanOS-Office/pull/14) wird unabhängig vom Android-Paket gebaut. |
| T-Word, Office-PR 14, DOCX | Vorhandenes LibreOffice-Dokument über Dateien geöffnet, Text ergänzt, gespeichert und nach einem App-Neustart wieder geöffnet. Unabhängig im Testvolume bestätigt. Auf dem Fold-Emulator über Apps ein leeres Dokument angelegt. Der ungesicherte Text überstand Zu- und Aufklappen. Nach dem Speichern enthielt word/document.xml genau den eingegebenen Text. Der verwendete Wasm-Build stammt aus [Office-PR 14](https://github.com/ra5on/TitanOS-Office/pull/14). Er ist kein Bestandteil des Android-Pakets. |
| T-Light 1.7.0 | Über Apps gestartet. Die Android-WebView lieferte das Wasm-Modul mit einem einzelnen Inhaltstyp application/wasm aus. T-Light erreichte seine Begrüßungsseite. Eine Fotobibliothek wurde nicht bearbeitet. |
| T-Deck 1.8.0, PPTX | Apps und Ordnerauswahl übergaben die Testpräsentation. Die veröffentlichte Version brach auf dem 4096-Pixel-Adapter vor der Folienanzeige ab. Lesen und Schreiben auf diesem Gerät offen. |
| T-Vector 1.7.0, SVG | Der Editor erhielt die ausgewählte SVG-Datei. Der Renderer meldete auf dem 4096-Pixel-Adapter denselben Startfehler. Für diesen Adapter ist kein Schreibnachweis vorhanden. |
| Dateien, Text | Ohne Netz bearbeitet, App-Prozess beendet und Entwurf wieder geöffnet. Nach einer parallelen NAS-Änderung behielt „Beide Fassungen behalten“ zwei Dateien. Beide Inhalte wurden direkt im Testvolume geprüft. |

Für T-CAD, T-Fig, T-Film, T-Design, T-Effect, T-Sound, T-Texture und T-Material wurde der Installationsstatus im laufenden NAS-Katalog geprüft. Dateiimport, Bearbeitung und Export dieser acht Programme sowie die weiteren angebotenen Altformate bleiben ungeprüft. Office-Dokumente wurden online bearbeitet.

## Displays und Eingabe

Der Texteditor behielt sein Dokument beim Wechsel zwischen den drei gemeldeten Fold-Zuständen. Auf dem simulierten Großbildschirm öffnete Strg+Leertaste den Launcher. Dateien und Fotos blieben beim Wechsel des aktiven Fensters und beim Resize geöffnet. Ein zusätzliches virtuelles Display nahm dieselbe Android-Activity auf. Drei Instrumentierungstests prüfen auf einer frischen Installation Navigation, Arbeitsplatzmenü und die Kombination aus sekundärer Maustaste und Tastatur. Alle Geräte waren Emulatoren.

## Docker-Programme

Die Quelle für den Launcher ist `GET /api/v1/apps/mine`. Der Server liefert nur freigegebene Installationen mit Weboberfläche oder Proxy-Adresse. Die Fernansicht kontaktiert dasselbe NAS und prüft das Konto erneut. Das Android-Gerät gibt keine NAS-Sitzung an Container-Webseiten weiter. Auf dem isolierten Test-NAS war kein Docker-Container installiert. [Serverseitige Freigabe](https://github.com/ra5on/TitanOS/blob/16a6dbfa6049bde29230366d1543c0a7b6b8774f/backend/internal/api/app_access.go)

Der [Vorlagenstand](https://github.com/ra5on/TitanOS-Apps/tree/b1df5f41baa7a560b5762097fd2da104d3ed57a2) enthält zusätzlich folgende Projekte. Die zweite Spalte gibt ausschließlich die im Compose-Quelltext deklarierte Weboberfläche an. Eine Freigabe muss auf dem jeweiligen NAS vorliegen. Eigene Compose-Programme können ebenfalls über die API erscheinen.

| Vorlage | Weboberfläche in Compose deklariert |
|---|---|
| AdGuard Home (`adguard`) | ja |
| Bambu Studio (`bambu-lab`) | ja |
| Cloudflare Tunnel (`cloudflare-tunnel`) | keine Angabe |
| ComfyUI (`comfyui`) | ja |
| ConvertX (`convertx`) | ja |
| DeepSeek Harness (`deepseek-harness`) | ja |
| ESPHome (`esphome`) | ja |
| Firefox (`firefox`) | ja |
| Frigate NVR (`frigate`) | ja |
| Grocy (`grocy`) | ja |
| Hermes Agent (`hermes-agent`) | ja |
| Immich (`immich`) | ja |
| JDownloader 2 (`jdownloader-2`) | ja |
| Jellyfin (`jellyfin`) | ja |
| Joplin Server (`joplin-server`) | ja |
| Matrix + Element (`matrix-element`) | ja |
| Mattermost (`mattermost`) | ja |
| Mealie (`mealie`) | ja |
| Minecraft Bedrock (`minecraft-bedrock`) | keine Angabe |
| Minecraft Java (`minecraft-java`) | keine Angabe |
| Eclipse Mosquitto (`mosquitto`) | keine Angabe |
| Music Assistant (`music-assistant`) | ja |
| n8n (`n8n`) | ja |
| Nextcloud + MariaDB (`nextcloud`) | ja |
| Node-RED (`node-red`) | ja |
| Ollama (`ollama`) | keine Angabe |
| PairDrop (`pairdrop`) | ja |
| Palworld (`palworld`) | keine Angabe |
| Paperless-ngx (`paperless-ngx`) | ja |
| Phonon (Sprachausgabe) (`phonon`) | keine Angabe |
| PhotoCraft (`photocraft`) | ja |
| Pi-hole (`pihole`) | ja |
| Piper (Wyoming) (`piper-wyoming`) | keine Angabe |
| Satisfactory (`satisfactory`) | keine Angabe |
| SearXNG (`searxng`) | ja |
| SolidCraft (`solidcraft`) | ja |
| Syncthing (`syncthing`) | ja |
| Terraria / tModLoader (`terraria`) | keine Angabe |
| Thunderbird (`thunderbird`) | ja |
| TitanOS-Agent (`titanos-agent`) | ja |
| Trilium Notes (`trilium`) | ja |
| Uptime Kuma (`uptime-kuma`) | ja |
| Valheim (`valheim`) | keine Angabe |
| Vaultwarden (`vaultwarden`) | ja |
| Whisper (Speaches) (`whisper`) | keine Angabe |
| Whisper (Wyoming) (`whisper-wyoming`) | keine Angabe |
| Zigbee2MQTT (`zigbee2mqtt`) | ja |
