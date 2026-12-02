import * as L from 'leaflet';
import './leaflet-base';

describe('leaflet-base', () => {
  it('serves the marker images from leaflet-images whatever stylesheet is loaded', () => {
    // The lazily linked stylesheet is what made Leaflet guess a wrong prefix.
    expect(document.querySelector('link[href$="leaflet.css"]')).not.toBeNull();

    const marker = L.marker([46.6, 2.5]);
    const icon = marker.options.icon!.createIcon() as HTMLImageElement;

    expect(icon.getAttribute('src')).toBe('leaflet-images/marker-icon.png');
  });
});
