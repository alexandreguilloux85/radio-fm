# Radio FM

Dix radios françaises en direct, avec leur logo. Touche une station pour lancer l’écoute. Le lecteur mémorise la dernière station choisie. Une connexion Internet est nécessaire pour écouter le direct.

## Les informations du direct

Sur le téléphone, la grille présente deux logos par ligne et passe à trois sur les écrans larges. Le nom du morceau ou de l’émission s’affiche sous la station et se met à jour environ une fois par minute pendant l’écoute.

Dans l’APK, le téléphone, la notification et Android Auto reçoivent le même texte. Le lecteur consulte d’abord le titre inclus dans les flux qui en proposent. FIP fournit le morceau et l’artiste via FIP Metadata. Pour Nostalgie et Europe 2, radio.fr complète le flux. RTL2 indique le morceau lorsque son relevé « Quel est ce titre ? » couvre l’heure d’écoute. RTL et RTL2 publient aussi l’émission en cours via leur lecteur officiel.

En l’absence de titre, l’APK affiche « Émission prévue » pour le créneau correspondant à l’heure de Paris dans la grille de MyRadioEnLigne. Cette grille couvre huit stations du catalogue. FIP et Radio Collège utilisent leurs informations de direct. Le téléphone la télécharge à la demande et la conserve pour la journée. Les changements d’antenne de dernière minute peuvent décaler l’émission. Si aucune information n’est disponible, le direct continue et la ligne de titre reste vide.

Sur le web, FIP utilise la même source de titres. Europe 2 lit les balises ID3 de son flux HLS, et les autres flux compatibles utilisent le champ ICY StreamTitle que le diffuseur rend accessible au navigateur. La grille de programmes est réservée à l’APK.

## Installer sur Android

**Pour écouter sur le téléphone et dans Android Auto**, télécharge [Radio-FM.apk](https://raw.githubusercontent.com/alexandreguilloux85/radio-fm/main/downloads/Radio-FM.apk) depuis le téléphone, ouvre le fichier téléchargé et installe-le. Autorise l’installation depuis ce navigateur ou ce gestionnaire de fichiers si Android le demande. L’application fonctionne à partir d’Android 8. Ouvre Radio FM et touche le logo d’une station. Si tu as installé la première version envoyée par chat, désinstalle-la avant la version 1.3 qui utilise une nouvelle signature.

**Dans la voiture**, connecte le téléphone à Android Auto et sélectionne Radio FM dans le lanceur. Ouvre **Mes stations** sur l’écran de la voiture. La liste présente France Inter, franceinfo, France Culture, FIP, RTL, RTL2, Europe 2, Nostalgie, Radio Collège et RMC. Les commandes média permettent de changer de station, de suspendre et de reprendre le direct.

Pour cet APK personnel installé hors Play Store, si Radio FM est absente, ouvre les paramètres **Android Auto** sur le téléphone. En bas de la page, appuie sur **Version**, puis dix fois sur **Informations sur la version et les autorisations** et confirme. Dans le menu ⋮, ouvre **Paramètres pour développeurs** et active **Sources inconnues**. Vérifie **Personnaliser le lanceur**, puis reconnecte le téléphone. Fais ce réglage à l’arrêt. [Instructions Android Auto de Google](https://developer.android.com/training/cars/testing?hl=fr#unknown-sources)

**Pour le téléphone en version web**, ouvre [Radio FM](https://alexandreguilloux85.github.io/radio-fm/) dans Chrome, puis touche **Installer** dans Radio FM ou **⋮ → Ajouter à l’écran d’accueil → Installer**. L’interface et les logos restent accessibles hors ligne. L’APK fournit le service média que découvre Android Auto. Une seule installation, l’APK, suffit pour utiliser les deux écrans.

## Publier le site

Dans le dépôt GitHub, ouvrir **Settings → Pages → Deploy from a branch → main → /docs → Save**. L’adresse prévue pour ce dépôt est `https://alexandreguilloux85.github.io/radio-fm/`. Aucun serveur ni tâche planifiée à maintenir.

## Modifier les radios

Le catalogue commun se trouve dans `docs/stations.json` et les logos dans `docs/logos/`. Les flux HTTPS sont lus directement depuis les serveurs des diffuseurs. Voir les [sources des logos](LOGOS.md). Après une modification de la PWA, incrémenter la version du cache dans `docs/sw.js`. Pour répercuter la modification dans l’application Android, recompiler l’APK.

## Compiler l’application Android

Ouvrir le dossier `android` comme projet dans Android Studio avec le SDK Android 35, le JDK 17 et Gradle 8.9. Dans un terminal avec Gradle 8.9 disponible, lancer `gradle :app:assembleDebug` depuis `android/`. Le fichier se trouve dans `app/build/outputs/apk/debug/`. L’APK fourni est signé pour les essais personnels. Pour installer une compilation signée avec ta propre clé par-dessus, désinstaller d’abord cet APK. Conserver ta clé pour les mises à jour suivantes.

Le catalogue Android Auto utilise les API de la plateforme Android MediaBrowserService et MediaSession. Le service gère le focus audio, la lecture écran éteint, la notification média et la sélection de station. Pour valider le résultat sur un écran de voiture, utiliser un téléphone connecté à Android Auto ou le [Desktop Head Unit](https://developer.android.com/training/cars/testing/dhu).
