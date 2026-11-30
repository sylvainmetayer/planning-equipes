import { espaceManifestUrl } from '../../core/api/espace-animateur-links';

/**
 * Lays `<link rel="manifest">` in the head, pointing at this espace's own
 * manifest (`/api/espace-animateur/{jeton}/manifeste.webmanifest`), and returns
 * the function that takes it off. The manifest lives under the person's token,
 * like every call of the espace, which is why it is set here and not in
 * `index.html`: no other screen offers « Ajouter à l'écran d'accueil ».
 * No cache and no offline mode: the shortcut only opens the espace.
 */
export function linkManifest(doc: Document, token: string): () => void {
  const link = doc.createElement('link');
  link.rel = 'manifest';
  link.href = espaceManifestUrl(token);
  doc.head.appendChild(link);
  return () => link.remove();
}
