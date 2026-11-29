// The six steps of the edition's cycle as the shell draws them: the band of
// steps, the tabs of each, and which step an address belongs to. Data, kept
// apart from the shell that renders it. A step's tabs are links to screens that
// kept their addresses (`?onglet=`, `?vue=`): nothing here is a route of its own.
//
// Built lazily (called from a constructor, never at module scope): `$localize`
// resolves from whatever `loadTranslations()` registered at call time.

import { EtapeId } from '../core/fil-edition';

export interface OngletEtape {
  id: string;
  label: string;
  route: string;
  queryParams?: Record<string, string>;
  /** Préparer's two groups; absent where a step has one. */
  groupe?: 'lieu' | 'personnes';
}

export interface EtapeDef {
  id: EtapeId;
  label: string;
  icon: string;
  onglets: OngletEtape[];
}

function onglet(
  id: string,
  label: string,
  route: string,
  queryParams?: Record<string, string>,
  groupe?: OngletEtape['groupe'],
): OngletEtape {
  return { id, label, route, queryParams, groupe };
}

export function buildEtapesDefs(): EtapeDef[] {
  return [
    {
      id: 'preparer',
      label: $localize`:@@nav.group.preparer:Préparer`,
      icon: 'inventory',
      onglets: [
        onglet('stands', $localize`:@@nav.link.stands:Stands`, '/stands', undefined, 'lieu'),
        onglet(
          'lieux',
          $localize`:@@fil.onglet.lieux:Lieux et typologies`,
          '/stands',
          { onglet: 'lieux' },
          'lieu',
        ),
        onglet(
          'calendrier',
          $localize`:@@nav.link.calendrier:Calendrier`,
          '/calendrier',
          undefined,
          'lieu',
        ),
        onglet(
          'animateurs',
          $localize`:@@nav.link.animateurs:Animateurs`,
          '/animateurs',
          undefined,
          'personnes',
        ),
        onglet(
          'competences',
          $localize`:@@nav.link.competences:Compétences`,
          '/animateurs',
          { onglet: 'competences' },
          'personnes',
        ),
        onglet(
          'disponibilites',
          $localize`:@@nav.link.disponibilites:Disponibilités`,
          '/animateurs',
          { onglet: 'disponibilites' },
          'personnes',
        ),
      ],
    },
    {
      id: 'calculer',
      label: $localize`:@@fil.etape.calculer:Calculer`,
      icon: 'play_circle',
      onglets: [
        onglet('lancer', $localize`:@@fil.onglet.lancer:Lancer et résultat`, '/journee', {
          onglet: 'calculer',
        }),
        onglet('versions', $localize`:@@nav.link.versions:Versions du plan`, '/journee', {
          onglet: 'versions',
        }),
        onglet('regles', $localize`:@@nav.entry.regles:Règles`, '/regles', { onglet: 'regles' }),
        onglet(
          'ajustements',
          $localize`:@@consignesSolveur.onglet.ajustements:Ajustements`,
          '/regles',
          {
            onglet: 'ajustements',
          },
        ),
        onglet(
          'verrouillages',
          $localize`:@@consignesSolveur.onglet.verrouillages:Verrouillages`,
          '/regles',
          { onglet: 'verrouillages' },
        ),
        onglet('consignes', $localize`:@@consignesSolveur.onglet.consignes:Consignes`, '/regles', {
          onglet: 'consignes',
        }),
      ],
    },
    {
      id: 'relire',
      label: $localize`:@@fil.etape.relire:Relire`,
      icon: 'fact_check',
      onglets: [
        onglet('journees', $localize`:@@fil.onglet.journees:Les journées`, '/relire'),
        onglet('edition', $localize`:@@fil.onglet.edition:Toute l'édition`, '/relire/edition'),
        onglet('planning', $localize`:@@fil.onglet.planning:Planning détaillé`, '/journee'),
      ],
    },
    {
      id: 'diffuser',
      label: $localize`:@@nav.group.diffuser:Diffuser`,
      icon: 'campaign',
      onglets: [
        onglet('publier', $localize`:@@fil.onglet.publier:Publier`, '/publication', {
          onglet: 'envoyer',
        }),
        onglet('documents', $localize`:@@diffuser.onglet.documents:Documents`, '/publication', {
          onglet: 'documents',
        }),
        onglet('echanges', $localize`:@@nav.link.echanges:Échanges`, '/echanges'),
      ],
    },
    {
      id: 'jourj',
      label: $localize`:@@fil.etape.jourj:Jour J`,
      icon: 'emergency',
      onglets: [
        onglet('aujourdhui', $localize`:@@nav.link.aujourdhui:Aujourd'hui`, '/aujourdhui'),
        onglet('mural', $localize`:@@parametres.onglet.mural:Affichage mural`, '/parametres', {
          onglet: 'mural',
        }),
      ],
    },
    {
      id: 'bilan',
      label: $localize`:@@fil.etape.bilan:Bilan`,
      icon: 'balance',
      onglets: [
        onglet('realise', $localize`:@@fil.onglet.realise:Réalisé et prévu`, '/mesures'),
        onglet('mesures', $localize`:@@nav.link.mesures:Mesures d'édition`, '/mesures', {
          vue: 'indicateurs',
        }),
        onglet('archive', $localize`:@@fichiers.onglet.archive:Archive`, '/fichiers', {
          onglet: 'archive',
        }),
        onglet(
          'dupliquer',
          $localize`:@@fil.onglet.dupliquer:Dupliquer vers l'édition suivante`,
          '/editions',
        ),
      ],
    },
  ];
}

/** Where an address sits in the cycle: its step and the tab that holds it, `null` for the quiet menu's pages. */
export interface Emplacement {
  etape: EtapeId;
  onglet: string;
}

/** The path of an address, without its query, fragment or trailing slash. */
function cheminDe(url: string): string {
  const chemin = url.split(/[?#]/)[0].replace(/\/+$/, '');
  return chemin === '' ? '/' : chemin;
}

/**
 * The step and tab an address belongs to. Pure: reads the path and the one
 * query key that selects a tab on each screen.
 */
export function emplacementDe(url: string): Emplacement | null {
  const chemin = cheminDe(url);
  const query = new URLSearchParams(url.split('#')[0].split('?')[1] ?? '');
  const onglet = query.get('onglet');
  const vue = query.get('vue');
  if (chemin === '/stands' || chemin.startsWith('/stands/')) {
    return {
      etape: 'preparer',
      onglet: onglet === 'lieux' || onglet === 'typologies' ? 'lieux' : 'stands',
    };
  }
  if (chemin === '/calendrier') {
    return { etape: 'preparer', onglet: 'calendrier' };
  }
  if (chemin === '/animateurs' || chemin.startsWith('/animateurs/')) {
    let id = 'animateurs';
    if (onglet === 'competences') {
      id = 'competences';
    } else if (onglet === 'disponibilites' || onglet === 'covoiturage') {
      id = 'disponibilites';
    }
    return { etape: 'preparer', onglet: id };
  }
  if (chemin === '/journee') {
    if (onglet === 'calculer') {
      return { etape: 'calculer', onglet: 'lancer' };
    }
    return onglet === 'versions'
      ? { etape: 'calculer', onglet: 'versions' }
      : { etape: 'relire', onglet: 'planning' };
  }
  if (chemin === '/comparer') {
    return { etape: 'calculer', onglet: 'versions' };
  }
  if (chemin === '/regles') {
    return {
      etape: 'calculer',
      onglet: ['ajustements', 'verrouillages', 'consignes'].includes(onglet ?? '')
        ? (onglet as string)
        : 'regles',
    };
  }
  if (chemin === '/relire' || chemin.startsWith('/relire/')) {
    return { etape: 'relire', onglet: chemin === '/relire/edition' ? 'edition' : 'journees' };
  }
  if (chemin === '/diagnostic') {
    return { etape: 'relire', onglet: 'edition' };
  }
  if (chemin === '/publication') {
    return { etape: 'diffuser', onglet: onglet === 'documents' ? 'documents' : 'publier' };
  }
  if (chemin === '/echanges') {
    return { etape: 'diffuser', onglet: 'echanges' };
  }
  if (chemin === '/aujourdhui') {
    return { etape: 'jourj', onglet: 'aujourdhui' };
  }
  if (chemin === '/parametres' && onglet === 'mural') {
    return { etape: 'jourj', onglet: 'mural' };
  }
  if (chemin === '/mesures') {
    return { etape: 'bilan', onglet: vue === 'indicateurs' ? 'mesures' : 'realise' };
  }
  if (chemin === '/fichiers' && onglet === 'archive') {
    return { etape: 'bilan', onglet: 'archive' };
  }
  return null;
}

/** The address each step opens on: its first tab, the one the « À traiter » column lives on. */
export function atterrissageDe(defs: readonly EtapeDef[], etape: EtapeId): EtapeDef['onglets'][0] {
  return (defs.find((def) => def.id === etape) as EtapeDef).onglets[0];
}

/** Whether an address is a step's landing: the screen of its first tab, whatever view state it carries. */
export function estAtterrissage(defs: readonly EtapeDef[], url: string): EtapeId | null {
  const lieu = emplacementDe(url);
  const def = defs.find((candidate) => candidate.id === lieu?.etape);
  const premier = def?.onglets[0];
  return def && premier && lieu?.onglet === premier.id && cheminDe(url) === premier.route
    ? def.id
    : null;
}
