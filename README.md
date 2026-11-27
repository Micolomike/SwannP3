# SwannP3

Lecteur audio Android au look des lecteurs MP3 Windows de la fin des années 90, pensé pour le Samsung Galaxy S25.

## Fonctions

* **Fenêtre principale** : afficheur LCD vert (chiffres 7 segments, clignotant en pause), titre défilant, débit (kbps), fréquence (kHz), mono / stéréo, volume, balance, barre de progression, boutons précédent / lecture / pause / stop / suivant / éjecter, aléatoire et répétition (tout / un seul).
* **Analyseur de spectre** qui bouge au rythme de la musique : 20 barres avec crêtes suspendues, ou oscilloscope. Toucher l'analyseur pour changer de mode.
* **Égaliseur graphique 10 bandes réel** (60 Hz à 16 kHz, ±12 dB) avec préampli et courbe, 14 préréglages (Rock, Pop, Jazz, Classique, Dance, Électro, Basses +, etc.) et préréglages perso enregistrables. Il modifie vraiment le son.
* **Éditeur de playlist** : ajout de toute la musique, d'un dossier, d'un album, d'un artiste ou de fichiers choisis ; sélection (appui long), suppression, doublons, tri, mélange ; playlists enregistrées.
* **Contrôles hors de l'appli** : notification média, écran de verrouillage, boutons des écouteurs Bluetooth, reprise de la lecture.
* **Widget d'accueil** rétro (précédent, lecture / pause, stop, suivant).
* **Minuteur de sommeil** (15 min à 2 h, ou fin du morceau), avec baisse progressive du son.
* La playlist, la position, le volume et les réglages sont conservés.

## Installer l'APK

1. Ouvrir l'onglet **Releases** du dépôt depuis le téléphone et télécharger le dernier fichier `SwannP3-1.0.x.apk`.
2. Autoriser l'installation depuis le navigateur ou « Mes fichiers » si Android le demande.
3. Au premier lancement, accepter l'accès à la musique : toute la musique du téléphone est chargée dans la playlist.

Chaque modification poussée sur `main` déclenche une compilation (onglet **Actions**) et une nouvelle release.

## Signature

Le dépôt contient une clé de signature « debug » (`keystore/swannp3-debug.jks`) pour que chaque nouvel APK s'installe par-dessus le précédent. Elle n'est pas secrète : si l'appli est un jour publiée sur le Play Store, créer une vraie clé et l'ajouter dans les secrets GitHub `KEYSTORE_B64` (fichier .jks encodé en base64) et `KEYSTORE_PASS` ; le workflow l'utilisera automatiquement.

## Technique

Kotlin, Jetpack Compose (interface entièrement dessinée), Media3 ExoPlayer + MediaSessionService. L'égaliseur et la capture du signal pour l'analyseur sont faits dans un processeur audio inséré dans ExoPlayer : aucune autorisation micro n'est nécessaire.
