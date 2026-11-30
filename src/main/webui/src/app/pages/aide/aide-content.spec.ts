import { describe, expect, it } from 'vitest';
import { Routes } from '@angular/router';
import { buildHelpSections, filterHelpSections } from './aide-content';
import { HelpSection } from './help-section';
import { helpBlockText } from '../../shared/help-blocks';
import { buildRaccourcisNavigation } from '../../core/keyboard-shortcuts';
import { buildNavGroups } from '../../shell/nav-groups';
import { routes } from '../../app.routes';

/**
 * Every path the router declares *and renders a page for*, children flattened
 * onto their parent. Pure redirections (`/decoupage`, `/validateur-yaml`, the
 * `**` catch-all…) are left out on purpose: the guide names several of those
 * screens, and a link landing on a redirect sends the reader somewhere other
 * than the screen it just named — which is exactly what this list must catch.
 */
function declaredPaths(table: Routes, prefix = ''): string[] {
  return table.flatMap((route) => {
    const path = [prefix, route.path ?? ''].filter(Boolean).join('/');
    const rendered = route.loadComponent !== undefined || route.component !== undefined;
    return [...(rendered ? [path] : []), ...declaredPaths(route.children ?? [], path)];
  });
}

/**
 * The screens of the admin shell: the ones this guide is about. The espace
 * animateur has a guide of its own, and the login and legal pages are read
 * without it.
 */
function adminPaths(): string[] {
  const shell = routes.find((route) => route.path === '' && route.children !== undefined);
  return declaredPaths(shell?.children ?? []);
}

/** Every string of a section, so the tests can assert on its whole content. */
function textOf(section: HelpSection): string {
  return JSON.stringify(section);
}

describe('buildHelpSections', () => {
  const sections = buildHelpSections();

  it('names, for every route carrying data.aide, a section that exists', () => {
    const ids = sections.map((section) => section.id);
    const shell = routes.find((route) => route.path === '' && route.children !== undefined);
    const named = (shell?.children ?? []).filter((route) => route.data?.['aide'] !== undefined);
    expect(named.length).toBeGreaterThan(10);
    for (const route of named) {
      expect(ids, `route ${route.path}`).toContain(route.data?.['aide']);
    }
  });

  it('tells how to place or rule out someone without a forced assignment', () => {
    const section = sections.find((candidate) => candidate.id === 'sans-affectation-forcee')!;
    expect(textOf(section)).toContain('verrouillez');
    expect(textOf(section)).toContain('indisponibilités');
  });

  it('defines each word of the screens in one sentence, found by the search', () => {
    const lexique = sections.find((section) => section.id === 'mots-de-l-application')!;
    const [bloc] = lexique.blocks;
    expect(bloc.kind).toBe('definitions');
    const items = bloc.kind === 'definitions' ? bloc.items : [];
    expect(items.map((item) => item.term)).toEqual(
      expect.arrayContaining([
        'Typologie',
        'Polyvalent',
        'Phase',
        'Relue, figée',
        'Écart',
        'Gabarit',
        'Lieu',
        'Calcul',
      ]),
    );
    for (const item of items) {
      // One sentence: a single full stop, at the end.
      expect(item.text.match(/\. /g), item.term).toBeNull();
      expect(item.text.endsWith('.'), item.term).toBe(true);
    }
    // One word for a rule the plan can never break, and the menu's names.
    expect(textOf(lexique)).toContain('Règle obligatoire');
    expect(JSON.stringify(sections)).not.toMatch(
      /règles? impératives?|règles? dures?|onglet Qualité|page Problèmes|mode jour J/i,
    );
    // « Verrou » for the locks, « figé » for the phase: « geler » says neither.
    expect(JSON.stringify(sections)).not.toMatch(/\b(gel(er|ez|é|ée|ées|és)|gèle)\b/i);
    expect(filterHelpSections(sections, 'gabarit').map((each) => each.id)).toContain(
      'mots-de-l-application',
    );
  });

  it('gives every section a unique anchor id', () => {
    const ids = sections.map((section) => section.id);
    expect(new Set(ids).size).toBe(ids.length);
  });

  it('gives every link exactly one destination: an in-app route or an external href', () => {
    const links = sections.flatMap((section) => section.links);
    expect(links.length).toBeGreaterThan(0);
    for (const link of links) {
      if (link.route !== undefined) {
        expect(link.href).toBeUndefined();
        expect(link.route.startsWith('/')).toBe(true);
      } else {
        expect(link.href).toMatch(/^(https:|mailto:)/);
      }
    }
  });

  it('only sends the reader to screens the router actually declares', () => {
    const declared = new Set(declaredPaths(routes));
    for (const link of sections.flatMap((section) => section.links)) {
      if (link.route !== undefined) {
        expect(declared).toContain(link.route.slice(1));
      }
    }
  });

  /**
   * A screen no link of the guide names is a screen nobody finds from here:
   * the history, the MCP page and the locations were exactly that until they
   * were written. The guide itself is the one exception — a reader who is on
   * it has already arrived.
   */
  // A route carrying a parameter (the fiche of one animateur) names nobody
  // until a person is chosen: the guide says how to reach it instead.
  it('links every admin screen at least once, the guide and the per-person routes apart', () => {
    const linked = new Set(
      sections
        .flatMap((section) => section.links)
        .map((link) => link.route)
        .filter((route): route is string => route !== undefined)
        .map((route) => route.slice(1)),
    );
    expect(
      adminPaths().filter((path) => path !== 'aide' && !path.includes(':') && !linked.has(path)),
    ).toEqual([]);
  });

  it('answers « who changed this? » with the action history, and its limits', () => {
    const section = sections.find((candidate) => candidate.id === 'historique-des-actions');
    expect(section).toBeDefined();
    const text = textOf(section as HelpSection);
    // The five authors, named as the screen's own filter buttons name them.
    for (const acteur of [
      'Administration',
      'Animateurs',
      'Non identifié',
      'Assistant',
      'Application',
    ]) {
      expect(text, acteur).toContain(acteur);
    }
    // The two things a line deliberately does not carry: no value, no identity.
    expect(text).toContain('Aucune valeur');
    expect(text).toContain('ne nomme plus personne');
    // The window the page loads, which is what makes a fruitless search
    // ambiguous, and the retention that bounds the table.
    expect(text).toContain('deux cents dernières actions');
    expect(text).toContain('quatre-vingt-dix jours');
    // Read-only by construction: the guide must not suggest a cleanup button.
    expect(text).toContain("aucun bouton de cet écran n'efface");
    for (const mot of ['historique', 'journal', 'refusée']) {
      expect(
        filterHelpSections(sections, mot).map((each) => each.id),
        mot,
      ).toContain('historique-des-actions');
    }
  });

  it('says what the MCP key opens, and what it can never read', () => {
    const section = sections.find((candidate) => candidate.id === 'assistant-mcp');
    expect(section).toBeDefined();
    const text = textOf(section as HelpSection);
    // Revealing the key is a password-protected, two-minute affair.
    expect(text).toContain('mot de passe administrateur');
    expect(text).toContain('deux minutes');
    // It is a full write access, and the guide must not sell it as a read-only view.
    expect(text).toContain('écriture comprise');
    // The confidentiality contract, which is why MCP can be offered at all.
    expect(text).toContain('Ni nom, ni prénom, ni date de naissance, ni adresse e-mail');
    // And what an assistant does is traced, where the previous section reads it.
    expect(text).toContain('historique des actions');
    expect((section as HelpSection).links.map((link) => link.route)).toContain('/parametres');
    for (const mot of ['assistant', 'MCP', 'clé']) {
      expect(
        filterHelpSections(sections, mot).map((each) => each.id),
        mot,
      ).toContain('assistant-mcp');
    }
  });

  it('walks the whole cycle in getting started, not just up to the export', () => {
    const section = sections.find((candidate) => candidate.id === 'prise-en-main');
    expect(section).toBeDefined();
    const text = textOf(section as HelpSection);
    // The two windows an organiser opens and closes by hand: they are the only
    // places an animateur writes anything, and they were missing here.
    expect(text).toContain('Ouvrir la collecte des disponibilités');
    expect(text).toContain('fermer la collecte');
    // The fair is open by default (`V42__foire_ouverture.sql`), so the step is
    // a check, not an action: a reader must not go looking for a switch to flip.
    expect(text).toContain('foire au planning est ouverte');
    expect(text).not.toContain('Ouvrir la foire');
    // The cycle does not end at the export: it ends at a schedule people have
    // received and acknowledged.
    expect(text).toContain('Publier');
    expect(text).toContain('accusés de réception');
    // Entering the staff is the very first thing the cycle does, and the CSV
    // import is one of the two ways to do it: naming it only in its own
    // section would hide it from the one reader who has not started yet.
    expect(text).toContain('fichier CSV');
    // Nothing on a reference screen refuses in silence, and the cycle says so
    // where the reader is about to type for the first time.
    expect(text).toContain('avertissement');
    // The « notify » box mails the espace link: it has nothing to send before
    // the records exist, so the order of the steps is part of the content.
    // `indexOf` returns -1 for a label that moved, which is below every real
    // index: without these two assertions the ordering one would pass on a
    // section that no longer holds either step.
    expect(text).toContain('Saisir les référentiels');
    expect(text).toContain('Ouvrir la collecte');
    expect(text.indexOf('Saisir les référentiels')).toBeLessThan(
      text.indexOf('Ouvrir la collecte'),
    );
  });

  /**
   * The permanent subscription is offered from the espace, but the person who
   * gets asked "why is my calendar not updating?" is the organiser, and the
   * answer — publish — is only theirs to act on.
   */
  it('answers the calendar subscription from the admin side, not only in the espace help', () => {
    const section = sections.find((candidate) => candidate.id === 'foire-au-planning');
    const text = textOf(section as HelpSection);
    expect(text).toContain('Abonnement au calendrier');
    expect(text).toContain('planning publié');
    // The two credentials are rotated separately server-side; saying otherwise
    // would send an organiser to regenerate the wrong one.
    expect(text).toContain('ne coupe pas son abonnement');
    // And it is findable by the words somebody would actually type.
    const ids = filterHelpSections(sections, 'agenda').map((found) => found.id);
    expect(ids).toContain('foire-au-planning');
  });

  it('lists the CSV import where an organiser looks for imports', () => {
    const outils = sections.find((candidate) => candidate.id === 'echanges');
    expect(textOf(outils as HelpSection)).toContain('Import CSV des animateurs');
    const routes = (outils as HelpSection).links.map((link) => link.route);
    expect(routes).toContain('/fichiers');
  });

  /**
   * The import screen deep-links to `/aide#import-csv-animateurs`. A link that
   * lands on nothing is worse than no link, so the anchor is asserted here and
   * not only in the E2E — and the section has to be its own, not a paragraph
   * lost inside « Données de référence », which is where it started.
   */
  it('gives the CSV import an anchor of its own, reachable by that exact id', () => {
    const section = sections.find((candidate) => candidate.id === 'import-csv-animateurs');
    expect(section).toBeDefined();
    const text = textOf(section as HelpSection);
    // What the screen's own help text claims, said again where the link lands.
    expect(text).toContain('« | »');
    expect(text).toContain('typologie:REFERENT');
    expect(text).toContain('date de naissance');
    expect(text).toContain("Télécharger un fichier d'exemple");
    // And nothing else still explains the import from inside another section.
    const data = sections.find((candidate) => candidate.id === 'donnees');
    expect(textOf(data as HelpSection)).not.toContain('CSV UTF-8');
    // The two words a lost user types into the search box of this very page.
    expect(filterHelpSections(sections, 'CSV')).toContainEqual(section);
    expect(filterHelpSections(sections, 'tableur')).toContainEqual(section);
  });

  it('covers the solver configuration and how to read a score', () => {
    const ids = sections.map((section) => section.id);
    expect(ids).toContain('configuration-solveur');
    expect(ids).toContain('lire-les-resultats');
    expect(ids).toContain('tuner');
  });

  it('documents the keyboard shortcuts, and can be found by looking for them', () => {
    const section = sections.find((candidate) => candidate.id === 'raccourcis-clavier');
    expect(section).toBeDefined();
    const text = textOf(section as HelpSection);
    // The entry points, spelled the way a reader would look for them.
    for (const raccourci of ['Ctrl+K', 'Ctrl+Entrée', 'Échap']) {
      expect(text).toContain(raccourci);
    }
    // The `g` + letter table itself, not just a mention that one exists.
    for (const raccourci of buildRaccourcisNavigation()) {
      expect(text).toContain(`g ${raccourci.touche}`);
    }
    // Both words a lost user types into the search box of this very page.
    expect(filterHelpSections(sections, 'raccourci')).toContainEqual(section);
    expect(filterHelpSections(sections, 'clavier')).toContainEqual(section);
  });

  it('spells out the edge cases of the manual adjustments, not just what the four types are', () => {
    const section = sections.find((candidate) => candidate.id === 'ajustements-manuels');
    expect(section).toBeDefined();
    const text = textOf(section as HelpSection);

    // The four types, each with what it actually covers.
    for (const type of ['Incompatibilité', 'Affinité', 'Arrivée groupée']) {
      expect(text).toContain(type);
    }
    // The traps: any-one-of semantics, slot-not-stand, the empty scope, the
    // deleted slot, what is refused and what deliberately is not.
    expect(text).toContain('Elle porte sur le créneau, pas sur le stand');
    expect(text).toContain('créneau supprimé');
    expect(text).toContain("refusés à l'enregistrement");
    expect(text).toContain('réenregistrer sous son propre identifiant');
  });

  it('sets manual adjustments apart from locks, in a box, before the four types', () => {
    const section = sections.find((candidate) => candidate.id === 'ajustements-manuels')!;
    const callout = section.blocks.find((block) => block.kind === 'callout');
    expect(callout).toBeDefined();
    expect(callout?.kind === 'callout' && callout.title).toBe(
      'Ajustement manuel ou verrouillage ?',
    );
    // Before the solve versus after it, a rule versus a freeze — and the
    // practical answer, since that is what a reader came for.
    const text = callout?.kind === 'callout' ? callout.text : '';
    expect(text).toContain('avant le calcul');
    expect(text).toContain('déjà calculé');
    expect(text).toContain('ne verrouille jamais une place vide');
    expect(text).toContain('En pratique');
    expect(section.blocks.indexOf(callout!)).toBeLessThan(
      section.blocks.findIndex((block) => block.kind === 'definitions'),
    );
    // The lock definition of the solver section points back at it.
    const config = sections.find((each) => each.id === 'configuration-solveur')!;
    const verrous = config.blocks
      .flatMap((b) => (b.kind === 'definitions' ? b.items : []))
      .find((d) => d.term === 'Verrouillages')!;
    expect(verrous.text).toContain('Ajustement manuel ou verrouillage ?');
    // And the search finds the section by either word.
    for (const mot of ['verrouillage', 'conserve', 'ajustement']) {
      expect(
        filterHelpSections(sections, mot).map((each) => each.id),
        mot,
      ).toContain('ajustements-manuels');
    }
  });
});

describe('filterHelpSections', () => {
  const sections = buildHelpSections();

  it('returns everything for an empty or blank query', () => {
    expect(filterHelpSections(sections, '')).toHaveLength(sections.length);
    expect(filterHelpSections(sections, '   ')).toHaveLength(sections.length);
  });

  it('matches text hidden inside blocks, not just titles', () => {
    // "vacation" only ever appears in paragraph and definition bodies.
    const matches = filterHelpSections(sections, 'vacation');
    expect(matches.length).toBeGreaterThan(0);
    expect(matches.every((section) => textOf(section).includes('vacation'))).toBe(true);
    expect(matches.some((section) => !section.title.includes('vacation'))).toBe(true);
  });

  it('requires each term separately, not the whole phrase', () => {
    const matches = filterHelpSections(sections, 'score dur');
    expect(matches.length).toBeGreaterThan(0);
    expect(matches.every((section) => textOf(section).includes('score'))).toBe(true);
  });

  it('ignores case and diacritics', () => {
    expect(filterHelpSections(sections, 'DECOUPAGE')).toEqual(
      filterHelpSections(sections, 'découpage'),
    );
  });

  it('requires every term of a multi-word query', () => {
    const both = filterHelpSections(sections, 'solveur zzzzz');
    expect(both).toHaveLength(0);
  });

  it('keeps getting started among the hits for « foire », which its last step names', () => {
    const ids = filterHelpSections(sections, 'foire').map((section) => section.id);
    expect(ids).toContain('foire-au-planning');
    expect(ids).toContain('prise-en-main');
    expect(ids).not.toContain('raccourcis-clavier');
  });

  it('returns nothing rather than everything when no section matches', () => {
    expect(filterHelpSections(sections, 'zzzzz')).toHaveLength(0);
  });
});

describe('parametrer-pour-un-planning-complet', () => {
  const sections = buildHelpSections();
  const section = sections.find((each) => each.id === 'parametrer-pour-un-planning-complet')!;

  it('sits between the solver configuration and the results', () => {
    const ids = sections.map((each) => each.id);
    expect(ids.indexOf('parametrer-pour-un-planning-complet')).toBe(
      ids.indexOf('configuration-solveur') + 1,
    );
    expect(ids.indexOf('parametrer-pour-un-planning-complet')).toBe(
      ids.indexOf('lire-les-resultats') - 1,
    );
  });

  it('names the three levers and the order to check them in', () => {
    const text = section.blocks.flatMap(helpBlockText).join('\n');
    expect(text).toContain('effectif par fenêtre');
    expect(text).toContain('La pause légale : un trou, ou un relais');
    expect(text).toContain("lu d'un tenant");
    // A real ordered list: the numbering is the browser's, not the text's,
    // and a screen reader announces it as such.
    const etapes = section.blocks.find((block) => block.kind === 'steps')!;
    expect(etapes.kind === 'steps' && etapes.items).toHaveLength(5);
    expect(etapes.kind === 'steps' && etapes.items[0]).toMatch(/^Besoin en animateurs/);
    expect(etapes.kind === 'steps' && etapes.items[4]).toMatch(/^Fragilité, puis Problèmes/);
  });

  it('links every screen the guide names, and only real routes', () => {
    expect(section.links.map((link) => link.route)).toEqual([
      '/stands',
      '/calendrier',
      '/regles',
      '/diagnostic',
      '/diagnostic',
      '/diagnostic',
      '/diagnostic',
    ]);
    // Four screens became two pages: a link names which tab or rendering.
    expect(section.links.map((link) => link.queryParams)).toEqual([
      undefined,
      undefined,
      undefined,
      { onglet: 'besoin' },
      undefined,
      { onglet: 'risques', section: 'fragilite' },
      { onglet: 'repas-pauses' },
    ]);
  });

  it('is found by the words an organiser would type', () => {
    for (const mot of [
      'effectif par fenêtre',
      'pause légale',
      'relais',
      'relève de midi',
      'le moindre écart',
    ]) {
      expect(
        filterHelpSections(sections, mot).map((each) => each.id),
        mot,
      ).toContain('parametrer-pour-un-planning-complet');
    }
  });

  it('tells the stand and legal definitions about the new fields, without duplicating the guide', () => {
    const data = sections.find((each) => each.id === 'donnees')!;
    const stands = data.blocks
      .flatMap((b) => (b.kind === 'definitions' ? b.items : []))
      .find((d) => d.term === 'Stands')!;
    expect(stands.text).toContain('son propre effectif');
    const config = sections.find((each) => each.id === 'configuration-solveur')!;
    const legaux = config.blocks
      .flatMap((b) => (b.kind === 'definitions' ? b.items : []))
      .find((d) => d.term === 'Paramètres légaux')!;
    expect(legaux.text).toContain('la durée de la pause légale');
    expect(legaux.text).toContain("Rien n'impose d'écart entre deux vacations");
    // The measured figure lives in the guide only.
    expect(legaux.text).not.toContain('quarante-quatre');
  });
});

/**
 * The short help of every screen (Q51): one section per page of the menu and
 * per tab that answers a question of its own, named by the routes' `data`.
 */
describe('short help per screen', () => {
  const sections = buildHelpSections();
  const ids = new Set(sections.map((section) => section.id));
  const shell = routes.find((route) => route.path === '' && route.children !== undefined);
  const children = shell?.children ?? [];

  /** What the toolbar's « ? » opens on a page and a tab: the shell's own resolution, replayed. */
  function helpOf(path: string, tab: string | null): string | undefined {
    const route = children.find(
      (child) => `/${child.path}` === path || (child.path === '' && path === '/'),
    );
    const byTab = (route?.data?.['aideOnglets'] as Record<string, string> | undefined)?.[tab ?? ''];
    return byTab ?? (route?.data?.['aide'] as string | undefined);
  }

  it('gives every page of the menu a short help', () => {
    for (const link of buildNavGroups().flatMap((group) => group.links)) {
      expect(helpOf(link.path, null), link.path).toMatch(/^ecran-/);
    }
  });

  it('gives every tab of the menu a help of its own, not its page’s', () => {
    for (const link of buildNavGroups().flatMap((group) => group.links)) {
      for (const tab of (link.tabs ?? []).filter((candidate) => candidate.param === 'onglet')) {
        const help = helpOf(link.path, tab.value);
        expect(ids.has(help ?? ''), `${link.path}?onglet=${tab.value}`).toBe(true);
        // A tab that is the page's default may share its help; any other must have its own.
        if (help === helpOf(link.path, null)) {
          expect(help, `${link.path}?onglet=${tab.value}`).toMatch(/^ecran-/);
        }
      }
    }
  });

  it('names, in the routes, only sections that exist', () => {
    for (const route of children) {
      const named = [
        route.data?.['aide'],
        ...Object.values((route.data?.['aideOnglets'] as Record<string, string>) ?? {}),
      ].filter((id): id is string => typeof id === 'string');
      for (const id of named) {
        expect(ids, `route ${route.path}`).toContain(id);
      }
    }
  });

  it('leaves no short help without a screen to open it', () => {
    const named = new Set(
      children.flatMap((route) => [
        route.data?.['aide'] as string,
        ...Object.values((route.data?.['aideOnglets'] as Record<string, string>) ?? {}),
      ]),
    );
    const orphans = sections
      .filter((section) => section.id.startsWith('ecran-') && !named.has(section.id))
      .map((section) => section.id);
    expect(orphans).toEqual([]);
  });

  it('keeps a detailed section reachable: from a route, or from a short help’s link', () => {
    const named = new Set(
      children.flatMap((route) => [
        route.data?.['aide'] as string,
        ...Object.values((route.data?.['aideOnglets'] as Record<string, string>) ?? {}),
      ]),
    );
    const linked = new Set(sections.flatMap((section) => section.links.map((l) => l.fragment)));
    // Read from the guide's own page (no screen of its own): the way in, the shortcuts, the contact.
    const guideOnly = new Set(['prise-en-main', 'raccourcis-clavier', 'contact']);
    const unreachable = sections
      .filter((section) => !section.id.startsWith('ecran-'))
      .map((section) => section.id)
      .filter((id) => !named.has(id) && !linked.has(id) && !guideOnly.has(id));
    expect(unreachable).toEqual([]);
  });

  it('keeps each short help short: a gesture, the screen, the guide of the site', () => {
    for (const section of sections.filter((candidate) => candidate.id.startsWith('ecran-'))) {
      expect(section.blocks, section.id).toHaveLength(1);
      expect(section.blocks[0].kind, section.id).toBe('paragraph');
      expect(
        section.links.filter((link) => link.route && link.fragment === undefined),
        section.id,
      ).toHaveLength(1);
      expect(section.links.at(-1)?.href, section.id).toMatch(
        /^https:\/\/planning\.sylvain\.dev\/docs\/regles\/[a-z-]+\/$/,
      );
    }
  });
});
