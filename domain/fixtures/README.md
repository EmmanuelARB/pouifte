# Fixtures

- `paris-small.pmtiles` (2.4 MB, gitignored like every *.pmtiles): regenerate with
  `pmtiles extract https://build.protomaps.com/20261205.pmtiles paris-small.pmtiles --bbox=2.34,48.85,2.36,48.86 --maxzoom=14`
  (go-pmtiles 1.31.2). If that daily build is gone, use any build and regenerate `expected-tiles.txt`.
- `expected-tiles.txt`: `z x y size sha256` of the bytes printed by `pmtiles tile` for some tiles,
  or `MISSING` when the tile is not in the archive. The header says 18 addressed tiles, 18 tile
  entries, 18 tile contents, gzip internal and tile compression, clustered.

Data: © OpenStreetMap contributors (ODbL), Protomaps basemap. `paris-small.pmtiles` is committed
(the only `*.pmtiles` allowed in git) so that `:domain:test` runs on a fresh clone.
