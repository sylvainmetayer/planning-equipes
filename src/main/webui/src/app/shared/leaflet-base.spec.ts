import * as L from 'leaflet';
import './leaflet-base';

describe('leaflet-base', () => {
  it('serves the marker images from leaflet-images whatever stylesheet is loaded', () => {
    // The linked stylesheet is what made Leaflet guess a wrong prefix. The
    // module links it once at import, which another spec may have undone: lay
    // one down here so the guess has something to read either way.
    const style = document.createElement('link');
    style.rel = 'stylesheet';
    style.href = 'leaflet.css';
    document.head.appendChild(style);

    try {
      const icon = L.marker([46.6, 2.5]).options.icon!.createIcon() as HTMLImageElement;

      expect(icon.getAttribute('src')).toBe('leaflet-images/marker-icon.png');
    } finally {
      style.remove();
    }
  });
});
