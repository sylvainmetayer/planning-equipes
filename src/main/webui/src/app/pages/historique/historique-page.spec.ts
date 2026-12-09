// The history screen's conversation with the server: the nature and the
// period are parameters of the request — so the whole retention is searched —,
// they live in the address, a next page is asked by the cursor of the last line
// shown, and the classification of a line comes from the server's catalogue.
// The component is created but never rendered, as in the other page specs.

import { Location } from '@angular/common';
import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap } from '@angular/router';
import { of } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AnalysesApi, HistoryQuery } from '../../core/api/analyses-api';
import { ActionHistorique, EntreeHistorique, FichesHistorique } from '../../core/models';
import { SessionStore } from '../../core/session.store';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { PAGE_HISTORIQUE } from './historique';
import { HistoriquePage } from './historique-page';

function line(partial: Partial<EntreeHistorique> = {}): EntreeHistorique {
  return {
    id: 1,
    survenuLe: '2026-09-07T14:32:00Z',
    acteur: 'ADMIN',
    acteurId: 'admin',
    acteurNom: null,
    action: 'EXPORT_REFERENTIELS',
    libelle: 'Référentiels exportés en CSV',
    entite: 'PLANNING',
    entiteId: null,
    entiteNom: null,
    champs: ['stands'],
    resultat: 'SUCCES',
    statut: 200,
    ...partial,
  };
}

const INVENTORY: ActionHistorique[] = [
  {
    code: 'EXPORT_REFERENTIELS',
    libelle: 'Référentiels exportés en CSV',
    entite: 'PLANNING',
    export: true,
  },
  {
    code: 'ANIMATEUR_MODIFIE',
    libelle: 'Fiche animateur modifiée',
    entite: 'ANIMATEUR',
    export: false,
  },
];

const FICHES: FichesHistorique = {
  fiches: [
    {
      entite: 'ANIMATEUR',
      entiteId: 'a1',
      entiteNom: 'Alice Martin',
      nombre: 3,
      dernierLe: '2026-09-07T14:32:00Z',
      champs: ['email', 'nom'],
    },
  ],
  incomplet: true,
  conserveDepuis: '2026-06-01T00:00:00Z',
  tronque: false,
};

function createPage(): HistoriquePage {
  const fixture = TestBed.createComponent(HistoriquePage);
  fixture.detectChanges();
  return fixture.componentInstance;
}

/** What the page asks for a first page under no filter. */
const FIRST_PAGE: HistoryQuery = {
  nature: null,
  auteur: null,
  depuis: null,
  jusqua: null,
  avant: null,
  limite: PAGE_HISTORIQUE + 1,
};

describe('HistoriquePage', () => {
  const analysesApi = fakeOf<AnalysesApi>({
    actionHistory: () => Promise.resolve([line()]),
    actionInventory: () => Promise.resolve(INVENTORY),
    historyAuthors: () =>
      Promise.resolve({
        fiableDepuis: '2026-11-20T09:00:00Z',
        auteurs: [{ valeur: 'cmp-1', nom: 'Alice Martin' }],
      }),
    loginJournal: () => Promise.resolve([]),
    exportActionHistory: () => Promise.resolve(''),
    changedFiches: () => Promise.resolve(FICHES),
  });
  const location = { path: vi.fn(() => '/historique'), replaceState: vi.fn() };

  function setUp(queryParams: Record<string, string> = {}, admin = true): void {
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideFake(AnalysesApi, analysesApi),
        { provide: SessionStore, useValue: { isAdmin: () => admin, known: () => true } },
        { provide: Router, useValue: { navigate: vi.fn() } },
        { provide: Location, useValue: location },
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: { queryParamMap: convertToParamMap(queryParams) },
            queryParamMap: of(convertToParamMap(queryParams)),
          },
        },
      ],
    });
  }

  /** The address the page wrote last. */
  function lastAddress(): string {
    return location.replaceState.mock.calls.at(-1)?.[0] ?? '';
  }

  beforeEach(() => {
    analysesApi.actionHistory.mockReset();
    analysesApi.actionInventory.mockReset();
    analysesApi.historyAuthors.mockReset();
    analysesApi.historyAuthors.mockResolvedValue({
      fiableDepuis: '2026-11-20T09:00:00Z',
      auteurs: [{ valeur: 'cmp-1', nom: 'Alice Martin' }],
    });
    location.replaceState.mockReset();
    analysesApi.actionHistory.mockResolvedValue([line()]);
    analysesApi.actionInventory.mockResolvedValue(INVENTORY);
  });

  it('keeps the connections tab from an organiser, even when the address names it', async () => {
    setUp({ onglet: 'connexions' }, false);
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(page['onglet']()).toBe('actions');
    expect(analysesApi.loginJournal).not.toHaveBeenCalled();
  });

  it('exports the period on screen, and says it left', async () => {
    setUp({ depuis: '2026-11-01T00:00:00Z' });
    analysesApi.exportActionHistory.mockResolvedValue('Fichier enregistré');
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    await page['exporter']();

    expect(analysesApi.exportActionHistory).toHaveBeenCalledExactlyOnceWith(
      '2026-11-01T00:00:00Z',
      '',
    );
    expect(page['exportMessage']()).toBe('Fichier enregistré');
  });

  it('reads every kind of action by default', async () => {
    setUp();
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(analysesApi.actionHistory).toHaveBeenCalledExactlyOnceWith(FIRST_PAGE);
    expect(page['suivant']()).toBeNull();
  });

  it('asks the server for one author, keeps it in the address, and says since when authors are reliable', async () => {
    setUp({ auteur: 'cmp-1' });
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(analysesApi.actionHistory).toHaveBeenCalledExactlyOnceWith({
      ...FIRST_PAGE,
      auteur: 'cmp-1',
    });
    expect(page['auteurs']()).toEqual([{ valeur: 'cmp-1', nom: 'Alice Martin' }]);
    expect(page['reliableSinceText']()).not.toBe('');

    page['changeAuteur']('systeme');
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));
    expect(analysesApi.actionHistory).toHaveBeenLastCalledWith({
      ...FIRST_PAGE,
      auteur: 'systeme',
    });
    expect(lastAddress()).toContain('auteur=systeme');
  });

  it('keeps an author this edition never saw selectable, rather than an empty field', async () => {
    setUp({ auteur: 'cmp-ailleurs' });
    const page = createPage();
    await vi.waitFor(() => expect(page['auteurs']()).toHaveLength(2));

    expect(page['auteurs']()).toContainEqual({ valeur: 'cmp-ailleurs', nom: null });
  });

  it('asks the server for the exports when the address says so, in either case', async () => {
    setUp({ nature: 'EXPORTS' });
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(analysesApi.actionHistory).toHaveBeenCalledExactlyOnceWith({
      ...FIRST_PAGE,
      nature: 'exports',
    });
    expect(lastAddress()).toBe('/historique?onglet=historique&nature=exports');
  });

  /**
   * The Solveur's « N modifications depuis la dernière résolution »: the end
   * of the solve reaches the server to the microsecond, as the server counted
   * from it — a `Date` would have rounded it to the millisecond.
   */
  it('opens the changes since a solve from the address, the instant kept verbatim', async () => {
    setUp({ depuis: '2026-09-12T10:00:00.123456Z', nature: 'donnees' });
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(analysesApi.actionHistory).toHaveBeenCalledExactlyOnceWith({
      ...FIRST_PAGE,
      nature: 'donnees',
      depuis: '2026-09-12T10:00:00.123456Z',
    });
    expect(page['nature']()).toBe('DONNEES');
    expect(lastAddress()).toBe(
      '/historique?onglet=historique&nature=donnees&depuis=2026-09-12T10%3A00%3A00.123456Z',
    );
  });

  /**
   * The field shows the Solveur's bound to the minute: until the reader
   * actually edits it, the microseconds stay — editing the other bound
   * included.
   */
  it('keeps the exact bound while its field still shows it', async () => {
    const depuis = '2026-09-12T10:00:00.123456Z';
    setUp({ depuis, nature: 'donnees' });
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    page['changeDepuis'](page['depuisLocal']());
    page['commitPeriod']();
    expect(page['depuis']()).toBe(depuis);
    expect(analysesApi.actionHistory).toHaveBeenCalledTimes(1);

    page['changeJusqua']('2026-09-12T14:32');
    page['commitPeriod']();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));
    expect(analysesApi.actionHistory).toHaveBeenLastCalledWith({
      ...FIRST_PAGE,
      nature: 'donnees',
      depuis,
      jusqua: new Date(new Date('2026-09-12T14:32').getTime() + 59_999)
        .toISOString()
        .replace('Z', '999Z'),
    });
  });

  /** The field reports every segment typed: « 2026 » typed digit by digit is four valid years. */
  it('asks for a period once the typing rests, not at every keystroke', async () => {
    setUp();
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    vi.useFakeTimers();
    try {
      page['changeDepuis']('0002-09-12T08:30');
      page['changeDepuis']('0020-09-12T08:30');
      page['changeDepuis']('2026-09-12T08:30');
      vi.advanceTimersByTime(300);
      expect(analysesApi.actionHistory).toHaveBeenCalledTimes(1);
      vi.advanceTimersByTime(1000);
    } finally {
      vi.useRealTimers();
    }
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(analysesApi.actionHistory).toHaveBeenCalledTimes(2);
    expect(analysesApi.actionHistory).toHaveBeenLastCalledWith({
      ...FIRST_PAGE,
      depuis: new Date('2026-09-12T08:30').toISOString(),
    });
  });

  it('drops a bound it cannot read rather than sending it to be refused', async () => {
    setUp({ depuis: 'hier', jusqua: '2026-09-13T00:00:00Z' });
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(analysesApi.actionHistory).toHaveBeenCalledExactlyOnceWith({
      ...FIRST_PAGE,
      jusqua: '2026-09-13T00:00:00Z',
    });
  });

  it('reloads when a bound is typed, and writes the period in the address', async () => {
    setUp();
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    page['changeDepuis']('2026-09-12T08:30');
    page['commitPeriod']();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    const depuis = new Date('2026-09-12T08:30').toISOString();
    expect(analysesApi.actionHistory).toHaveBeenLastCalledWith({ ...FIRST_PAGE, depuis });
    expect(page['depuisLocal']()).toBe('2026-09-12T08:30');
    TestBed.tick();
    expect(lastAddress()).toBe(
      `/historique?onglet=historique&depuis=${encodeURIComponent(depuis)}`,
    );

    page['reinitialiser']();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));
    expect(analysesApi.actionHistory).toHaveBeenLastCalledWith(FIRST_PAGE);
    TestBed.tick();
    expect(lastAddress()).toBe('/historique?onglet=historique');
  });

  it('opens the logins tab from the address, and writes it back', async () => {
    setUp({ onglet: 'connexions' });
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(page['onglet']()).toBe('connexions');
    expect(lastAddress()).toBe('/historique?onglet=connexions');

    page['changeOnglet']('actions');
    TestBed.tick();
    expect(lastAddress()).toBe('/historique?onglet=historique');
  });

  it("titles the logins tab as the instance journal it is, not as this edition's actions", () => {
    setUp({ onglet: 'connexions' });
    const fixture = TestBed.createComponent(HistoriquePage);
    fixture.detectChanges();
    const titre = (fixture.nativeElement as HTMLElement).querySelector('h2')!.textContent;

    expect(titre).toContain('Journal des connexions');
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('dans cette édition');
  });

  /** The logins tab names no edition: opened there, the page reads nothing of the history. */
  it('reads the actions only once their tab shows, and once', async () => {
    setUp({ onglet: 'connexions' });
    const page = createPage();
    TestBed.tick();

    expect(analysesApi.actionHistory).not.toHaveBeenCalled();
    expect(analysesApi.actionInventory).not.toHaveBeenCalled();

    page['changeOnglet']('actions');
    TestBed.tick();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));
    page['changeOnglet']('connexions');
    TestBed.tick();
    page['changeOnglet']('actions');
    TestBed.tick();

    expect(analysesApi.actionHistory).toHaveBeenCalledExactlyOnceWith(FIRST_PAGE);
    expect(analysesApi.actionInventory).toHaveBeenCalledOnce();
  });

  it('reloads from the server when « Exports » is chosen, and back', async () => {
    setUp();
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    page['changeNature']('EXPORTS');
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));
    expect(analysesApi.actionHistory).toHaveBeenLastCalledWith({
      ...FIRST_PAGE,
      nature: 'exports',
    });

    page['reinitialiser']();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));
    expect(analysesApi.actionHistory).toHaveBeenLastCalledWith(FIRST_PAGE);
    expect(analysesApi.actionHistory).toHaveBeenCalledTimes(3);
  });

  /**
   * One line more than a page is asked: when it comes back there is a next
   * page, asked after the last line shown, under the same filters.
   */
  it('loads the next page after the last line shown', async () => {
    const full = Array.from({ length: PAGE_HISTORIQUE + 1 }, (_, i) => line({ id: 1000 - i }));
    analysesApi.actionHistory.mockResolvedValueOnce(full);
    analysesApi.actionHistory.mockResolvedValueOnce([line({ id: 3 }), line({ id: 2 })]);
    setUp({ nature: 'donnees' });
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(page['entrees']()).toHaveLength(PAGE_HISTORIQUE);
    const lastShown = 1000 - (PAGE_HISTORIQUE - 1);
    expect(page['suivant']()).toBe(lastShown);

    await page['loadMore']();

    expect(analysesApi.actionHistory).toHaveBeenLastCalledWith({
      ...FIRST_PAGE,
      nature: 'donnees',
      avant: lastShown,
    });
    expect(page['entrees']()).toHaveLength(PAGE_HISTORIQUE + 2);
    expect(page['entrees']().at(-1)?.id).toBe(2);
    expect(page['suivant']()).toBeNull();
  });

  it('never lets an older answer overwrite the one asked last', async () => {
    let answerFirst!: (lines: EntreeHistorique[]) => void;
    analysesApi.actionHistory.mockReturnValueOnce(
      new Promise<EntreeHistorique[]>((resolve) => (answerFirst = resolve)),
    );
    analysesApi.actionHistory.mockResolvedValueOnce([line({ id: 2 })]);
    setUp();
    const page = createPage();

    page['changeNature']('EXPORTS');
    await vi.waitFor(() => expect(page['entrees']().map((e) => e.id)).toEqual([2]));
    answerFirst([line({ id: 1, action: 'ANIMATEUR_MODIFIE' })]);
    await Promise.resolve();

    expect(page['entrees']().map((e) => e.id)).toEqual([2]);
  });

  it('shows nothing of the previous filters when a reload fails', async () => {
    const full = Array.from({ length: PAGE_HISTORIQUE + 1 }, (_, i) => line({ id: 1000 - i }));
    analysesApi.actionHistory.mockResolvedValueOnce(full);
    analysesApi.actionHistory.mockRejectedValueOnce(new Error('indisponible'));
    setUp();
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));
    expect(page['suivant']()).not.toBeNull();

    page['changeNature']('EXPORTS');
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(page['erreur']()).not.toBe('');
    expect(page['entrees']()).toEqual([]);
    expect(page['suivant']()).toBeNull();
  });

  /**
   * The actor, outcome, object and search filters read the loaded lines only:
   * when they hide all of them while the server holds more, the page says so
   * rather than « Aucune action à afficher ».
   */
  it('says the loaded lines match nothing while older ones remain', async () => {
    const full = Array.from({ length: PAGE_HISTORIQUE + 1 }, (_, i) => line({ id: 1000 - i }));
    analysesApi.actionHistory.mockResolvedValueOnce(full);
    setUp();
    const fixture = TestBed.createComponent(HistoriquePage);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    page['acteur'].set('ANIMATEUR');
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';

    expect(text).toContain('Aucune des lignes chargées ne correspond à ces filtres');
    expect(text).not.toContain('Aucune action à afficher');
    expect(text).toContain('Charger plus');
  });

  it('classifies a line by the server’s catalogue', async () => {
    setUp();
    const page = createPage();
    await vi.waitFor(() => expect(page['isExport'](line())).toBe(true));

    expect(page['isExport'](line({ action: 'ANIMATEUR_MODIFIE' }))).toBe(false);
  });

  it('stays readable when the inventory cannot be read', async () => {
    analysesApi.actionInventory.mockRejectedValue(new Error('indisponible'));
    setUp();
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(page['entrees']()).toHaveLength(1);
    expect(page['isExport'](line())).toBe(false);
  });

  it('groups the changes by fiche over the period of the address, and says when it may be incomplete', async () => {
    analysesApi.changedFiches.mockResolvedValue(FICHES);
    setUp({ vue: 'fiches', depuis: '2026-08-01T10:00:00Z' });
    const fixture = TestBed.createComponent(HistoriquePage);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));
    fixture.detectChanges();

    expect(analysesApi.changedFiches).toHaveBeenCalledExactlyOnceWith('2026-08-01T10:00:00Z', '');
    // The grouped view never pages the lines.
    expect(analysesApi.actionHistory).not.toHaveBeenCalled();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Alice Martin (a1)');
    expect(text).toContain('3 modification(s)');
    expect(text).toContain('email, nom');
    expect(text).toContain('peut être incomplète');
    expect(lastAddress()).toContain('vue=fiches');
  });

  it('opens one fiche’s lines from the grouped view', async () => {
    setUp({ vue: 'fiches' });
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    page['openFiche'](FICHES.fiches[0]);
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(page['view']()).toBe('actions');
    expect(analysesApi.actionHistory).toHaveBeenLastCalledWith({
      ...FIRST_PAGE,
      entite: 'ANIMATEUR',
      entiteId: 'a1',
    });
  });

  it('labels the lines naming no fiche and opens them as the data changes of the period', async () => {
    analysesApi.changedFiches.mockResolvedValue({
      ...FICHES,
      fiches: [
        {
          entite: 'PARAMETRES',
          entiteId: null,
          entiteNom: null,
          nombre: 4,
          dernierLe: '2026-09-07T14:32:00Z',
          champs: ['seuil'],
        },
      ],
    });
    setUp({ vue: 'fiches', depuis: '2026-08-01T10:00:00Z', fiche: 'a1', entite: 'ANIMATEUR' });
    const fixture = TestBed.createComponent(HistoriquePage);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Autres changements');
    expect(text).toContain('Paramètres');
    // The ignored fiche banner and the reset of line filters stay out of the grouped view.
    expect(text).not.toContain('Une seule fiche');

    page['openFiche'](page['fiches']()!.fiches[0]);
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    expect(page['view']()).toBe('actions');
    expect(analysesApi.actionHistory).toHaveBeenLastCalledWith(
      expect.objectContaining({ nature: 'donnees', depuis: '2026-08-01T10:00:00Z' }),
    );
  });

  it('switches to the grouped view and back, asking the server each time', async () => {
    setUp();
    const page = createPage();
    await vi.waitFor(() => expect(page['chargement']()).toBe(false));

    page['changeView']('fiches');
    await vi.waitFor(() => expect(analysesApi.changedFiches).toHaveBeenCalledTimes(1));
    page['changeView']('fiches');
    page['changeView']('actions');
    await vi.waitFor(() => expect(analysesApi.actionHistory).toHaveBeenCalledTimes(2));

    expect(analysesApi.changedFiches).toHaveBeenCalledTimes(1);
  });

  it('says why the grouped view is empty when the server refuses it', async () => {
    analysesApi.changedFiches.mockRejectedValue(new Error('indisponible'));
    setUp({ vue: 'fiches' });
    const page = createPage();
    await vi.waitFor(() => expect(page['erreur']()).not.toBe(''));

    expect(page['fiches']()).toBeNull();
  });
});
