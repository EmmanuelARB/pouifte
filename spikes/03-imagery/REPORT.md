# Spike 03 — Street images along the route (Mapillary)

**Verdict: GO with limits.** Mapillary gives a usable image on about **half of the kilometres**,
with gaps of up to 51 km. That is enough for "an image that changes" during a session, provided the
app keeps the last image through the gaps. **Street View was not tested** (no Google Cloud
account).

Date: 2026-12-06. Route: ORS `cycling-road` Paris → Berlin (1 087 km), one sample per km.

## API and terms (official documentation, checked 2026-12-06)

- Image radius search: `graph.mapillary.com/images?lat&lng&radius` (**max 50 m**, up to 50
  results), client token in the `Authorization: OAuth` header (token in
  `secrets.properties`, never shown to workers or printed).
- Rate limit: 10 000 search requests per minute per app. The whole trip is 1 087 requests: no issue.
- Licence: **CC BY-SA 4.0** for user images (mapillary.com/terms: "Your use of any User Content
  provided by other users is subject to the Creative Commons Share Alike (CC BY-SA) license, unless
  we indicate otherwise"). Consequence: show "© Mapillary contributors, CC BY-SA" with the image.

## Coverage (`coverage.py`, worker; run by the supervisor)

| Measure | Value |
|---|---|
| km with any image within 50 m | 70.3 % |
| facing the direction of travel (±45°) | 31.5 % |
| 360° panorama (can be turned forward) | 18.6 % |
| only facing the wrong way | 20.2 % |
| none | 29.7 % |
| **usable (forward or panorama)** | **50.0 %** |
| age of usable images | < 1 year 41 %, 1–3 years 32 %, 3–5 years 12 %, > 5 years 15 % |
| median distance to the route point | 33.5 m |

Longest stretches without a usable image: 51 km (from km 862), 44 km (km 182), 38 km (km 40),
then 29, 28, 21 km. 1 087 requests took about 25 minutes, sequential with a 50 ms pause.

## Visual check (9 random images, looked at by the supervisor)

- Mostly **dashcam pictures through a windscreen**: bonnet, wiper, dashboard, sometimes a camera
  watermark with date and speed. They are recognisable roads, villages and landscapes (for example
  the "Krefeld" town sign at km 487), which is what the product needs, but it is not Street View
  quality.
- Panoramas are **equirectangular 2:1** with the car roof in the lower half: the app must crop or
  reproject the forward view around the image's compass angle, not show the raw panorama.
- "Wrong direction" images still show the place itself. They are acceptable when nothing better
  is available.
- Thumbnail URLs are signed CDN links. The app should store the **image id** and resolve the URL
  when needed.

## Consequences for the app

1. Per trip, at creation: one radius search per km, storing the chosen image id, kind and compass
   angle (about 1 000 requests, a few minutes, can run in the background with the map extraction).
2. During a session: fetch the image of the current km, keep the last one through gaps, preference
   order forward > panorama (cropped forward) > wrong direction.
3. Show the CC BY-SA attribution.
4. Street View remains an option for later. It needs a Google Cloud account with billing, and a
   quota cap as decided in the specification.

## Google pricing (official page, checked 2026-12-06)

From developers.google.com/maps/billing-and-pricing/pricing ("Maps pricing lists", USD, per
1 000 events, monthly):

| SKU | Free usage cap | Then |
|---|---|---|
| Static Street View (the image) | 10 000 | $7.00 |
| Street View Metadata (does an image exist here?) | unlimited | — |
| Maps SDK (Android map, the map fallback) | unlimited | — |

So a Street View coverage test along a trip costs nothing (metadata only). Showing one image per
km stays within the 10 000 free images per month as long as the daily quota cap of the
specification (300/day) is set. A billing account is still required.

## Not done

- Street View comparison (no account).
- Searching a wider area for the gaps (a bounding-box search, max 0.01 square degrees, could find
  images up to a few hundred metres off the route).
