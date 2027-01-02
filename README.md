<p align="center">
  <img src="docs/icon.png" width="112" alt="Sound Downloader app icon">
</p>

<h1 align="center">Sound Downloader</h1>

<p align="center">
  <b>Downloads every Freesound, BigSoundBank and OpenGameArt sound from a prepared list</b><br>
  HTML lists · Three sources · Background downloads · ZIP and credits
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: Apache-2.0" src="https://img.shields.io/badge/License-Apache--2.0-blue"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3DDC84">
  <a href="../../releases/latest"><img alt="Version 4.0" src="https://img.shields.io/badge/Version-4.0-success"></a>
  <img alt="Internet: Freesound, BigSoundBank and OpenGameArt only" src="https://img.shields.io/badge/Internet-Freesound%2C%20BigSoundBank%20%26%20OpenGameArt%20only-lightgrey">
</p>

<p align="center">
  <b>English</b> ·
  <a href="README.fr.md">Français</a> ·
  <a href="README.de.md">Deutsch</a> ·
  <a href="README.ru.md">Русский</a> ·
  <a href="README.zh.md">中文</a> ·
  <a href="README.hi.md">हिन्दी</a>
</p>

---

Sound Downloader reads an HTML page with links to sound effects on [Freesound](https://freesound.org),
[BigSoundBank](https://bigsoundbank.com) and [OpenGameArt](https://opengameart.org), downloads every sound on it and
sorts the files into folders. Freesound and BigSoundBank are used with your own accounts. Handy when a film, a game or a podcast needs several dozen sounds from a prepared list.

**Download:** the APK is on the [Releases page](../../releases/latest). Requires Android 10 or later.

<p align="center">
  <img src="docs/screenshots/en/list.png" width="24%" alt="A loaded list with categories">
  <img src="docs/screenshots/en/progress.png" width="24%" alt="Download in progress">
  <img src="docs/screenshots/en/bank-step.png" width="24%" alt="The one step for BigSoundBank">
  <img src="docs/screenshots/en/progress-dark.png" width="24%" alt="Download in the dark design">
</p>

## What it does

- **Reads lists.** Headings become categories. Descriptions, authors, sizes and licenses are shown next to
  each sound. Plain text and Markdown files with links work as well.
- **Signs in to Freesound and BigSoundBank;** OpenGameArt needs no account. Under *Settings > Accounts* you sign
  in on the page of the site itself. The app
  reads neither your password nor the session: the downloads run in the built-in browser, too.
- **Shows the progress:** percent, elapsed time, estimated remaining time, current sound.
- **Works in the background** with a notification. An interrupted download is resumed, and the next start
  continues with whatever is missing.
- **Keeps the credits.** `Credits.txt` lists author, license and source of every sound, as CC BY requires.
- **Packs a ZIP** of everything on request and opens the share dialog.
- **11 languages:** English, German, Chinese, Hindi, Spanish, French, Arabic, Bengali, Portuguese, Russian,
  Urdu. The app asks for the language at the first start.
- **Debug log** as a .txt file: on for 24 hours after the first start, then for the first minute after each
  start. The period can be changed up to permanent, and the log can be switched on at once.
  Errors are always recorded, together with the last steps before them.
- Buttons to **reset** everything entered and to **exit** the app.

## How a list looks

```html
<h1>Sounds for a short film</h1>
<h3>Rain</h3>
<ul>
  <li><a href="https://freesound.org/people/USER/sounds/12345/">Rain on leaves</a>
      <small>steady rain · USER · 8.6 MB · CC0</small></li>
  <li><a href="https://bigsoundbank.com/s0123.html">Thunder</a></li>
  <li><a href="https://opengameart.org/content/example-page">Owl calls (owls.zip)</a></li>
</ul>
```

Only the links are required. `<h1>` names the list, the nearest heading above a link is its category, and the
`<small>` text is optional: note, author, size, license.

A page of OpenGameArt can have several files. If the link names one of them, as above, the app loads only that
file, otherwise all of them. ZIP files are saved as they are.

Open the list with the button in the app, or share the file to Sound Downloader from another app.

## How it treats the three sites

- **Freesound:** the app opens one sound page after another and uses its download button, with a pause of at
  least two seconds between sounds. Freesound allows a limited number of downloads per account and day (200
  according to its [source code](https://github.com/MTG/freesound) in December 2026). Once that is reached, the
  app stops there, keeps the remaining sounds in the list and tells you when you can continue. Days are counted in UTC.
- **OpenGameArt:** the app opens the page of a submission and loads its files. It keeps to the 10 seconds between
  two requests that the site asks for ([robots.txt](https://opengameart.org/robots.txt)), so longer lists take a while.
  The author’s own attribution notice goes into `Credits.txt`.
- **BigSoundBank** asks scripts not to fetch its audio files one by one
  ([ai.txt](https://bigsoundbank.com/ai.txt)), offers “Download favorites” for many sounds and wants a person
  to start that download. So the app marks the sounds with the heart in your account and opens the page. You
  tap *Download* there; the app takes the ZIP file, unpacks it and removes the hearts it has set. Your own
  favorites stay. The site is run by one person and lives from
  [donations](https://bigsoundbank.com/donation.html).

Google does not allow “Continue with Google” inside apps. For BigSoundBank, use e-mail address and password.

If the ZIP step ever fails, download the favorites in your browser and choose *Read BigSoundBank ZIP* in the
menu. The app then sorts the files in the same way.

## Where the files go

`Download/Sound Downloader/<list>/<category>/`, or a folder of your choice.

## Good to know

- The sites can change their pages at any time. A sound that no longer works shows the reason; the debug log
  has the details.
- Version 4.0 was tested with rebuilt copies of the pages of all three sites: the built-in browser part with
  Chromium, the rest in simulations and on an emulator. The pages of OpenGameArt were rebuilt from the
  [published source code](https://github.com/OpenGameArt) of the site. With the
  real sites, only downloads from Freesound have been confirmed on a phone so far.
- Google Play Protect warned about the first version of this app. Since version 2.0 it no longer reads any session data,
  which may have been the reason. Whether a warning still appears depends on Google.
- Android limits this kind of background work to six hours a day. After that, start again to continue.
- Not connected to Freesound, BigSoundBank or OpenGameArt. The license of each sound applies.

## Privacy

No server, no analytics, no advertising. The app only talks to the three sites. The session stays in the
built-in browser; the app does not read it. Android backup is switched off. The debug log contains no passwords,
cookies or tokens, but the names and addresses of the sounds.

## Building

JDK 17 or later and the Android SDK with platform 37.2 are required.

```
./gradlew assembleGithubDebug
./gradlew testGithubDebugUnitTest
./gradlew connectedGithubDebugAndroidTest
```

The last command needs a connected device or emulator. It uses a test server on the device and saves small
test files in `Download/Sound Downloader`.

The browser tests need a headless Chromium: add `-Pchromium=<path>` to the second command.

For a signed release, put a key store and `signing.properties` into a folder `signing` (keys
`github.storeFile`, `github.storePassword`, `github.keyAlias`, `github.keyPassword`) and run
`./gradlew assembleGithubRelease`. The folder is excluded from Git.

## License

[Apache License 2.0](LICENSE). Uses AndroidX and Kotlin (Apache License 2.0) and jsoup (MIT License).
