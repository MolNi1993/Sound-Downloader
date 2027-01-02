<p align="center">
  <img src="docs/icon.png" width="112" alt="Sound Downloader icône de l’appli">
</p>

<h1 align="center">Sound Downloader</h1>

<p align="center">
  <b>Télécharge tous les sons Freesound, BigSoundBank et OpenGameArt d’une liste préparée</b><br>
  Listes HTML · Trois sources · Téléchargement en arrière-plan · ZIP et sources
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: Apache-2.0" src="https://img.shields.io/badge/License-Apache--2.0-blue"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3DDC84">
  <a href="../../releases/latest"><img alt="Version 4.0" src="https://img.shields.io/badge/Version-4.0-success"></a>
  <img alt="Internet: Freesound, BigSoundBank and OpenGameArt only" src="https://img.shields.io/badge/Internet-Freesound%2C%20BigSoundBank%20%26%20OpenGameArt%20only-lightgrey">
</p>

<p align="center">
  <a href="README.md">English</a> ·
  <b>Français</b> ·
  <a href="README.de.md">Deutsch</a> ·
  <a href="README.ru.md">Русский</a> ·
  <a href="README.zh.md">中文</a> ·
  <a href="README.hi.md">हिन्दी</a>
</p>

---

Sound Downloader lit une page HTML contenant des liens vers des sons de [Freesound](https://freesound.org), de
[BigSoundBank](https://bigsoundbank.com) et d’[OpenGameArt](https://opengameart.org), les télécharge tous et range les
fichiers dans des dossiers. Freesound et BigSoundBank s’utilisent avec vos propres comptes. Pratique quand un film, un jeu ou un podcast a besoin de plusieurs dizaines de sons d’une
liste préparée.

**Téléchargement :** l’APK se trouve sur la [page des versions](../../releases/latest). Nécessite Android 10 ou plus récent.

<p align="center">
  <img src="docs/screenshots/fr/list.png" width="24%" alt="Une liste chargée avec ses catégories">
  <img src="docs/screenshots/fr/progress.png" width="24%" alt="Téléchargement en cours">
  <img src="docs/screenshots/fr/bank-step.png" width="24%" alt="La seule étape pour BigSoundBank">
  <img src="docs/screenshots/fr/progress-dark.png" width="24%" alt="Téléchargement en mode sombre">
</p>

## Fonctions

- **Lit les listes.** Les titres deviennent des catégories. Description, auteur, taille et licence s’affichent
  à côté de chaque son. Les fichiers texte et Markdown contenant des liens conviennent aussi.
- **Se connecte à Freesound et à BigSoundBank ;** OpenGameArt ne demande pas de compte. Dans *Paramètres > Comptes*, vous vous connectez sur la page du site
  lui-même. L’appli ne lit ni votre mot de passe ni la session : les téléchargements
  passent aussi par le navigateur intégré.
- **Affiche la progression :** pourcentage, temps écoulé, temps restant estimé, son en cours.
- **Travaille en arrière-plan** avec une notification. Un téléchargement interrompu reprend, et le démarrage
  suivant continue avec ce qui manque.
- **Conserve les sources.** `Credits.txt` indique l’auteur, la licence et la source de chaque son, comme
  l’exige CC BY.
- **Crée un ZIP** de l’ensemble sur demande et ouvre le partage.
- **11 langues :** anglais, allemand, chinois, hindi, espagnol, français, arabe, bengali, portugais, russe,
  ourdou. L’appli demande la langue au premier démarrage.
- **Journal de débogage** en fichier .txt : actif 24 heures après le premier démarrage, puis pendant la
  première minute après chaque démarrage. La durée est réglable jusqu’à « en permanence », et le journal peut
  être activé aussitôt.
- Boutons pour **réinitialiser** les saisies et pour **quitter** l’appli.

## À quoi ressemble une liste

```html
<h1>Sons pour un court métrage</h1>
<h3>Pluie</h3>
<ul>
  <li><a href="https://freesound.org/people/USER/sounds/12345/">Rain on leaves</a>
      <small>pluie régulière · USER · 8,6 MB · CC0</small></li>
  <li><a href="https://bigsoundbank.com/s0123.html">Thunder</a></li>
  <li><a href="https://opengameart.org/content/example-page">Cris de chouette (owls.zip)</a></li>
</ul>
```

Seuls les liens sont nécessaires. `<h1>` donne son nom à la liste, le titre le plus proche au-dessus d’un lien
est sa catégorie, et le texte de `<small>` est facultatif : description, auteur, taille, licence.

Une page d’OpenGameArt peut contenir plusieurs fichiers. Si le lien en nomme un, comme ci-dessus, l’appli ne
télécharge que celui-ci, sinon tous. Les fichiers ZIP sont enregistrés tels quels.

Ouvrez la liste avec le bouton de l’appli, ou partagez le fichier vers Sound Downloader depuis une autre appli.

## Comment l’appli traite les trois sites

- **Freesound :** l’appli ouvre les pages des sons l’une après l’autre et utilise leur bouton de
  téléchargement, avec au moins deux secondes de pause entre deux sons. Freesound limite le nombre de
  téléchargements par compte et par jour (200 d’après son [code source](https://github.com/MTG/freesound) en
  décembre 2026). Une fois la limite atteinte, l’appli s’arrête là, garde les sons restants dans la liste et indique
  quand vous pourrez continuer. Les jours sont comptés en UTC.
- **OpenGameArt :** l’appli ouvre la page d’une contribution et télécharge ses fichiers. Elle respecte les
  10 secondes entre deux requêtes que demande le site ([robots.txt](https://opengameart.org/robots.txt)) ; les
  longues listes prennent donc du temps. La note de l’auteur sur la façon de le citer figure dans `Credits.txt`.
- **BigSoundBank** demande aux scripts de ne pas récupérer ses fichiers audio un par un
  ([ai.txt](https://bigsoundbank.com/ai.txt)), propose « Download favorites » pour les grandes quantités et veut
  qu’une personne lance ce téléchargement. L’appli marque donc les sons d’un cœur dans votre compte et ouvre la
  page. Vous y touchez *Download* ; l’appli récupère le fichier ZIP, le décompresse et retire les cœurs qu’elle a
  ajoutés. Vos propres favoris restent. Le site est tenu par une seule personne et vit de
  [dons](https://bigsoundbank.com/donation.html).

Google n’autorise pas « Continue with Google » dans les applis. Pour BigSoundBank, utilisez l’adresse e-mail et
le mot de passe.

Si l’étape du ZIP échoue, téléchargez les favoris dans votre navigateur et choisissez *Lire un ZIP
BigSoundBank* dans le menu. L’appli range alors les fichiers de la même façon.

## Où vont les fichiers

`Download/Sound Downloader/<liste>/<catégorie>/`, ou un dossier de votre choix.

## Bon à savoir

- Les sites peuvent modifier leurs pages à tout moment. Si un son ne fonctionne plus, la raison s’affiche ;
  les détails sont dans le journal de débogage.
- La version 4.0 a été testée avec des copies reconstruites des pages des trois sites : le navigateur intégré avec
  Chromium, le reste en simulation et sur un émulateur. Les pages d’OpenGameArt ont été reconstruites d’après le
  [code source publié](https://github.com/OpenGameArt) du site. Avec les vrais sites, seuls les
  téléchargements depuis Freesound ont été confirmés sur un téléphone jusqu’ici.
- Google Play Protect a mis en garde contre la première version de cette appli. Depuis la version 2.0, elle ne lit plus aucune
  donnée de session, ce qui en était peut-être la cause. L’affichage d’un avertissement dépend de Google.
- Android limite ce type de travail en arrière-plan à six heures par jour. Relancez ensuite.
- Sans lien avec Freesound, BigSoundBank ni OpenGameArt. La licence de chaque son s’applique.

## Confidentialité

Pas de serveur, pas de statistiques, pas de publicité. L’appli ne communique qu’avec les trois sites. La
session reste dans le navigateur intégré, l’appli ne la lit pas. La sauvegarde Android est désactivée.
Les erreurs sont toujours consignées, avec les dernières étapes qui les précèdent. Le journal ne contient ni mots de passe, ni cookies, ni jetons, mais les noms et adresses des sons.

## Compilation

Il faut JDK 17 ou plus récent et le SDK Android avec la plateforme 37.2.

```
./gradlew assembleGithubDebug
./gradlew testGithubDebugUnitTest
./gradlew connectedGithubDebugAndroidTest
```

La dernière commande nécessite un appareil connecté ou un émulateur. Elle utilise un serveur de test sur
l’appareil et enregistre de petits fichiers de test dans `Download/Sound Downloader`.

Les tests du navigateur nécessitent un Chromium sans interface : ajoutez `-Pchromium=<chemin>` à la deuxième commande.

Pour une version signée, placez un keystore et `signing.properties` dans un dossier `signing` (clés
`github.storeFile`, `github.storePassword`, `github.keyAlias`, `github.keyPassword`), puis lancez
`./gradlew assembleGithubRelease`. Le dossier est exclu de Git.

## Licence

[Licence Apache 2.0](LICENSE). Utilise AndroidX et Kotlin (licence Apache 2.0) ainsi que jsoup (licence MIT).
