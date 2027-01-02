<p align="center">
  <img src="docs/icon.png" width="112" alt="Sound Downloader App-Symbol">
</p>

<h1 align="center">Sound Downloader</h1>

<p align="center">
  <b>Lädt alle Klänge von Freesound, BigSoundBank und OpenGameArt aus einer vorbereiteten Liste</b><br>
  HTML-Listen · Drei Anbieter · Download im Hintergrund · ZIP und Quellen
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: Apache-2.0" src="https://img.shields.io/badge/License-Apache--2.0-blue"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3DDC84">
  <a href="../../releases/latest"><img alt="Version 4.0" src="https://img.shields.io/badge/Version-4.0-success"></a>
  <img alt="Internet: Freesound, BigSoundBank and OpenGameArt only" src="https://img.shields.io/badge/Internet-Freesound%2C%20BigSoundBank%20%26%20OpenGameArt%20only-lightgrey">
</p>

<p align="center">
  <a href="README.md">English</a> ·
  <a href="README.fr.md">Français</a> ·
  <b>Deutsch</b> ·
  <a href="README.ru.md">Русский</a> ·
  <a href="README.zh.md">中文</a> ·
  <a href="README.hi.md">हिन्दी</a>
</p>

---

Sound Downloader liest eine HTML-Seite mit Links zu Klängen auf [Freesound](https://freesound.org),
[BigSoundBank](https://bigsoundbank.com) und [OpenGameArt](https://opengameart.org), lädt alle Klänge herunter und
sortiert die Dateien in Ordner. Bei Freesound und BigSoundBank nutzt sie deine eigenen Konten. Das hilft, wenn ein Film, ein Spiel oder ein Podcast mehrere Dutzend Klänge aus einer
vorbereiteten Liste braucht.

**Download:** Die APK liegt auf der [Release-Seite](../../releases/latest). Benötigt Android 10 oder neuer.

<p align="center">
  <img src="docs/screenshots/de/list.png" width="24%" alt="Geladene Liste mit Rubriken">
  <img src="docs/screenshots/de/progress.png" width="24%" alt="Laufender Download">
  <img src="docs/screenshots/de/bank-step.png" width="24%" alt="Der eine Schritt für BigSoundBank">
  <img src="docs/screenshots/de/progress-dark.png" width="24%" alt="Download im dunklen Design">
</p>

## Funktionen

- **Liest Listen.** Überschriften werden zu Rubriken. Beschreibung, Urheber, Größe und Lizenz stehen neben
  jedem Klang. Text- und Markdown-Dateien mit Links gehen auch.
- **Meldet sich bei Freesound und BigSoundBank an;** OpenGameArt braucht kein Konto. Unter
  *Einstellungen > Konten* meldest du dich auf der Seite der Website selbst an. Die App liest weder dein Passwort noch die Sitzung aus: Auch die
  Downloads laufen im eingebauten Browser.
- **Zeigt den Fortschritt:** Prozent, vergangene Zeit, geschätzte Restzeit, aktueller Klang.
- **Arbeitet im Hintergrund** mit einer Benachrichtigung. Ein unterbrochener Download wird fortgesetzt, und
  der nächste Start macht mit dem weiter, was noch fehlt.
- **Hält die Quellen fest.** `Credits.txt` nennt Urheber, Lizenz und Quelle jedes Klangs, wie es CC BY verlangt.
- **Packt auf Wunsch eine ZIP-Datei** mit allem und öffnet den Teilen-Dialog.
- **11 Sprachen:** Englisch, Deutsch, Chinesisch, Hindi, Spanisch, Französisch, Arabisch, Bengalisch,
  Portugiesisch, Russisch, Urdu. Beim ersten Start fragt die App nach der Sprache.
- **Debug-Protokoll** als .txt-Datei: 24 Stunden nach dem ersten Start aktiv, danach in der ersten Minute nach
  jedem Start. Der Zeitraum lässt sich bis „dauerhaft“ ändern, und das Protokoll lässt sich sofort einschalten.
  Fehler werden immer festgehalten, zusammen mit den letzten Schritten davor.
- Schaltflächen zum **Zurücksetzen** aller Eingaben und zum **Beenden** der App.

## So sieht eine Liste aus

```html
<h1>Klänge für einen Kurzfilm</h1>
<h3>Regen</h3>
<ul>
  <li><a href="https://freesound.org/people/USER/sounds/12345/">Rain on leaves</a>
      <small>gleichmäßiger Regen · USER · 8,6 MB · CC0</small></li>
  <li><a href="https://bigsoundbank.com/s0123.html">Thunder</a></li>
  <li><a href="https://opengameart.org/content/example-page">Eulenrufe (owls.zip)</a></li>
</ul>
```

Nötig sind nur die Links. `<h1>` gibt der Liste den Namen, die nächste Überschrift über einem Link ist seine
Rubrik, und der Text in `<small>` ist freiwillig: Beschreibung, Urheber, Größe, Lizenz.

Eine Seite von OpenGameArt kann mehrere Dateien haben. Nennt der Link eine davon wie oben, lädt die App nur diese,
sonst alle. ZIP-Dateien werden unverändert gespeichert.

Öffne die Liste über die Schaltfläche in der App oder teile die Datei aus einer anderen App mit Sound Downloader.

## So geht die App mit den drei Websites um

- **Freesound:** Die App öffnet eine Klangseite nach der anderen und nutzt deren Download-Knopf, mit
  mindestens zwei Sekunden Pause zwischen zwei Klängen. Freesound erlaubt pro Konto und Tag nur eine bestimmte
  Zahl von Downloads (laut [Quellcode](https://github.com/MTG/freesound) im Dezember 2026: 200). Ist sie erreicht,
  hört die App dort auf, behält die übrigen Klänge in der Liste und sagt, ab wann es weitergeht. Gezählt wird nach
  UTC.
- **OpenGameArt:** Die App öffnet die Seite eines Beitrags und lädt dessen Dateien. Sie hält die 10 Sekunden
  Abstand zwischen zwei Abrufen ein, die die Website verlangt ([robots.txt](https://opengameart.org/robots.txt));
  längere Listen dauern deshalb. Der Hinweis des Urhebers zur Nennung kommt in `Credits.txt`.
- **BigSoundBank** bittet Skripte, die Audiodateien nicht einzeln abzurufen
  ([ai.txt](https://bigsoundbank.com/ai.txt)), bietet für viele Klänge „Download favorites“ an und möchte, dass
  ein Mensch diesen Download startet. Deshalb markiert die App die Klänge in deinem Konto mit dem Herz und
  öffnet die Seite. Dort tippst du auf *Download*; die App übernimmt die ZIP-Datei, entpackt sie und entfernt
  die Herzen, die sie gesetzt hat. Deine eigenen Favoriten bleiben. Die Website wird von einer einzelnen Person
  betrieben und lebt von [Spenden](https://bigsoundbank.com/donation.html).

Google erlaubt „Continue with Google“ in Apps nicht. Nutze bei BigSoundBank E-Mail-Adresse und Passwort.

Falls der ZIP-Schritt einmal scheitert, lade die Favoriten im Browser herunter und wähle im Menü
*BigSoundBank-ZIP einlesen*. Die App sortiert die Dateien dann genauso ein.

## Wo die Dateien landen

`Download/Sound Downloader/<Liste>/<Rubrik>/` oder ein Ordner deiner Wahl.

## Gut zu wissen

- Die Websites können ihre Seiten jederzeit ändern. Geht ein Klang nicht mehr, steht der Grund daneben;
  Einzelheiten stehen im Debug-Protokoll.
- Version 4.0 wurde mit nachgebauten Seiten aller drei Websites getestet: der eingebaute Browser mit Chromium, der
  Rest in Simulationen und im Emulator. Die Seiten von OpenGameArt sind nach dem
  [offenen Quellcode](https://github.com/OpenGameArt) der Website nachgebaut. An den echten
  Websites sind bisher nur Downloads von Freesound auf einem Handy bestätigt.
- Google Play Protect hat vor der ersten Version dieser App gewarnt. Seit Version 2.0 liest sie keine Sitzungsdaten
  mehr aus, was der Grund gewesen sein könnte. Ob noch eine Warnung erscheint, entscheidet Google.
- Android begrenzt diese Art von Hintergrundarbeit auf sechs Stunden am Tag. Starte danach erneut.
- Keine Verbindung zu Freesound, BigSoundBank oder OpenGameArt. Für jeden Klang gilt seine Lizenz.

## Datenschutz

Kein Server, keine Analyse, keine Werbung. Die App spricht nur mit den drei Websites. Die Sitzung
bleibt im eingebauten Browser, die App liest sie nicht aus. Das Android-Backup ist abgeschaltet. Das Debug-Protokoll
enthält keine Passwörter, Cookies oder Anmeldetoken, aber Namen und Adressen der Klänge.

## Bauen

Benötigt werden JDK 17 oder neuer und das Android SDK mit Plattform 37.2.

```
./gradlew assembleGithubDebug
./gradlew testGithubDebugUnitTest
./gradlew connectedGithubDebugAndroidTest
```

Der letzte Befehl braucht ein angeschlossenes Gerät oder einen Emulator. Er nutzt einen Testserver auf dem
Gerät und speichert kleine Testdateien in `Download/Sound Downloader`.

Die Browser-Tests brauchen ein Chromium ohne Oberfläche: `-Pchromium=<Pfad>` an den zweiten Befehl anhängen.

Für eine signierte Version einen Keystore und `signing.properties` in einen Ordner `signing` legen (Schlüssel
`github.storeFile`, `github.storePassword`, `github.keyAlias`, `github.keyPassword`) und
`./gradlew assembleGithubRelease` ausführen. Der Ordner ist von Git ausgeschlossen.

## Lizenz

[Apache-Lizenz 2.0](LICENSE). Nutzt AndroidX und Kotlin (Apache-Lizenz 2.0) sowie jsoup (MIT-Lizenz).
