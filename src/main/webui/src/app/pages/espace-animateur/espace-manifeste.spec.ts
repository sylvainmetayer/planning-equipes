import { describe, expect, it } from 'vitest';
import { linkManifest } from './espace-manifeste';

describe('linkManifest', () => {
  it("lays the espace's own manifest, token in the path only, and takes it off", () => {
    const unlink = linkManifest(document, 'abc123');
    const link = document.head.querySelector<HTMLLinkElement>('link[rel="manifest"]');
    expect(link?.getAttribute('href')).toBe('/api/espace-animateur/abc123/manifeste.webmanifest');
    unlink();
    expect(document.head.querySelector('link[rel="manifest"]')).toBeNull();
  });
});
