// A rendering test for the day calendar, whose template was at 0 %: the page is
// read every day to spot the two wrong lines among the dozens right ones, and
// everything that makes them stand out — the warning icons, their tooltips, the
// padlocks, the "problem lines only" filter — lives in the template.
//
// `calendar-day-page.spec.ts` next door covers `buildDays`, the grouping. What
// no logic test can see is which of those groups reaches the screen, and with
// which markers on it.

import { provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from '../../core/api.service';
import { EditionsApi } from '../../core/api/editions-api';
import { provideRouter } from '@angular/router';
import { VerrouillageStore } from '../../core/verrouillage.store';
import { Animateur, Creneau, PlanningEvenement, PosteAffectation, Stand } from '../../core/models';
import { CalendarDayView } from './calendar-day-vue';

function stand(id: string, typologiesProposees: string[] = ['ambiance']): Stand {
  return {
    id,
    nom: id,
    typologiesProposees,
    effectifMin: 1,
    effectifMax: 4,
    reserveMajeurs: false,
    premium: false,
    niveauEffort: 'NORMAL',
    emplacement: null,
    horaires: [],
  };
}

function animateur(id: string, prenom: string, skills?: Record<string, 'DEBUTANT'>) {
  return {
    id,
    prenom,
    nom: 'X',
    dateNaissance: '2000-01-01',
    manager: false,
    competences: skills ?? { ambiance: 'DEBUTANT' },
    souhaits: [],
    joursIndisponibles: [],
  } satisfies Animateur;
}

function creneau(overrides: Partial<Creneau> & { id: number }): Creneau {
  return { jour: 1, date: '2026-07-14', heureDebut: '10:00', heureFin: '12:00', ...overrides };
}

function poste(
  id: string,
  sur: Stand | null,
  sur2: Creneau | null,
  occupant: Animateur | null,
  overrides: Partial<PosteAffectation> = {},
): PosteAffectation {
  return { id, stand: sur, creneau: sur2, animateur: occupant, ...overrides };
}

function planning(postes: PosteAffectation[]): PlanningEvenement {
  return { animateurs: [], postes, score: null };
}

interface Options {
  planning?: PlanningEvenement | null;
  jour?: number;
  stand?: string;
  animateur?: string;
  verrous?: Partial<{
    estJourVerrouille: (date: string | null) => boolean;
    isStandVerrouille: (id: string, jour: string | null) => boolean;
    isAnimateurCreneauVerrouille: (animateurId: string, creneauId: number) => boolean;
  }>;
}

function mount(options: Options = {}) {
  // MatDialog.open always hands back a ref; the page reads `afterClosed()` on
  // it to reload when the repair assistant wrote to the plan (issue #71), so
  // the double has to honour that contract too.
  const open = vi.fn((..._args: unknown[]) => {
    return { afterClosed: () => of<unknown>(undefined) };
  });
  const get = vi.fn(() => Promise.resolve({}));
  TestBed.configureTestingModule({
    providers: [
      provideZonelessChangeDetection(),
      provideRouter([]),
      { provide: ApiService, useValue: { get } },
      // The edition's state, read by the empty state: filled, so it offers Calculer.
      {
        provide: EditionsApi,
        useValue: {
          etat: () => Promise.resolve({ referentiels: { stands: 1, animateurs: 1, creneaux: 1 } }),
        },
      },
      {
        provide: VerrouillageStore,
        useValue: {
          reload: vi.fn(() => Promise.resolve(undefined)),
          estJourVerrouille: options.verrous?.estJourVerrouille ?? (() => false),
          isStandVerrouille: options.verrous?.isStandVerrouille ?? (() => false),
          isAnimateurCreneauVerrouille:
            options.verrous?.isAnimateurCreneauVerrouille ?? (() => false),
        },
      },
      { provide: MatDialog, useValue: { open } },
    ],
  });
  const fixture = TestBed.createComponent(CalendarDayView);
  fixture.componentRef.setInput('planning', options.planning ?? planning([]));
  for (const key of ['jour', 'stand', 'animateur'] as const) {
    if (options[key] !== undefined) {
      fixture.componentRef.setInput(key, options[key]);
    }
  }
  return { fixture, open };
}

function root(fixture: ComponentFixture<CalendarDayView>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

function text(fixture: ComponentFixture<CalendarDayView>): string {
  return root(fixture).textContent!.replace(/\s+/g, ' ').trim();
}

/** The stands the table has a row for, in order. */
function rangees(fixture: ComponentFixture<CalendarDayView>): string[] {
  return Array.from(root(fixture).querySelectorAll('tbody th')).map((each) =>
    each.querySelector('a')!.textContent!.trim(),
  );
}

/** The stand lines currently on screen, with the markers that make them stand out. */
function lignes(fixture: ComponentFixture<CalendarDayView>) {
  return Array.from(root(fixture).querySelectorAll('.day-stand')).map((ligne) => ({
    texte: ligne.textContent!.replace(/\s+/g, ' ').trim(),
    sousEffectif: ligne.classList.contains('understaffed-slot'),
    vide: ligne.classList.contains('empty-slot'),
    ecartAppreciation: ligne.classList.contains('appreciation-mismatch-slot'),
    icones: Array.from(ligne.querySelectorAll('mat-icon')).map((icone) =>
      icone.textContent!.trim(),
    ),
  }));
}

const AMBIANCE = stand('Loup-Garou');
const C1 = creneau({ id: 1 });

function filterProblems(fixture: ComponentFixture<CalendarDayView>, active: boolean): void {
  fixture.componentInstance.seulementProblemes.set(active);
}

describe('CalendarDayView rendering', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('invites the user to solve when there is nothing to show', async () => {
    const { fixture } = mount({ planning: planning([]) });
    await fixture.whenStable();

    expect(text(fixture)).toContain('Aucun planning pour le moment');
    expect(root(fixture).querySelector('a[href="/journee?onglet=calculer"]')).not.toBeNull();
    expect(root(fixture).querySelectorAll('.jour-table')).toHaveLength(0);
  });

  it('renders the one day the page hands it as a table, its timeslots without seconds', async () => {
    const deuxJours = planning([
      poste(
        'p1',
        AMBIANCE,
        creneau({ id: 1, jour: 1, date: '2026-07-14' }),
        animateur('a1', 'Camille'),
      ),
      poste(
        'p2',
        AMBIANCE,
        creneau({
          id: 2,
          jour: 2,
          date: '2026-07-15',
          heureDebut: '14:00:00',
          heureFin: '16:00:00',
        }),
        animateur('a1', 'Camille'),
      ),
    ]);
    const { fixture } = mount({ planning: deuxJours });
    await fixture.whenStable();

    const entetes = () =>
      Array.from(root(fixture).querySelectorAll('thead th')).map((each) =>
        each.textContent!.replace(/\s+/g, ' ').trim(),
      );
    expect(entetes()).toEqual(['Stand', '10:00–12:00']);
    expect(rangees(fixture)).toEqual(['Loup-Garou']);

    fixture.componentRef.setInput('jour', 2);
    await fixture.whenStable();
    expect(entetes()).toEqual(['Stand', '14:00–16:00']);
  });

  // #712: a stand shut for a timeslot is its schedule, not a gap — a neutral
  // « fermé », where an empty seat is a red chip.
  it('says fermé where a stand does not open, in a neutral cell', async () => {
    const afternoon = creneau({ id: 2, heureDebut: '14:00', heureFin: '16:00' });
    const { fixture } = mount({
      planning: planning([
        poste('p1', AMBIANCE, C1, animateur('a1', 'Camille')),
        poste('p2', stand('Dixit'), afternoon, animateur('a2', 'Alex')),
      ]),
    });
    await fixture.whenStable();

    const fermees = Array.from(root(fixture).querySelectorAll('td.jour-table-ferme'));
    expect(fermees).toHaveLength(2);
    expect(fermees.map((cellule) => cellule.textContent!.trim())).toEqual(['fermé', 'fermé']);
    expect(rangees(fixture)).toEqual(['Dixit', 'Loup-Garou']);
  });

  it('links each stand to its fiche and names its location under it', async () => {
    const place = { ...AMBIANCE, emplacement: { id: 'E1', nom: 'Grande halle' } } as Stand;
    const { fixture } = mount({
      planning: planning([poste('p1', place, C1, animateur('a1', 'Camille'))]),
    });
    await fixture.whenStable();

    const entete = root(fixture).querySelector('tbody th')!;
    expect(entete.querySelector('a')!.getAttribute('href')).toBe('/stands/Loup-Garou');
    expect(entete.querySelector('.jour-table-emplacement')!.textContent).toContain('Grande halle');
  });

  it('keeps only the lines the shared filters name: a stand, a person', async () => {
    const { fixture } = mount({
      planning: planning([
        poste('p1', AMBIANCE, C1, animateur('a1', 'Camille')),
        poste('p2', stand('Dixit'), C1, animateur('a2', 'Alex')),
      ]),
      stand: 'Dixit',
    });
    await fixture.whenStable();
    expect(rangees(fixture)).toEqual(['Dixit']);

    fixture.componentRef.setInput('stand', '');
    fixture.componentRef.setInput('animateur', 'a1');
    await fixture.whenStable();
    expect(rangees(fixture)).toEqual(['Loup-Garou']);

    fixture.componentRef.setInput('animateur', '');
    fixture.componentRef.setInput('standsRetenus', new Set(['Dixit']));
    await fixture.whenStable();
    expect(rangees(fixture)).toEqual(['Dixit']);
  });

  it('lists the animateurs of a line, one chip per name, each one clickable', async () => {
    const { fixture } = mount({
      planning: planning([
        poste('p1', AMBIANCE, C1, animateur('a1', 'Camille')),
        poste('p2', AMBIANCE, C1, animateur('a2', 'Alex')),
      ]),
    });
    await fixture.whenStable();

    const boutons = Array.from(root(fixture).querySelectorAll('.affectation-link'));
    expect(boutons.map((each) => each.textContent!.trim())).toEqual(['Camille X', 'Alex X']);
    // One name per chip, never a comma-separated run.
    expect(lignes(fixture)[0].texte).not.toContain(',');
  });

  it('marks an unfilled line as such rather than leaving it blank', async () => {
    const { fixture } = mount({ planning: planning([poste('p1', AMBIANCE, C1, null)]) });
    await fixture.whenStable();

    const ligne = lignes(fixture)[0];
    expect(ligne.vide).toBe(true);
    expect(ligne.texte).toContain('siège libre');
    // Nobody is on it, so there is nothing to explain.
    expect(root(fixture).querySelectorAll('.affectation-link')).toHaveLength(0);
  });

  // Every free seat is a chip of its own, named by its poste id.
  it('draws each free seat as a chip carrying its poste id, next to the names', async () => {
    const { fixture } = mount({
      planning: planning([
        poste('p1', AMBIANCE, C1, animateur('a1', 'Camille')),
        poste('p2', AMBIANCE, C1, null),
        poste('p3', AMBIANCE, C1, null),
      ]),
    });
    await fixture.whenStable();

    const libres = Array.from(
      root(fixture).querySelectorAll<HTMLElement>('.jour-table tbody .siege-libre'),
    );
    expect(libres.map((chip) => chip.dataset['posteId'])).toEqual(['p2', 'p3']);
    // And again in « À pourvoir », pinned on top, under its stand's name.
    const enTete = root(fixture).querySelector('.jour-table-a-pourvoir')!;
    expect(enTete.querySelector('th')!.textContent).toContain('À pourvoir (2)');
    expect(
      Array.from(enTete.querySelectorAll<HTMLElement>('.siege-libre')).map(
        (chip) => chip.dataset['posteId'],
      ),
    ).toEqual(['p2', 'p3']);
    // Each free seat is also the question « who could take it? », asked of
    // the Siège panel on that very seat: a button, not a link leaving the day.
    expect(libres.map((chip) => chip.tagName)).toEqual(['BUTTON', 'BUTTON']);
    // The seat id sits on the wrapper of the name.
    expect(
      root(fixture).querySelector<HTMLElement>('.affectation-glissable')!.dataset['posteId'],
    ).toBe('p1');
  });

  it('flags an understaffed line with a warning icon naming the shortfall', async () => {
    const { fixture } = mount({
      planning: planning([
        poste('p1', AMBIANCE, C1, animateur('a1', 'Camille')),
        poste('p2', AMBIANCE, C1, null),
      ]),
    });
    await fixture.whenStable();

    const ligne = lignes(fixture)[0];
    expect(ligne.sousEffectif).toBe(true);
    expect(ligne.icones).toContain('warning');
    const icone = root(fixture).querySelector('.day-stand .understaffed-icon')!;
    // One of two seats filled: the label has to carry both numbers.
    expect(icone.getAttribute('aria-label')).toContain('1');
    expect(icone.getAttribute('aria-label')).toContain('2');
  });

  it('does not flag a fully staffed line', async () => {
    const { fixture } = mount({
      planning: planning([poste('p1', AMBIANCE, C1, animateur('a1', 'Camille'))]),
    });
    await fixture.whenStable();

    expect(lignes(fixture)[0].sousEffectif).toBe(false);
    expect(lignes(fixture)[0].icones).not.toContain('warning');
  });

  it('flags a seat held by someone with no appreciation for the stand', async () => {
    const { fixture } = mount({
      planning: planning([
        poste('p1', AMBIANCE, C1, animateur('a1', 'Camille', { autre: 'DEBUTANT' })),
      ]),
    });
    await fixture.whenStable();

    const ligne = lignes(fixture)[0];
    expect(ligne.ecartAppreciation).toBe(true);
    expect(ligne.icones).toContain('psychology');
  });

  it('says when a line only covers part of its créneau', async () => {
    const { fixture } = mount({
      planning: planning([
        poste('p1', AMBIANCE, C1, animateur('a1', 'Camille'), {
          heureDebutEffective: '10:00',
          heureFinEffective: '11:00',
        }),
      ]),
    });
    await fixture.whenStable();

    // The ordinary case of a stand opening later than the timeslot: a plain
    // window, never the alarm it used to be on fifty lines.
    expect(root(fixture).querySelector('.day-stand-partial')!.textContent!.trim()).toBe(
      '10:00–11:00',
    );
  });

  it('shows no partial-closure note when the line covers the whole créneau', async () => {
    const { fixture } = mount({
      planning: planning([poste('p1', AMBIANCE, C1, animateur('a1', 'Camille'))]),
    });
    await fixture.whenStable();

    expect(root(fixture).querySelector('.day-stand-partial')).toBeNull();
  });

  it('padlocks a day frozen by a lock', async () => {
    const { fixture } = mount({
      planning: planning([poste('p1', AMBIANCE, C1, animateur('a1', 'Camille'))]),
      verrous: { estJourVerrouille: (date) => date === '2026-07-14' },
    });
    await fixture.whenStable();

    const cadenas = root(fixture).querySelector('.jour-table-verrou')!;
    expect(cadenas.textContent).toContain('lock');
    expect(cadenas.textContent).toContain('Journée verrouillée');
  });

  it('padlocks a single line frozen by its stand', async () => {
    const { fixture } = mount({
      planning: planning([poste('p1', AMBIANCE, C1, animateur('a1', 'Camille'))]),
      verrous: { isStandVerrouille: (id) => id === 'Loup-Garou' },
    });
    await fixture.whenStable();

    expect(lignes(fixture)[0].icones).toContain('lock');
    expect(root(fixture).querySelector('.jour-table-verrou')).toBeNull();
  });

  it('narrows the day to the lines needing attention when the filter is ticked', async () => {
    const { fixture } = mount({
      planning: planning([
        // Fine: fully staffed and appreciated.
        poste('p1', stand('Dixit'), C1, animateur('a1', 'Camille')),
        // Understaffed.
        poste('p2', AMBIANCE, C1, animateur('a2', 'Alex')),
        poste('p3', AMBIANCE, C1, null),
      ]),
    });
    await fixture.whenStable();
    expect(lignes(fixture)).toHaveLength(2);

    filterProblems(fixture, true);
    await fixture.whenStable();

    expect(lignes(fixture)).toHaveLength(1);
    expect(rangees(fixture)).toEqual(['Loup-Garou']);
  });

  // #712: the relecture chips narrow the table to what they count.
  it('narrows the table to the seats a relecture chip counts: empty, then locked', async () => {
    const { fixture } = mount({
      planning: planning([
        poste('p1', stand('Dixit'), C1, animateur('a1', 'Camille')),
        poste('p2', AMBIANCE, C1, null),
      ]),
      verrous: { isStandVerrouille: (id) => id === 'Dixit' },
    });
    fixture.componentRef.setInput('sieges', 'vides');
    await fixture.whenStable();
    expect(rangees(fixture)).toEqual(['Loup-Garou']);

    fixture.componentRef.setInput('sieges', 'verrous');
    await fixture.whenStable();
    expect(rangees(fixture)).toEqual(['Dixit']);
  });

  it('drops every row when the filter leaves nothing on the day', async () => {
    const { fixture } = mount({
      planning: planning([poste('p1', stand('Dixit'), C1, animateur('a1', 'Camille'))]),
    });
    await fixture.whenStable();
    expect(rangees(fixture)).toHaveLength(1);

    filterProblems(fixture, true);
    await fixture.whenStable();

    expect(root(fixture).querySelectorAll('.jour-table')).toHaveLength(0);
    // The plan is not empty, the filters are: the wording says so.
    expect(text(fixture)).toContain('Aucune ligne ne correspond aux filtres');
  });

  // #711: a name opens the page's Siège panel on its seat — the view emits,
  // the page opens; no dialog in front of the day any more.
  it('asks the page to open the Siège panel on the seat that was clicked', async () => {
    const camille = animateur('a1', 'Camille');
    const { fixture, open } = mount({
      planning: planning([poste('p1', AMBIANCE, C1, camille), poste('p2', AMBIANCE, C1, null)]),
    });
    await fixture.whenStable();
    const opened: string[] = [];
    fixture.componentInstance.seatSelected.subscribe((id) => opened.push(id));

    (root(fixture).querySelector('.affectation-link') as HTMLButtonElement).click();
    (root(fixture).querySelector('.jour-table tbody .siege-libre') as HTMLButtonElement).click();

    expect(opened).toEqual(['p1', 'p2']);
    expect(open).not.toHaveBeenCalled();
  });

  it('marks the seat the panel is open on', async () => {
    const camille = animateur('a1', 'Camille');
    const { fixture } = mount({ planning: planning([poste('p1', AMBIANCE, C1, camille)]) });
    fixture.componentRef.setInput('openSeatId', 'p1');
    await fixture.whenStable();

    const nom = root(fixture).querySelector('.affectation-link')!;
    expect(nom.classList).toContain('siege-ouvert');
    // It opens a panel, it does not toggle: no `aria-pressed`, the current seat said otherwise.
    expect(nom.hasAttribute('aria-pressed')).toBe(false);
    expect(nom.getAttribute('aria-current')).toBe('true');
  });

  it('is one tab stop walked by the arrows, each seat named with its stand and hours', async () => {
    const camille = animateur('a1', 'Camille');
    const { fixture } = mount({
      planning: planning([poste('p1', AMBIANCE, C1, camille), poste('p2', AMBIANCE, C1, null)]),
    });
    await fixture.whenStable();
    const tabulables = () =>
      Array.from(root(fixture).querySelectorAll<HTMLElement>('.jour-table [data-nav-cle]')).filter(
        (item) => item.tabIndex === 0,
      );

    expect(tabulables()).toHaveLength(1);
    const nom = root(fixture).querySelector<HTMLElement>('tbody .affectation-link')!;
    expect(nom.getAttribute('aria-label')).toBe('Camille X — Loup-Garou, 10:00–12:00');

    // From « À pourvoir » down to the same column of the stand's row, left to its stand, right again.
    const premier = tabulables()[0];
    const frapper = async (key: string) => {
      (document.activeElement as HTMLElement).dispatchEvent(
        new KeyboardEvent('keydown', { key, bubbles: true }),
      );
      await fixture.whenStable();
    };
    premier.focus();
    await frapper('ArrowDown');
    expect(document.activeElement).toBe(nom);
    await frapper('ArrowLeft');
    expect(document.activeElement?.textContent).toContain('Loup-Garou');
    await frapper('ArrowRight');
    expect(document.activeElement).toBe(nom);
    expect(tabulables()).toEqual([nom]);
  });

  // #712: « Affectations enregistrées en base » was a technical count, not an answer.
  it('prints no technical count of persisted assignments', async () => {
    const { fixture } = mount({
      planning: planning([poste('p1', AMBIANCE, C1, animateur('a1', 'Camille'))]),
    });
    await fixture.whenStable();

    expect(text(fixture)).not.toContain('enregistrées en base');
  });

  it('explains the free seat and its three markers in a legend', async () => {
    const { fixture } = mount({
      planning: planning([poste('p1', AMBIANCE, C1, animateur('a1', 'Camille'))]),
    });
    await fixture.whenStable();

    // Folded behind « Légende », a disclosure: the grid starts right under the line of tools.
    const bouton = root(fixture).querySelector<HTMLButtonElement>('.jour-table-legende-bouton')!;
    const region = root(fixture).querySelector<HTMLElement>('#jour-table-legende')!;
    expect(bouton.getAttribute('aria-controls')).toBe('jour-table-legende');
    expect(bouton.getAttribute('aria-expanded')).toBe('false');
    expect(region.hidden).toBe(true);
    bouton.click();
    await fixture.whenStable();
    expect(bouton.getAttribute('aria-expanded')).toBe('true');
    expect(region.hidden).toBe(false);

    const legende = Array.from(root(fixture).querySelectorAll('.calendar-legende li'));
    expect(legende).toHaveLength(4);
    expect(legende[0].textContent).toContain('siège libre');
    expect(
      legende.slice(1).map((each) => each.querySelector('mat-icon')!.textContent!.trim()),
    ).toEqual(['warning', 'psychology', 'lock']);
  });
});
