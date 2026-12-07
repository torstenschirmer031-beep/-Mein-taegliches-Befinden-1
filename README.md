# Mein tägliches Befinden 3.0

Android-Tagebuch mit lokaler Formulierung deutscher Einträge durch Gemma 3 1B IT und Google LiteRT-LM 0.16.1. Die App hat keine Internetberechtigung. Der Modell-Download öffnet den Browser. Die optionale Spracheingabe verwendet den Android-Sprachdienst und fordert Offlinebetrieb an. Je nach Gerätekonfiguration kann dieser Dienst eine Verbindung nutzen.

## Modell einrichten

1. Im Browser die [Gemma-Modellseite](https://huggingface.co/litert-community/Gemma3-1B-IT) öffnen. Für den Download sind ein Hugging-Face-Konto und akzeptierte Gemma-Lizenzbedingungen erforderlich.
2. Die Datei `gemma3-1b-it-int4.litertlm` (584.417.280 Bytes) herunterladen. Diese Variante ist für GPU und CPU vorgesehen. Rund 650 MB zusätzlicher freier Speicher werden beim Import benötigt. Download und App-Kopie belegen getrennt Speicher.
3. In der App „Modell importieren“ wählen. Die Datei wird in den privaten App-Speicher kopiert. LiteRT-LM muss sie erfolgreich laden, bevor sie ein bestehendes Modell ersetzt. Die App prüft Container und Ladefähigkeit. Die Modellidentität ergibt sich aus der Quelle der Datei.

Die Engine verwendet zuerst die GPU und wechselt bei einem Laufzeitfehler zur CPU. Sie bleibt bis zum Ende der Activity oder Modellwechsel geladen. Jede Generierung beginnt mit einer neuen Konversation. Die Anzeige nennt Phase und verstrichene Sekunden. Abbruch stoppt laufende Inferenz über LiteRT-LM. Eine laufende native Modellinitialisierung kann erst nach ihrer Rückkehr verworfen werden. Das Abbruchsignal wird je Generierungsversuch nach spätestens 180 Sekunden angefordert. Die 34,4 Sekunden auf dem Xiaomi mit Google AI Edge Gallery sind ein Vergleichswert, keine Messung dieser App.

Die App übernimmt nur einen abgeschlossenen Entwurf in Ich-Perspektive mit höchstens 500 UTF-16-Zeicheneinheiten einschließlich Leerzeichen. Ein Emoji kann zwei Einheiten belegen. Bei ungültiger Ausgabe versucht die App einmal, kürzer oder anders zu formulieren. Inhaltstreue, Vollständigkeit und Stil müssen am tatsächlich erzeugten Text beurteilt werden.

## Kostenlos und lokal bauen

JDK 17 oder 21, Gradle 8.13 und Android SDK Platform 35 mit Build Tools 35.0.0. Zielgeräte ab Android 8 mit ARM64 oder x86-64. GPU-Verfügbarkeit hängt von Treiber und Gerät ab. Keine NDK-Installation erforderlich.

```sh
gradle :app:assembleDebug
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose app/build/outputs/apk/debug/app-debug.apk
```

Die Debug-APK ist mit einem Debug-Zertifikat signiert. Ein Update über eine bestehende APK setzt dieselbe Signatur voraus. Vor einem Wechsel der Signatur eine verschlüsselte Sicherungsdatei aus der bisherigen App exportieren. Das Paket `de.befinden.tagebuch` und das Tagebuchformat bleiben erhalten.

## Tests

```sh
node quality/check.cjs prepare
python3 tests/ui_test.py
GEMMA_MODEL=/absoluter/pfad/gemma3-1b-it-int4.litertlm gradle :quality:run
node quality/check.cjs report
```

Der Browser-Smoke-Test benötigt Python Playwright mit installiertem Chromium. Er simuliert die Android-Bridge. Die 50 Modellfälle laufen mit der Desktop-Ausgabe derselben LiteRT-LM-Version und dem gleichen Formulierungsmodul auf der CPU. Der Bericht enthält Ausgaben, Dauer, Form- und Stichwortprüfung sowie konkrete Hinweise für die manuelle Beurteilung. Stichwörter allein belegen weder Vollständigkeit noch das korrekte Verständnis von Verneinungen, Zeitangaben und Ursachen.

Der mitgelieferte Workflow lässt sich im öffentlichen Repository manuell auf Standard-Runnern starten. Der optionale Modelljob braucht ein Repository-Secret `HF_TOKEN` mit freigeschaltetem Gemma-Lesezugriff. Er lädt die Gewichte herunter und führt die Inferenz auf dem Runner aus. Auf Android sind Modellimport, GPU, CPU-Fallback, Abbruch, Speicherverbrauch und Wiederverwendung gesondert zu prüfen.

Der Ausgangsstand von Version 2.1 ist Git-Commit `f489e0c1021fe73e6be79d1b79848c9a9ab4a7b4`.
