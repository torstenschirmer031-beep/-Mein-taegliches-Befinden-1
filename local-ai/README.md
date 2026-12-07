# Version 2.0 – lokale KI (Entwicklungs- und Prüfstand)

Die bisherige regelbasierte Generierung wird vollständig ersetzt. Qwen2.5-1.5B-Instruct Q4_K_M (Apache 2.0) verarbeitet die Angaben über llama.cpp b6000 lokal. Es wird keine Eingabe an einen Server geschickt. Die Android-App hat keine INTERNET-Berechtigung. Die Modellsuche bzw. der einmalige Download im Browser ist getrennt von der Notizverarbeitung. Modellgröße 1.117.320.736 Bytes. Import in den privaten Speicher; mindestens 1,2 GB zusätzlicher freier Speicher, während des Imports müssen Original und Kopie Platz haben. Nur ARM64, ab Android 8 (Kompatibilität muss am Gerät geprüft werden). Kein Fallback auf Schablonen. Die Modellantwort wird auf vollständige Endzeichen, Ich-Bezug und maximal 500 UTF-16-Zeichen geprüft. Bei ungültiger Ausgabe bis zu zwei erneute Versuche. Keine stillschweigende Kürzung. Keine Garantie für semantische Vollständigkeit oder Fehlerfreiheit.

50 synthetische Testfälle: dieselbe native Engine und dasselbe Modell auf Linux, keine persönlichen Tagebuchdaten. JSON-Bericht enthält jede tatsächlich erzeugte Ausgabe. Die automatisierte Prüfung zählt Zeichen, prüft Formalia und wesentliche Begriffe; sie ersetzt keine menschliche Prüfung der acht Qualitätskriterien. Ein Test-APK-Artefakt darf nicht mit einer freigegebenen, qualitätsgeprüften APK verwechselt werden. Native Android-Geräteprüfung und semantische Abnahme offen.

Modell: https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF
Engine: https://github.com/ggml-org/llama.cpp/tree/b6000
