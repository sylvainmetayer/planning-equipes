import { describe, expect, it } from 'vitest';
import { buildEtapesDefs, emplacementDe, estAtterrissage } from './etapes';

describe('emplacementDe', () => {
  it.each([
    ['/stands', 'preparer', 'stands'],
    ['/stands/s1?modifier=1', 'preparer', 'stands'],
    ['/stands?onglet=lieux', 'preparer', 'lieux'],
    ['/stands?onglet=typologies', 'preparer', 'lieux'],
    ['/calendrier', 'preparer', 'calendrier'],
    ['/animateurs', 'preparer', 'animateurs'],
    ['/animateurs/a1', 'preparer', 'animateurs'],
    ['/animateurs?onglet=competences', 'preparer', 'competences'],
    ['/animateurs?onglet=covoiturage', 'preparer', 'disponibilites'],
    ['/journee?onglet=calculer', 'calculer', 'lancer'],
    ['/journee?onglet=versions', 'calculer', 'versions'],
    ['/comparer?a=1', 'calculer', 'versions'],
    ['/regles', 'calculer', 'regles'],
    ['/regles?onglet=verrouillages', 'calculer', 'verrouillages'],
    ['/journee?vue=stand', 'relire', 'planning'],
    ['/relire', 'relire', 'journees'],
    ['/relire/2027-08-12', 'relire', 'journees'],
    ['/relire/edition', 'relire', 'edition'],
    ['/diagnostic?onglet=risques', 'relire', 'edition'],
    ['/publication', 'diffuser', 'publier'],
    ['/publication?onglet=documents', 'diffuser', 'documents'],
    ['/echanges', 'diffuser', 'echanges'],
    ['/aujourdhui', 'jourj', 'aujourdhui'],
    ['/parametres?onglet=mural', 'jourj', 'mural'],
    ['/mesures', 'bilan', 'realise'],
    ['/mesures?vue=indicateurs', 'bilan', 'mesures'],
    ['/fichiers?onglet=archive', 'bilan', 'archive'],
  ])('files %s under %s › %s', (url, etape, onglet) => {
    expect(emplacementDe(url)).toEqual({ etape, onglet });
  });

  // The quiet menu's pages are in no step: no tab strip, no column.
  it.each([
    '/parametres',
    '/parametres?onglet=comptes',
    '/editions',
    '/fichiers',
    '/aide',
    '/etat-edition',
    '/debug',
  ])('files %s under no step', (url) => {
    expect(emplacementDe(url)).toBeNull();
  });
});

describe('buildEtapesDefs', () => {
  it('names a tab of a step the address of a screen that files back under that tab', () => {
    for (const def of buildEtapesDefs()) {
      for (const onglet of def.onglets) {
        const query = new URLSearchParams(onglet.queryParams).toString();
        const lieu = emplacementDe(query ? `${onglet.route}?${query}` : onglet.route);
        // « Dupliquer vers l'édition suivante » opens the Éditions page, which is the menu's.
        if (onglet.id === 'dupliquer') {
          continue;
        }
        expect(lieu, `${def.id} › ${onglet.id}`).toEqual({ etape: def.id, onglet: onglet.id });
      }
    }
  });

  it('puts Préparer in two groups, the place then the people', () => {
    const groupes = buildEtapesDefs()[0].onglets.map((onglet) => onglet.groupe);

    expect(groupes).toEqual(['lieu', 'lieu', 'lieu', 'personnes', 'personnes', 'personnes']);
  });
});

describe('estAtterrissage', () => {
  const defs = buildEtapesDefs();

  it('is the screen of the first tab of a step, whatever view state it carries', () => {
    expect(estAtterrissage(defs, '/stands')).toBe('preparer');
    expect(estAtterrissage(defs, '/stands?sort=nom&dir=asc')).toBe('preparer');
    expect(estAtterrissage(defs, '/journee?onglet=calculer')).toBe('calculer');
    expect(estAtterrissage(defs, '/relire')).toBe('relire');
    expect(estAtterrissage(defs, '/publication')).toBe('diffuser');
  });

  it('is not a second tab, nor a fiche, nor a screen of the menu', () => {
    expect(estAtterrissage(defs, '/stands?onglet=lieux')).toBeNull();
    expect(estAtterrissage(defs, '/stands/s1')).toBeNull();
    expect(estAtterrissage(defs, '/relire/2027-08-12')).toBeNull();
    expect(estAtterrissage(defs, '/parametres')).toBeNull();
  });
});
