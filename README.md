<p align="center">
  <img src="docs/icon.png" width="112" alt="Sound Downloader app icon">
</p>

<h1 align="center">Sound Downloader</h1>

<p align="center">
  <b>Downloads every Freesound and BigSoundBank sound from a prepared list</b><br>
  HTML lists · Two accounts · Background downloads · ZIP and credits
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: Apache-2.0" src="https://img.shields.io/badge/License-Apache--2.0-blue"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3DDC84">
  <a href="../../releases/latest"><img alt="Version 1.0" src="https://img.shields.io/badge/Version-1.0-success"></a>
  <img alt="Internet: Freesound and BigSoundBank only" src="https://img.shields.io/badge/Internet-Freesound%20%26%20BigSoundBank%20only-lightgrey">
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

Sound Downloader reads an HTML page with links to sound effects on [Freesound](https://freesound.org) and
[BigSoundBank](https://bigsoundbank.com), downloads every sound on it with your own accounts and sorts the
files into folders. Handy when a film, a game or a podcast needs several dozen sounds from a prepared list.

**Download:** the APK is on the [Releases page](../../releases/latest). Requires Android 10 or later.

<p align="center">
  <img src="docs/screenshots/en/list.png" width="24%" alt="A loaded list with categories">
  <img src="docs/screenshots/en/progress.png" width="24%" alt="Download in progress">
  <img src="docs/screenshots/en/settings.png" width="24%" alt="Settings with accounts and folders">
  <img src="docs/screenshots/en/progress-dark.png" width="24%" alt="Download in the dark design">
</p>

## What it does

- **Reads lists.** Headings become categories. Descriptions, authors, sizes and licenses are shown next to
  each sound. Plain text and Markdown files with links work as well.
- **Signs in to both sites.** Under *Settings > Accounts* you sign in on the page of the site itself. The app
  does not read or store your password.
- **Shows the progress:** percent, elapsed time, estimated remaining time, current sound.
- **Works in the background** with a notification. An interrupted download is resumed, and the next start
  continues with whatever is missing.
- **Keeps the credits.** `Credits.txt` lists author, license and source of every sound, as CC BY requires.
- **Packs a ZIP** of everything on request and opens the share dialog.
- **11 languages:** English, German, Chinese, Hindi, Spanish, French, Arabic, Bengali, Portuguese, Russian,
  Urdu. The app asks for the language at the first start.
- **Debug log** as a .txt file: on for 24 hours after the first start, then for the first minute after each
  start. The period can be changed up to permanent, and the log can be switched on at once.
- Buttons to **reset** everything entered and to **exit** the app.

## How a list looks

```html
<h1>Sounds for a short film</h1>
<h3>Rain</h3>
<ul>
  <li><a href="https://freesound.org/people/USER/sounds/12345/">Rain on leaves</a>
      <small>steady rain · USER · 8.6 MB · CC0</small></li>
  <li><a href="https://bigsoundbank.com/s0123.html">Thunder</a></li>
</ul>
```

Only the links are required. `<h1>` names the list, the nearest heading above a link is its category, and the
`<small>` text is optional: note, author, size, license.

Open the list with the button in the app, or share the file to Sound Downloader from another app.

## How it treats the two sites

- **Freesound:** the app opens one sound page after another and uses its download button, with a pause of at
  least two seconds between sounds.
- **BigSoundBank** asks scripts not to fetch its audio files one by one
  ([ai.txt](https://bigsoundbank.com/ai.txt)) and offers “Download favorites” for many sounds. The app does
  exactly that in your account: it marks the sounds with the heart, requests one ZIP for them, unpacks it and
  removes the hearts it has set. Your own favorites stay. The site is run by one person and lives from
  [donations](https://bigsoundbank.com/donation.html).

Google does not allow “Continue with Google” inside apps. For BigSoundBank, use e-mail address and password.

If the ZIP step ever fails, download the favorites in your browser and choose *Read BigSoundBank ZIP* in the
menu. The app then sorts the files in the same way.

## Where the files go

`Download/Sound Downloader/<list>/<category>/`, or a folder of your choice.

## Good to know

- Both sites can change their pages at any time. A sound that no longer works shows the reason; the debug log
  has the details.
- Version 1.0 was tested in simulations and on an emulator, with rebuilt copies of the pages of both sites. The
  steps behind the sign-in could not be tested with real accounts.
- Android limits this kind of background work to six hours a day. After that, start again to continue.
- Not connected to Freesound or BigSoundBank. The license of each sound applies.

## Privacy

No server, no analytics, no advertising. The app only talks to the two sites. The session cookies stay in the
private storage of the app, and Android backup is switched off for it. The debug log contains no passwords,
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

For a signed release, put a key store and `signing.properties` into a folder `signing` (keys
`github.storeFile`, `github.storePassword`, `github.keyAlias`, `github.keyPassword`) and run
`./gradlew assembleGithubRelease`. The folder is excluded from Git.

## License

[Apache License 2.0](LICENSE). Uses AndroidX, Kotlin and OkHttp (Apache License 2.0) and jsoup (MIT License).
