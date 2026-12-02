// Leaflet plumbing shared by every map of the application: the default marker
// icon paths, and the OpenStreetMap tile layer with its attribution and its
// referrer policy.
//
// Extracted from `map-picker.ts` when the day map (issue #306) needed exactly
// the same two things. Neither is a detail: the icon paths are the only ones
// that survive an esbuild bundle, and the referrer policy below is a
// deployment constraint. Two copies of them would drift.
//
// Importing this module is what installs the icon defaults — same behaviour as
// before, one import away.

import * as L from 'leaflet';

// Leaflet's default marker icon references relative image paths that don't
// survive an esbuild bundle. Its images are copied to /leaflet-images by the
// "assets" entry in angular.json (same mechanism as the public/ folder), so
// point the default icon at that served path instead of importing the PNGs
// (esbuild has no loader configured for image imports here).
// The empty imagePath stops Leaflet guessing a prefix from its stylesheet: the
// bundled one names a hashed image, so the guess fell back on the URL of
// leaflet.css minus its file name, without the slash, and every marker broke.
L.Icon.Default.imagePath = '';
L.Icon.Default.mergeOptions({
  iconRetinaUrl: 'leaflet-images/marker-icon-2x.png',
  iconUrl: 'leaflet-images/marker-icon.png',
  shadowUrl: 'leaflet-images/marker-shadow.png',
});

// Leaflet's stylesheet is built apart (angular.json, `inject: false`) to keep
// it out of the initial bundle: the first map to load links it, once. Each map
// host clips its own overflow, so the frame before it applies stays in its box.
const leafletStyle = document.createElement('link');
leafletStyle.rel = 'stylesheet';
leafletStyle.href = 'leaflet.css';
document.head.append(leafletStyle);

/** Where a map opens with no point to show: France. */
export const CENTRE_FRANCE: L.LatLngTuple = [46.6, 2.5];

const TUILES_OSM = 'https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png';

/**
 * Adds the OpenStreetMap tiles to a map, with the attribution their licence
 * requires.
 *
 * The tiles stay light in dark mode on purpose: they are content, not chrome,
 * and darkening them would mean another tile provider rather than a variable
 * (see `site/src/docs/comprendre/vue-d-ensemble.md`).
 */
export function ajouterTuilesOsm(map: L.Map): L.TileLayer {
  return L.tileLayer(TUILES_OSM, {
    attribution:
      '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
    maxZoom: 19,
    // The server sends Referrer-Policy: no-referrer on every response, to
    // keep the espace animateur token — which travels in the URL — out of
    // outbound requests. But openstreetmap.org blocks tile traffic that
    // arrives with no Referer at all (https://osm.wiki/blocked), so the map
    // would come up blank. This per-tile policy wins over the document one
    // and still never sends the path: only the origin leaves, and only when
    // the tile request isn't a downgrade to http.
    referrerPolicy: 'strict-origin-when-cross-origin',
  }).addTo(map);
}
