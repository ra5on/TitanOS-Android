# Persönlicher Nod

Die TitanOS-App fragt `GET /api/v1/nod/mine` mit der vorhandenen Gerätesitzung ab. Ist der Nod des aktuellen Kontos bereit, fordert „Nod öffnen“ über `POST /api/v1/apps/{app}/window` einen kurzlebigen Einmalpass an. Nur der gemeldete HTTPS-Ursprung darf diesen Pass erhalten. Der App-Proxy prüft den Zugriff und setzt den eigenen Nod-Cookie; die App erhält nicht Nods Bearer-Token. Die App richtet keine anderen Konten ein und verändert die Nod-Konfiguration am NAS nicht.

Die eingebettete Ansicht setzt einen erreichbaren HTTPS-App-Namen und ein von Android WebView akzeptiertes Zertifikat voraus. Sie umgeht keine Zertifikatsprüfung. „Im Browser öffnen“ öffnet nur die HTTPS-Adresse ohne Pass. Mit einer eigenen TitanOS-CA kann deshalb ein separat vertrauender Browser und die dortige TitanOS-Anmeldung nötig sein. Die TitanOS-Fernansicht ist kein Ersatz für einen direkt erreichbaren Nod-Namen.

`./gradlew :feature-nod:testDebugUnitTest :feature-nod:lintDebug` prüft die Kontoabfrage, den Ticket-Aufruf und die begrenzten URLs. Der UI-Test verwendet einen Testserver und Robolectrics WebView; ein installierter Nod, seine Modellantworten und seine Live-Streams werden dadurch nicht geprüft.
