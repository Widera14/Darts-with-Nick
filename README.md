# Oche Darts – Android-App mit Kamera-Erkennung

X01-Zähler (301/501/701, Double Out, Legs, 1–4 Spieler) für Android. Die Handykamera erkennt
geworfene Darts automatisch. Jeder Dart lässt sich per Tippen korrigieren.

## APK bauen lassen (ohne etwas zu installieren)

1. Auf <https://github.com> anmelden und oben rechts **+ → New repository** wählen.
   Name z. B. `oche-darts`, **Private** ist in Ordnung, dann **Create repository**.
2. Auf der leeren Repo-Seite auf **uploading an existing file** klicken.
3. Den **Inhalt** des Ordners `oche-android` (nicht den Ordner selbst) ins Browserfenster ziehen,
   also `app`, `.github`, `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `.gitignore`, `README.md`.
   Wichtig: Der Ordner `.github` muss mit hochgeladen werden, sonst wird nichts gebaut.
   Unten auf **Commit changes** klicken.
4. Oben auf den Reiter **Actions** gehen. Der Lauf „APK bauen“ startet automatisch und dauert etwa 5–8 Minuten.
5. Wenn er grün ist: Lauf anklicken, unten unter **Artifacts** `oche-darts-apk` herunterladen.
   Das ist eine ZIP-Datei mit `app-debug.apk` darin.
6. Die APK aufs Handy bringen (z. B. per Mail an dich selbst oder Google Drive) und antippen.
   Android fragt einmal, ob Installationen aus dieser Quelle erlaubt sind – zustimmen.

Ist der Lauf rot: Lauf anklicken → Schritt „Debug-APK bauen“ aufklappen und die Fehlermeldung kopieren.

## Aufbau am Board

- Handy **fest** montieren (Stativ, Halterung an der Wand). Jede Bewegung des Handys zerstört die Kalibrierung.
- Am besten seitlich neben oder schräg unter der Scheibe, 1–2 m entfernt, Querformat.
  Die Kamera sollte die Darts von der Seite sehen, nicht nur von hinten.
- Gleichmäßiges Licht, ideal ein Board-Ring-Licht. Schatten und flackernde Lampen stören.
- Die Kamera darf nicht den Werfer im Bild haben, nur die Scheibe.

## Kalibrieren

Startbildschirm → **Kalibrieren**. Ziehe die vier roten Punkte auf die **Außenkante des Doppelrings**,
jeweils mittig bei **20, 6, 3 und 11**. Das grüne Netz muss genau auf den Drähten liegen. **Speichern**.

## So funktioniert die Erkennung

Kein trainiertes KI-Modell, sondern klassische Bildverarbeitung:

1. Die App merkt sich ein Bild der Scheibe.
2. Nach jedem Wurf wartet sie, bis das Bild ruhig ist.
3. Sie vergleicht das neue Bild mit dem gemerkten. Der größte neue Fleck ist der Dart.
4. Entlang der Längsachse des Flecks gilt das schmalere Ende als Spitze.
5. Über die Kalibrierung wird die Spitze in Millimeter auf der Scheibe umgerechnet und daraus das Feld bestimmt.

Nach drei Darts (oder Bust/Checkout) wartet die App. Sobald du die Darts ziehst, geht es automatisch
zum nächsten Spieler. Zieh alle Darts in einem Zug und tritt dann zur Seite.

## Feineinstellung

- **Maske** (Schalter im Spiel) zeigt rot, was die App als Veränderung sieht. Damit findest du die richtigen Werte.
- **Schwelle**: Erkennt die App Darts nicht, verkleinern. Reagiert sie auf Licht oder Rauschen, vergrößern.
- **Mindestgröße**: Erkennt sie kleine Störungen als Dart, vergrößern.
- Falsch erkannt? Den Dart oben antippen und korrigieren. Nicht erkannt (z. B. Abpraller)? **Dart von Hand eingeben**.
- **Auto** aus = reine Handeingabe.

## Grenzen dieser Version

- Mit einer Kamera verdecken sich Darts manchmal gegenseitig. Dann wird die Spitze falsch geschätzt.
- Nur X01. Cricket und Trainingsspiele kommen später.
- Ein KI-Modell (z. B. YOLO-Keypoints auf dem DeepDarts-Datensatz) kann die Spitzenerkennung später ersetzen,
  die übrige App bleibt gleich.

## Projektstruktur

| Datei | Inhalt |
|---|---|
| `FrameAnalyzer.kt` | Kamera-Bilder (YUV) → halbe Auflösung, Graustufen, aufrecht gedreht |
| `DartDetector.kt` | Ruhe-Erkennung, Differenzbild, Fleck, Spitze, Punktzahl |
| `Homography.kt` | Umrechnung Kamerabild ↔ Scheibe aus 4 Punkten |
| `Board.kt` | Maße der Scheibe, Feldbestimmung, Checkout-Wege |
| `X01.kt` | Spielregeln; Zustand wird aus der Aktionsliste neu berechnet (Rückgängig/Korrektur) |
| `DartsViewModel.kt` | Verbindet Kamera, Erkennung, Spiel und Sprachausgabe |
| `Ui.kt` | Oberfläche (Jetpack Compose) |
