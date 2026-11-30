// Two halves: the multi-selection logic (component created, never rendered),
// then the rendered table. The rendering half exists for one claim in
// particular — deleting a typologie silently strips it from every stand and
// animateur that named it, so the confirmation must carry that count. A
// confirmation that says "irréversible" without saying *what* it takes down is
// the same as no confirmation.
// The polyvalent flag is ticked in the table itself, one holder at a time.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { Router, provideRouter } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from '../../core/api.service';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { SolverJobService } from '../../core/solver-job.service';
import { TypologiesPage } from './typologies-page';
import type { Animateur, EtatGel, Stand, TypologieItem } from '../../core/models';
import { seedStore } from '../../core/testing/seed-store';
import { rowMenuItem } from '../../core/testing/row-menu';
import { expectOnlyInEmptyState } from '../../core/testing/empty-state';

function stand(id: string, nom: string, typologiesProposees: string[]): Stand {
  return {
    id,
    nom,
    typologiesProposees,
    effectifMin: 1,
    effectifMax: 2,
    reserveMajeurs: false,
    premium: false,
    niveauEffort: 'NORMAL',
    emplacement: null,
    horaires: [],
  };
}

function animateur(
  id: string,
  competences: Animateur['competences'],
  souhaits: string[],
): Animateur {
  return {
    id,
    prenom: id,
    nom: id,
    dateNaissance: '1990-01-01',
    manager: false,
    competences,
    souhaits,
    joursIndisponibles: [],
  };
}

async function withQuery(query: string): Promise<void> {
  await TestBed.inject(Router).navigateByUrl('/?' + query);
}

describe('TypologiesPage', () => {
  let referenceData: ReferenceDataStore;
  const crud = {
    reload: vi.fn(() => Promise.resolve(undefined)),
    save: vi.fn(() => Promise.resolve(true)),
    removeMany: vi.fn(() => Promise.resolve(0)),
    warningsOf: vi.fn(() => []),
  };

  beforeEach(() => {
    crud.reload.mockClear();
    crud.save.mockClear();
    crud.removeMany.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: ApiService, useValue: { get: vi.fn() } },
        { provide: ReferenceCrudService, useValue: crud },
        {
          provide: SolverJobService,
          useValue: { solverBusy: () => false, editingLocked: () => false },
        },
        { provide: MatDialog, useValue: { open: vi.fn() } },
      ],
    });
    referenceData = TestBed.inject(ReferenceDataStore);
  });

  function createPage(typologies: TypologieItem[]): TypologiesPage {
    seedStore(referenceData, 'typologies', typologies);
    return TestBed.createComponent(TypologiesPage).componentInstance;
  }

  describe('multi-selection', () => {
    it('supprime exactement les lignes cochées', async () => {
      const page = createPage([
        { id: 'STRATEGIE', label: 'Stratégie' },
        { id: 'JOKER', label: 'Joker' },
        { id: 'AMBIANCE', label: 'Ambiance' },
      ]);

      page['selection'].toggle('STRATEGIE');
      page['selection'].toggle('AMBIANCE');
      await page['removeSelection']();

      // In the order the table shows them: the ids, naturally sorted.
      expect(crud.removeMany).toHaveBeenCalledWith(
        'typologies',
        ['AMBIANCE', 'STRATEGIE'],
        expect.anything(),
      );
    });

    // Le référentiel est rechargé après chaque écriture : une ligne disparue
    // ne doit plus peser sur la sélection.
    it('oublie une typologie supprimée entre-temps', () => {
      const page = createPage([
        { id: 'STRATEGIE', label: 'Stratégie' },
        { id: 'JOKER', label: 'Joker' },
      ]);
      page['selection'].toggleAll();

      seedStore(referenceData, 'typologies', [{ id: 'JOKER', label: 'Joker' }]);

      expect(page['selection'].selectedIds()).toEqual(['JOKER']);
    });
  });
});

describe('TypologiesPage table', () => {
  let referenceData: ReferenceDataStore;
  let fixture: ComponentFixture<TypologiesPage>;
  let dialog: { open: ReturnType<typeof vi.fn> };
  const crud = {
    reload: vi.fn(() => Promise.resolve(undefined)),
    remove: vi.fn((..._args: unknown[]) => Promise.resolve(true)),
    removeMany: vi.fn(() => Promise.resolve(0)),
    save: vi.fn((..._args: unknown[]) => Promise.resolve(true)),
    saveMany: vi.fn((..._args: unknown[]) => Promise.resolve(1)),
    warningsOf: vi.fn((): string[] => []),
  };
  const editingLocked = signal(false);
  /** What `GET /api/editions/courant/gel` answers; nothing frozen unless a test says so. */
  let gel: EtatGel[] = [];

  function seedUsage(): void {
    seedStore(referenceData, 'stands', [
      stand('S1', 'Stand 1', ['echecs', 'cartes']),
      stand('S2', 'Stand 2', ['des']),
    ]);
    seedStore(referenceData, 'animateurs', [
      animateur('A1', { cartes: 'REFERENT', des: 'AUTONOME' }, ['echecs']),
      animateur('A2', { des: 'DEBUTANT' }, ['echecs']),
    ]);
  }

  async function rendre(typologies: TypologieItem[]): Promise<void> {
    seedStore(referenceData, 'typologies', typologies);
    fixture = TestBed.createComponent(TypologiesPage);
    await fixture.whenStable();
  }

  function racine(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  function lignes(): string[][] {
    return Array.from(racine().querySelectorAll('tbody tr')).map((row) =>
      Array.from(row.querySelectorAll('td')).map((cell) => cell.textContent!.trim()),
    );
  }

  function action(indexLigne: number, nom: string): Promise<HTMLButtonElement> {
    return rowMenuItem(fixture, racine().querySelectorAll('tbody tr')[indexLigne], nom);
  }

  beforeEach(() => {
    TestBed.resetTestingModule();
    editingLocked.set(false);
    gel = [];
    crud.remove.mockClear();
    dialog = { open: vi.fn(() => ({ afterClosed: () => of(undefined) })) };
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        {
          provide: ApiService,
          useValue: {
            get: vi.fn((url: string) =>
              Promise.resolve(url === '/api/editions/courant/gel' ? gel : []),
            ),
          },
        },
        { provide: ReferenceCrudService, useValue: crud },
        { provide: SolverJobService, useValue: { solverBusy: () => false, editingLocked } },
        { provide: MatDialog, useValue: dialog },
      ],
    });
    referenceData = TestBed.inject(ReferenceDataStore);
  });

  it('renders one row per typologie and counts them in the title', async () => {
    await rendre([
      { id: 'T1', code: 'AMBIANCE', label: 'Ambiance' },
      { id: 'T2', label: 'Expert' },
    ]);

    expect(racine().querySelector('h2')!.textContent!).toContain('Typologies (2)');
    // The drawn id, then the code the import files cite — empty when none was given.
    expect(lignes().map((row) => [row[1], row[2], row[3]])).toEqual([
      ['T1', 'AMBIANCE', 'Ambiance'],
      ['T2', '', 'Expert'],
    ]);
  });

  it('ticks the polyvalent typologie, and only it, and moves the flag from the table', async () => {
    await rendre([
      { id: 'ambiance', label: 'Ambiance' },
      { id: 'polyvalent', label: 'Polyvalent', polyvalent: true },
    ]);

    const cases = Array.from(racine().querySelectorAll('tbody tr')).map(
      (row) => row.querySelectorAll('td')[4].querySelector('input') as HTMLInputElement,
    );
    expect(cases.map((each) => each.checked)).toEqual([false, true]);
    // Named by its row: a column of bare checkboxes says nothing to a screen reader.
    expect(cases[0].getAttribute('aria-label')).toBe('Typologie polyvalente : Ambiance');

    cases[0].click();
    await fixture.whenStable();
    expect(crud.save).toHaveBeenCalledWith(
      'typologies',
      expect.objectContaining({ id: 'ambiance', polyvalent: true }),
      'ambiance',
      'Typologie',
      { text: 'Ambiance' },
    );
  });

  it('sorts the ids in their natural order, T2 before T10', async () => {
    await rendre([
      { id: 'T10', label: 'Dix' },
      { id: 'T2', label: 'Deux' },
      { id: 'T1', label: 'Un' },
    ]);

    expect(lignes().map((row) => row[1])).toEqual(['T1', 'T2', 'T10']);
  });

  it('lays a block pasted from a spreadsheet over the rows, after a preview', async () => {
    await rendre([
      { id: 'T1', label: 'Un' },
      { id: 'T2', label: 'Deux' },
    ]);
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const collage = new Event('paste', { bubbles: true, cancelable: true }) as ClipboardEvent;
    Object.defineProperty(collage, 'clipboardData', {
      value: { getData: () => 'Code\tLibellé\nUN\tUno\nDEUX\t\n' },
    });
    racine().querySelector('tbody tr')!.dispatchEvent(collage);
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));

    expect(collage.defaultPrevented).toBe(true);
    const [, options] = dialog.open.mock.calls.at(-1) as [
      unknown,
      { data: { changes: unknown[] } },
    ];
    expect(options.data.changes).toHaveLength(3);
    expect(crud.saveMany).toHaveBeenCalledWith(
      'typologies',
      [
        expect.objectContaining({ id: 'T1', code: 'UN', label: 'Uno' }),
        expect.objectContaining({ id: 'T2', code: 'DEUX', label: 'Deux' }),
      ],
      expect.anything(),
    );
  });

  it('keeps the warning of the last save on its row', async () => {
    crud.warningsOf.mockImplementation(() => ['Aucun stand ne la propose.']);
    await rendre([{ id: 'T1', label: 'Un' }]);

    const icone = racine().querySelector('tbody app-row-warning mat-icon')!;
    expect(icone.getAttribute('aria-label')).toContain('Aucun stand ne la propose.');
    crud.warningsOf.mockImplementation(() => []);
  });

  it('tells the user how many rows reference the typologie before deleting it', async () => {
    seedStore(referenceData, 'stands', [
      {
        id: 's1',
        nom: 'Loup-Garou',
        typologiesProposees: ['ambiance'],
        effectifMin: 1,
        effectifMax: 2,
        reserveMajeurs: false,
        premium: false,
        niveauEffort: 'NORMAL',
        emplacement: null,
        horaires: [],
      },
    ]);
    seedStore(referenceData, 'animateurs', [
      {
        id: 'a1',
        prenom: 'Amélie',
        nom: 'Nothomb',
        dateNaissance: '1990-01-01',
        manager: false,
        competences: { ambiance: 'REFERENT' },
        souhaits: [],
        joursIndisponibles: [],
      },
    ]);
    await rendre([{ id: 'ambiance', label: 'Ambiance' }]);

    (await action(0, 'Supprimer')).click();
    await fixture.whenStable();

    expect(crud.remove).toHaveBeenCalledWith('typologies', 'ambiance', 'Typologie', {
      detail: '1 stand(s) et 1 animateur(s) la référencent.',
      name: { text: 'Ambiance' },
    });
  });

  it('hands the focus to the row that took the place of the deleted one, else to the quick filter', async () => {
    await rendre([
      { id: 'T1', label: 'Ambiance' },
      { id: 'T2', label: 'Expert' },
    ]);
    crud.remove.mockImplementationOnce(() => {
      seedStore(referenceData, 'typologies', [{ id: 'T2', label: 'Expert' }]);
      return Promise.resolve(true);
    });

    (await action(0, 'Supprimer')).click();
    await vi.waitFor(() =>
      expect(document.activeElement?.closest('tr')?.textContent).toContain('Expert'),
    );

    crud.remove.mockImplementationOnce(() => {
      seedStore(referenceData, 'typologies', []);
      return Promise.resolve(true);
    });
    (await action(0, 'Supprimer')).click();
    await vi.waitFor(() =>
      expect(document.activeElement?.hasAttribute('data-page-filter')).toBe(true),
    );
  });

  it('says plainly when nothing references the typologie', async () => {
    await rendre([{ id: 'ambiance', label: 'Ambiance' }]);

    (await action(0, 'Supprimer')).click();
    await fixture.whenStable();

    expect(crud.remove).toHaveBeenCalledWith('typologies', 'ambiance', 'Typologie', {
      detail: 'Aucun stand ni animateur ne la référence.',
      name: { text: 'Ambiance' },
    });
  });

  it('offers no bulk edit: a typologie carries nothing two rows could share', async () => {
    await rendre([{ id: 'ambiance', label: 'Ambiance' }]);

    (racine().querySelector('tbody mat-checkbox input') as HTMLInputElement).click();
    await fixture.whenStable();

    const barre = racine().querySelector('app-bulk-actions-bar')!;
    expect(barre.textContent!).not.toContain('Modifier la sélection');
    expect(barre.textContent!).toContain('Supprimer la sélection');
  });

  it('greys out the writing actions while a solve is running', async () => {
    await rendre([{ id: 'ambiance', label: 'Ambiance' }]);
    editingLocked.set(true);
    await fixture.whenStable();

    expect((await action(0, 'Modifier')).disabled).toBe(true);
    expect((await action(0, 'Dupliquer')).disabled).toBe(true);
    expect((await action(0, 'Supprimer')).disabled).toBe(true);
  });

  it('greys out creating and deleting under a typologies freeze, with its padlock, but not the edit', async () => {
    gel = [
      {
        famille: 'TYPOLOGIES_EMPLACEMENTS',
        libelle: 'Typologies & lieux',
        fige: true,
        figeLe: '2026-07-01T08:00:00Z',
      },
    ];
    await rendre([{ id: 'ambiance', label: 'Ambiance' }]);
    (racine().querySelector('tbody mat-checkbox input') as HTMLInputElement).click();
    await fixture.whenStable();

    expect(racine().querySelector('app-gel-notice .gel-notice')).not.toBeNull();
    expect((await action(0, 'Supprimer')).disabled).toBe(true);
    // A label or a note stays open: the form shows the frozen fields read-only.
    expect((await action(0, 'Modifier')).disabled).toBe(false);
    const deleteSelection = Array.from(
      racine().querySelectorAll<HTMLButtonElement>('app-bulk-actions-bar button'),
    ).find((each) => each.textContent!.includes('Supprimer la sélection'))!;
    expect(deleteSelection.disabled).toBe(true);
  });

  it('distinguishes an empty referential from a filter that matched nothing', async () => {
    await rendre([]);
    // Its actions are the empty state's alone: the header leaves them out.
    expectOnlyInEmptyState(racine(), ['Ajouter']);
    // An empty referential says where to begin, and offers to.
    expect(racine().querySelector('.empty-state')!.textContent).toContain('Commencez ici');
    expect(racine().querySelector('.empty-state')!.textContent).toContain('Ajouter');
    // An edition with nothing at all offers an example.
    expect(racine().querySelector('.empty-state a[href^="/fichiers"]')!.textContent).toContain(
      'Charger un exemple',
    );

    await rendre([{ id: 'ambiance', label: 'Ambiance' }]);
    const input = racine().querySelector('app-table-filter input') as HTMLInputElement;
    input.value = 'zzz';
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();

    expect(racine().querySelector('.empty-hint')!.textContent!.trim()).toBe(
      'Aucune ligne ne correspond au filtre.',
    );
  });

  it('finds a row by its code in the quick filter', async () => {
    await rendre([
      { id: 'T1', code: 'AMBIANCE', label: 'Jeux festifs' },
      { id: 'T2', label: 'Expert' },
    ]);
    const input = racine().querySelector('app-table-filter input') as HTMLInputElement;
    input.value = 'ambiance';
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();

    expect(lignes().map((row) => row[1])).toEqual(['T1']);
  });

  it('turns every count into a link to the list it counts', async () => {
    await rendre([{ id: 'ambiance', label: 'Ambiance' }]);

    const cellules = racine().querySelectorAll('tbody tr td');
    const liens = (index: number) =>
      Array.from(cellules[index].querySelectorAll('a')).map((lien) => lien.getAttribute('href'));
    expect(liens(5)).toEqual([
      '/animateurs?typologie=ambiance',
      '/animateurs?onglet=competences&typologies=ambiance',
    ]);
    expect(liens(6)).toEqual(['/animateurs?souhait=ambiance']);
    expect(liens(7)).toEqual(['/stands?typologie=ambiance']);
  });

  describe('usage of each typologie', () => {
    const typologies: TypologieItem[] = [
      { id: 'echecs', label: 'Échecs' },
      { id: 'cartes', label: 'Cartes' },
      { id: 'des', label: 'Dés' },
      { id: 'vide', label: 'Vide' },
    ];

    it('counts the competent, the wishes and the stands, and badges what needs acting upon', async () => {
      seedUsage();
      await rendre(typologies);

      // The ids in their natural order, by default.
      expect(lignes().map((row) => [row[1], row[5], row[6], row[7], row[8]])).toEqual([
        ['cartes', '1grid_on', '0', '1', 'warning Fragile'],
        ['des', '2grid_on', '0', '1', ''],
        ['echecs', '0grid_on', '2', '1', 'error Orpheline'],
        ['vide', '0grid_on', '0', '0', 'info Sans compétent, inutilisée'],
      ]);
      expect(racine().querySelector('.typologies-orphelines')!.textContent).toContain(
        'maîtrisées par personne : 1',
      );
    });

    it('keeps only the orphans under ?etat=orpheline', async () => {
      await withQuery('etat=orpheline');
      seedUsage();
      await rendre(typologies);

      expect(lignes().map((row) => row[1])).toEqual(['echecs']);
    });

    it('keeps the orphans and the fragile ones when « à traiter » is ticked', async () => {
      await withQuery('etat=orpheline,fragile');
      seedUsage();
      await rendre(typologies);

      expect(lignes().map((row) => row[1])).toEqual(['cartes', 'echecs']);
    });

    it('sorts by the number of competent people', async () => {
      await withQuery('sort=competents&dir=desc');
      seedUsage();
      await rendre(typologies);

      expect(lignes().map((row) => row[1])).toEqual(['des', 'cartes', 'echecs', 'vide']);
    });

    it('shows no banner when no stand proposes an unmastered typologie', async () => {
      await rendre(typologies);

      expect(racine().querySelector('.typologies-orphelines')).toBeNull();
    });
  });
});
