# Pouifte

🇫🇷 Français | [🇬🇧 English](README.md)

Application de sorties vélo : planification d'itinéraire (routing offline via PMTiles),
sessions en direct avec home trainer connecté en Bluetooth (FE-C/FTMS/CPS), enregistrement
au format FIT et images de rue le long du parcours.

- `:domain` — module Kotlin/JVM pur (physique, protocoles, géométrie, moteur de session)
- `:app` — application Android (Compose, MapLibre, service BLE en foreground)

## Inspiration

L'idée de cette application s'inspire de cette vidéo :
https://www.youtube.com/watch?v=MO9frb3jFVw

## Documentation

Voir le dossier [`docs/`](docs/) (décisions, modèle de données, bilan des spikes).
