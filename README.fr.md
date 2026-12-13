# Pouifte

🇫🇷 Français | [🇬🇧 English](README.md)

Pouifte est une application Android pour tablette qui permet de rouler un vrai parcours sur un
home trainer connecté. Tu choisis un départ et une arrivée, l'app construit un itinéraire à vélo,
télécharge une carte hors-ligne et des photos de rue, et tu pédales le long du parcours. La
résistance du home trainer suit la pente de la route, la vitesse affichée est calculée à partir
de ta puissance, et chaque sortie est enregistrée dans un historique et exportable en fichier FIT.

<p align="center">
  <img src="docs/screenshots/fr/07-ride.png" alt="Écran de sortie : carte en direct, puissance, vitesse, cardio, photo de rue" width="100%">
</p>

> Projet personnel, conçu pour le home trainer de la famille (Xplova Noza S) et sa tablette
> (Android 16). Ça fonctionne, mais ce n'est pas un produit fini pour un store.

## Inspiration

L'idée vient de cette vidéo :
https://www.youtube.com/watch?v=MO9frb3jFVw

## Fonctionnalités

- **Profils** : un par cycliste (poids, taille, poids du vélo, FC max, FTP, facteur de
  difficulté, cycliste 3D homme/femme, langue de l'interface). Chaque profil a ses propres voyages et son historique.
- **Interface en français, anglais, espagnol, allemand et italien** : un réglage *Langue* dans chaque profil (par défaut
  **Système**, qui suit la langue d'Android ; toute autre langue système retombe sur l'anglais). Les traductions espagnole, allemande et italienne sont générées automatiquement à partir de l'anglais et n'ont pas été relues par des locuteurs natifs.
- **Voyages préparés sur l'appareil** : géocodage du départ et de l'arrivée, itinéraire vélo
  avec altitude, carte hors-ligne du corridor autour du tracé, villes traversées et photos de
  rue tous les 0,5 / 1 / 2 / 5 km. La préparation est **reprenable** : un téléchargement
  interrompu ne retélécharge que ce qui manque.
- **Pilotage du home trainer en Bluetooth (BLE uniquement, pas de clé ANT+)** : lecture de la
  puissance, envoi de la pente comme résistance (FE-C pour le Noza S ; codecs FTMS et Cycling
  Power pour d'autres home trainers).
- **Vitesse virtuelle** : un modèle physique (roulement, traînée aérodynamique avec
  surface frontale de Bassett, gravité sur la pente réelle, inertie) transforme les watts en vitesse.
- **Capteurs cardio et cadence** : ceinture cardiaque BLE standard (zones en % de la FC max) et
  capteur de cadence BLE (CSC).
- **Écran de sortie** : carte 3D inclinée qui suit un cycliste animé
  qui pédale à ta cadence, photo de rue le long du parcours, profil d'altitude,
  puissance / vitesse / cadence / cardio / pente / calories, mode image dans l'image.
- **Entraînements structurés** (mode ERG) : 30 séances (Endurance, Tempo, Fractionné, Intense,
  Montée progressive, Pyramide ; de 15 à 90 min) basées sur ta FTP, avec cibles de cadence et
  compte à rebours avant chaque palier, plus un **test de FTP** de 20 minutes.
- **Conseils sur les seuils** : après une sortie, l'app te dit si ta FTP ou ta FC max semble
  trop basse ou trop haute.
- **Historique** : séances par profil, courbes de puissance / cardio / cadence, temps par zone
  cardiaque, **export FIT** (Garmin, Strava...) via le menu de partage Android.
- **Sortie hors-ligne** (sauf les photos de rue, chargées en ligne) : la carte est stockée sur l'appareil.

## Visite de l'app

> Les captures (interface en français) viennent de l'app réelle sur la tablette. Les noms et mesures
> corporelles sont floutés. Les captures en anglais sont dans [`README.md`](README.md). Les écrans de sortie en direct ont été rendus avec des valeurs de capteurs simulées
> (et, pour les entraînements, une photo de rue factice) pour pouvoir les montrer sans pédaler.

### Profils et voyages

| Profils | Voyages d'un profil |
|---|---|
| <img src="docs/screenshots/fr/01-profiles.png" width="480"> | <img src="docs/screenshots/fr/02-trips.png" width="480"> |
| Une carte par cycliste, avec les réglages qui influencent la physique et les entraînements. | Avancement par voyage, **Rouler** (sortie libre) et **Entraînement**. |

| Nouveau profil | Nouveau voyage |
|---|---|
| <img src="docs/screenshots/fr/13-new-profile.png" width="480"> | <img src="docs/screenshots/fr/05-new-trip.png" width="480"> |
| Le poids et la taille alimentent la surface frontale (Bassett 1999). | Cherche un départ et une arrivée, l'app fait le reste (tracé, carte, photos). |

### Aperçu d'un voyage

<img src="docs/screenshots/fr/03-trip-preview.png" width="100%">

Carte hors-ligne avec le tracé (partie faite en vert, reste en rose), profil d'altitude avec ta
position, kilomètres et dénivelé faits / restants, pente max sur 200 m, vitesse moyenne, temps
de pédalage restant à ce rythme et prochaines villes.

### Avant de rouler

<img src="docs/screenshots/fr/06-wakeup.png" width="100%">

L'écran de réveil connecte le home trainer, la ceinture cardiaque et le capteur de cadence. Seul
le home trainer est obligatoire. Rien n'est enregistré avant **Commencer**.

### En sortie

| Sortie libre | Entraînement |
|---|---|
| <img src="docs/screenshots/fr/07-ride.png" width="480"> | <img src="docs/screenshots/fr/08-workout.png" width="480"> |
| La pente de la route est envoyée au home trainer. | Le home trainer tient les watts cibles du palier, avec la plage de cadence. |

| Compte à rebours | Fin de sortie |
|---|---|
| <img src="docs/screenshots/fr/09-countdown.png" width="480"> | <img src="docs/screenshots/fr/10-summary.png" width="480"> |
| 10 s avant un changement de palier : prochaine cible et cadence. | Résumé et conseils sur les seuils (ici : FTP probablement sous-estimée). |

### Entraînements

<img src="docs/screenshots/fr/04-workout-picker.png" width="100%">

Choisis une durée (15 / 30 / 45 / 60 / 90 min, ou le test FTP) et un style. Les cibles sont un
pourcentage de la FTP du cycliste, échauffement et retour au calme compris dans le total.

### Historique et réglages

| Historique | Réglages |
|---|---|
| <img src="docs/screenshots/fr/11-history.png" width="480"> | <img src="docs/screenshots/fr/12-settings.png" width="480"> |
| Courbes, totaux, export FIT et suppression. | Pas des photos de rue et clés API (stockées uniquement sur la tablette). |

## Fonctionnement

### 1. Création d'un voyage

1. **Géocodage** du départ et de l'arrivée avec [Photon](https://photon.komoot.io).
2. **Itinéraire** avec [OpenRouteService](https://openrouteservice.org) (profil `cycling-road`,
   altitude incluse). [BRouter](https://brouter.de) est le repli documenté.
3. **Carte hors-ligne** : la tablette extrait le corridor (5 km de chaque côté du tracé, zoom
   jusqu'à 14, sur-zoomé à 17) depuis le dernier build quotidien [Protomaps](https://protomaps.com)
   par requêtes HTTP range, et le stocke en MBTiles (environ 175 Mo pour 1 100 km). Une vue
   d'ensemble à bas zoom est ajoutée.
4. **Villes** traversées décodées depuis la carte enregistrée.
5. **Photos de rue** de [Mapillary](https://www.mapillary.com) : un identifiant d'image par pas
   le long du tracé, recadrage vers l'avant pour les images 360°.

Le tracé est **gelé** au démarrage de la première sortie : géométrie, altitude et carte ne changent plus ensuite.

### 2. Pendant la sortie

```
 Home trainer (BLE) ──puissance──▶ SessionEngine (Kotlin pur) ──position, cap──▶ carte + cycliste 3D
      ▲                               │  physique : watts + pente → vitesse      photo de rue, courbes
      └───── pente / cible ───────────┘  1 échantillon par seconde            ──▶ base Room + fichier FIT
```

- La puissance vient de la page FE-C 25 ; sans puissance pendant 3 s, le cycliste virtuel ralentit.
- La **pente envoyée au home trainer** est la pente réelle × le facteur de difficulté du profil
  (100 % par défaut), limitée à −10 % / +20 %, et renvoyée toutes les 5 s car le Noza S ne
  confirme jamais les commandes. La pente affichée et la physique utilisent toujours la pente réelle.
- Les **entraînements** remplacent la simulation de pente par une cible de puissance (FE-C page 49,
  renvoyée toutes les 5 s). La pause envoie une pente douce, et après le dernier palier le home
  trainer repasse en simulation de pente.
- Les sorties très courtes (moins de 5 min et moins de 1 km) ne sont pas enregistrées.

Détails dans [`docs/session-engine.md`](docs/session-engine.md).

### 3. Données

Tout reste sur l'appareil, sans compte ni serveur. Les données structurées (profils, voyages,
séances, échantillons à 1 Hz) sont dans Room ; les données volumineuses par voyage (tracé, carte
hors-ligne, liste de photos) sont des fichiers supprimés avec le voyage. Voir
[`docs/data-model.md`](docs/data-model.md).

## Architecture

| Module | Contenu |
|---|---|
| `:domain` | Kotlin/JVM pur, aucun import Android : physique, moteur de séance, codecs FE-C / FTMS / Cycling Power / cardio / cadence, écriture FIT, tracé et altitude, lecteur et extraction PMTiles, clients de voyage (ORS, Photon, Mapillary), catalogue d'entraînements, contrôle des seuils. Entièrement testé. |
| `:app` | Application Android : UI Jetpack Compose, Room, DataStore, MapLibre Native, services au premier plan pour la session BLE et la préparation d'un voyage. |
| `spikes/` | Expériences de faisabilité faites avant l'app (BLE, PMTiles, images, routage) avec leurs rapports. |
| `docs/` | Journal des décisions, modèle de données, moteur de séance, bilan des spikes. |

**Stack principale** : Kotlin 2.4, Jetpack Compose (Material 3), Room, DataStore, MapLibre Native 13.8,
kotlinx.serialization, minSdk 33.

## Compiler et lancer

Prérequis : JDK 17, SDK Android (compileSdk 36), un appareil Android 13+. Un vrai home trainer
est nécessaire pour rouler.

```bash
./gradlew :domain:test          # tests Kotlin purs, fonctionnent sur un clone neuf
./gradlew :app:testDebugUnitTest
./gradlew :app:installDebug     # installe sur la tablette connectée
```

Au premier lancement, ouvre **Réglages** (icône engrenage) et saisis deux clés API gratuites :

- une clé [OpenRouteService](https://openrouteservice.org) (itinéraire) ;
- un client token [Mapillary](https://www.mapillary.com/developer) (photos de rue).

Elles sont stockées uniquement dans le stockage privé de l'app (jamais commitées).

## État et limites

- Validé sur le matériel réel : liaison BLE et contrôle de la pente du Noza S, puissance en
  direct, ceinture cardiaque, capteur de cadence, carte hors-ligne, préparation reprenable,
  historique, export FIT (vérifié avec le décodeur officiel de Garmin).
- Pas encore vérifié : que le Noza S obéisse aux cibles de puissance FE-C (page 49) en entraînement.
- Les photos de rue viennent uniquement de Mapillary : une image exploitable sur environ 50 % des
  kilomètres, qualité dashcam.
- Les conseils sur les seuils (FTP / FC max) sont des heuristiques à ajuster avec de vraies sorties.

## Documentation

- [`docs/decisions.md`](docs/decisions.md) : journal des décisions
- [`docs/data-model.md`](docs/data-model.md) : modèle de données
- [`docs/session-engine.md`](docs/session-engine.md) : moteur de séance
- [`docs/spikes-summary.md`](docs/spikes-summary.md) : spikes de faisabilité
- [`docs/backlog.md`](docs/backlog.md) : idées pour plus tard

## Crédits et données

- Données cartographiques © contributeurs [OpenStreetMap](https://www.openstreetmap.org/copyright)
  (ODbL), fond de carte [Protomaps](https://protomaps.com).
- Photos de rue © contributeurs Mapillary, CC BY-SA.
- Itinéraires par [OpenRouteService](https://openrouteservice.org) (HeiGIT), géocodage par
  [Photon](https://photon.komoot.io) (Komoot).
- Inspiration : [cette vidéo](https://www.youtube.com/watch?v=MO9frb3jFVw).
