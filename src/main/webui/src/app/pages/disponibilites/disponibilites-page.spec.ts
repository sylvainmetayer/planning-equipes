// The « en attente » view of the declarations screen: what the home screen's
// « À traiter aujourd'hui » counts and links to (`?statut=en-attente`) — the
// declarations waiting for a decision, the oldest first, the decided ones
// out of sight. And the screen during a solve: applying a declaration writes
// the fiche through the service a solve holding the edition refuses in 409,
// so the decision waits for the solve instead of discovering the refusal
// afterwards.

import { Location } from '@angular/common';
import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { DisponibilitesApi } from '../../core/api/disponibilites-api';
import {
  Avertissement,
  DeclarationAdminView,
  StatutDeclaration,
  TeammateRequestView,
} from '../../core/models';
import { ApiError } from '../../core/api.service';
import { CODE_EDITION_INACTIVE } from '../../core/edition-inactive';
import { EditionStore } from '../../core/edition.store';
import { NotificationService } from '../../core/notification.service';
import { seedStore } from '../../core/testing/seed-store';
import { SolverJobService } from '../../core/solver-job.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import { DisponibilitesPage } from './disponibilites-page';
import { oldestFirst, readDisponibilitesTab, readPendingOnly } from './declarations-filter';

function declaration(id: string, statut: StatutDeclaration, creeLe: string): DeclarationAdminView {
  return {
    id,
    animateurId: `animateur-${id}`,
    statut,
    creeLe,
    decideLe: statut === 'EN_ATTENTE' ? null : '2026-07-04T08:00:00Z',
    animateurNom: `Animateur ${id}`,
    joursIndisponibles: [],
    souhaits: [],
    souhaitsLabels: [],
    joursActuels: [],
    souhaitsActuelsLabels: [],
    commentaire: null,
    commentaireAdmin: null,
  };
}

const RECENTE = declaration('recente', 'EN_ATTENTE', '2026-07-03T08:00:00Z');
const ANCIENNE = declaration('ancienne', 'EN_ATTENTE', '2026-07-01T08:00:00Z');
const APPLIQUEE = declaration('appliquee', 'APPLIQUEE', '2026-06-01T08:00:00Z');

describe('declarations-filter', () => {
  it('reads `statut=en-attente` and nothing else', () => {
    expect(readPendingOnly('en-attente')).toBe(true);
    expect(readPendingOnly(null)).toBe(false);
    expect(readPendingOnly('toutes')).toBe(false);
  });

  it('reads the tab, the declarations whenever it is not `covoiturage`', () => {
    expect(readDisponibilitesTab('covoiturage')).toBe('covoiturage');
    expect(readDisponibilitesTab(null)).toBe('declarations');
    expect(readDisponibilitesTab('autre')).toBe('declarations');
  });

  it('puts the declaration received first on top', () => {
    expect(oldestFirst([RECENTE, ANCIENNE]).map((each) => each.id)).toEqual([
      'ancienne',
      'recente',
    ]);
  });
});

async function setUp(queryParams: Record<string, string>, confirmed = true) {
  const replaceState = vi.fn();
  TestBed.configureTestingModule({
    providers: [
      provideZonelessChangeDetection(),
      // The inactive-edition note links to the Éditions page.
      provideRouter([]),
      { provide: ConfirmService, useValue: { ask: vi.fn(() => Promise.resolve(confirmed)) } },
      {
        provide: DisponibilitesApi,
        useValue: {
          declarations: vi.fn(() => Promise.resolve([RECENTE, ANCIENNE, APPLIQUEE])),
          configuration: vi.fn(() =>
            Promise.resolve({
              collecteOuverte: true,
              ouverteAujourdhui: true,
              debut: null,
              fin: null,
            }),
          ),
          carpools: vi.fn(() => Promise.resolve([])),
          sendLinks: vi.fn(() => Promise.resolve({ envoyes: 2, sansEmail: [], echecs: [] })),
        },
      },
      { provide: MatDialog, useValue: { open: vi.fn() } },
      { provide: SolverJobService, useValue: { editingLocked: signal(false) } },
      { provide: Location, useValue: { path: () => '/disponibilites', replaceState } },
      {
        provide: ActivatedRoute,
        useValue: {
          snapshot: { queryParamMap: convertToParamMap(queryParams) },
          queryParamMap: of(convertToParamMap(queryParams)),
        },
      },
    ],
  });
  const fixture = TestBed.createComponent(DisponibilitesPage);
  // The first render runs ngOnInit, which starts the load.
  fixture.detectChanges();
  await fixture.whenStable();
  return { fixture, replaceState };
}

function pendingNames(root: HTMLElement): string[] {
  return Array.from(root.querySelectorAll('h3[mat-card-title]')).map(
    (each) => each.textContent?.trim() ?? '',
  );
}

describe('DisponibilitesPage « en attente »', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('opens on the pending declarations only, the oldest first', async () => {
    const { fixture } = await setUp({ statut: 'en-attente' });
    await fixture.whenStable();

    const root = fixture.nativeElement as HTMLElement;
    expect(pendingNames(root)).toEqual(['Animateur ancienne', 'Animateur recente']);
    expect(root.textContent).not.toContain('Déjà traitées');
  });

  it('shows the decided ones too without the param, and writes the filter back when ticked', async () => {
    const { fixture, replaceState } = await setUp({});
    await fixture.whenStable();

    const root = fixture.nativeElement as HTMLElement;
    expect(root.textContent).toContain('Déjà traitées');
    expect(replaceState).toHaveBeenLastCalledWith('/disponibilites?onglet=disponibilites');

    fixture.componentInstance['pendingOnly'].set(true);
    await fixture.whenStable();
    expect(replaceState).toHaveBeenLastCalledWith(
      '/disponibilites?onglet=disponibilites&statut=en-attente',
    );
    expect(root.textContent).not.toContain('Déjà traitées');
  });

  it('offers « Envoyer les liens » while the window is open, defaulting to the not yet invited', async () => {
    const { fixture } = await setUp({});
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    const sendLinks = vi.mocked(TestBed.inject(DisponibilitesApi).sendLinks);

    const bouton = Array.from(root.querySelectorAll('button')).find((each) =>
      each.textContent?.includes('Envoyer les liens'),
    )!;
    bouton.click();
    await fixture.whenStable();

    expect(sendLinks).toHaveBeenCalledWith('NOT_YET_INVITED');
  });

  it('sends nothing when the confirmation is declined', async () => {
    const { fixture } = await setUp({}, false);
    const sendLinks = vi.mocked(TestBed.inject(DisponibilitesApi).sendLinks);
    button(fixture, 'Envoyer les liens').click();
    await fixture.whenStable();

    expect(sendLinks).not.toHaveBeenCalled();
  });

  it('leaves an inactive-edition refusal to the interceptor: no second message', async () => {
    const { fixture } = await setUp({});
    vi.mocked(TestBed.inject(DisponibilitesApi).sendLinks).mockRejectedValueOnce(
      new ApiError(409, 'conflict', 'inactive', CODE_EDITION_INACTIVE),
    );
    const notify = vi.spyOn(TestBed.inject(NotificationService), 'notify');

    button(fixture, 'Envoyer les liens').click();
    await vi.waitFor(() => expect(TestBed.inject(DisponibilitesApi).sendLinks).toHaveBeenCalled());
    await fixture.whenStable();
    expect(notify).not.toHaveBeenCalled();
  });

  it('greys out « Envoyer les liens » on an inactive edition and says why next to it', async () => {
    const { fixture } = await setUp({});
    seedStore(TestBed.inject(EditionStore), 'courant', {
      id: 'E1',
      nom: 'Année 2025',
      active: false,
      creeLe: null,
    });
    await fixture.whenStable();

    const bouton = button(fixture, 'Envoyer les liens');
    expect(bouton.disabled).toBe(true);
    expect(bouton.getAttribute('aria-describedby')).toBe('liens-edition-inactive');
    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelector('#liens-edition-inactive')!.textContent).toContain(
      "Cette édition n'est pas active",
    );
  });
});

const DECLARATION: DeclarationAdminView = {
  id: 'D1',
  animateurId: 'a1',
  animateurNom: 'A. N.',
  statut: 'EN_ATTENTE',
  joursIndisponibles: ['2026-07-14'],
  souhaits: [],
  souhaitsLabels: [],
  joursActuels: [],
  souhaitsActuelsLabels: [],
  commentaire: null,
  commentaireAdmin: null,
  creeLe: '2026-07-01T08:00:00Z',
  decideLe: null,
};

function button(fixture: ComponentFixture<DisponibilitesPage>, label: string): HTMLButtonElement {
  return [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')].find((candidate) =>
    candidate.textContent?.includes(label),
  ) as HTMLButtonElement;
}

function pendingCarpool(): TeammateRequestView {
  return {
    id: 'K1',
    animateurId: 'A1',
    nature: 'COVOITURAGE',
    status: 'EN_ATTENTE',
    members: [
      { animateurId: 'A1', fullName: 'Alice Martin' },
      { animateurId: 'A2', fullName: 'Bob Durand' },
    ],
    confirmedByAll: true,
    divergentDayCount: 2,
    divergentDays: ['2026-07-10', '2026-07-11'],
    contrainteId: null,
    createdAt: '2026-06-01T10:00:00Z',
    decidedAt: null,
  };
}

function decidedCarpool(
  id: string,
  status: TeammateRequestView['status'],
  overrides: Partial<TeammateRequestView> = {},
): TeammateRequestView {
  return {
    ...pendingCarpool(),
    id,
    status,
    contrainteId: 'C7',
    decidedAt: '2026-06-02T10:00:00Z',
    ...overrides,
  };
}

describe('DisponibilitesPage during a solve', () => {
  const api = {
    declarations: vi.fn(() => Promise.resolve([DECLARATION])),
    configuration: vi.fn(() =>
      Promise.resolve({ collecteOuverte: true, ouverteAujourdhui: true, debut: null, fin: null }),
    ),
    carpools: vi.fn((): Promise<TeammateRequestView[]> => Promise.resolve([])),
    validateCarpool: vi.fn((): Promise<{ request: null; avertissements: Avertissement[] }> =>
      Promise.resolve({ request: null, avertissements: [] }),
    ),
    setCarpoolAside: vi.fn(() => Promise.resolve(undefined)),
    cancelCarpool: vi.fn(() => Promise.resolve(undefined)),
    decide: vi.fn((_id: string): Promise<undefined> => Promise.resolve(undefined)),
    saveConfiguration: vi.fn(),
  };
  const notify = vi.fn();
  let locked: ReturnType<typeof signal<boolean>>;
  let ask: ReturnType<typeof vi.fn>;
  let dialogAnswer: string | null;

  async function mount(
    queryParams: Record<string, string> = {},
  ): Promise<ComponentFixture<DisponibilitesPage>> {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: DisponibilitesApi, useValue: api },
        { provide: NotificationService, useValue: { notify } },
        { provide: ConfirmService, useValue: { ask } },
        {
          provide: MatDialog,
          useValue: { open: vi.fn(() => ({ afterClosed: () => of(dialogAnswer) })) },
        },
        { provide: SolverJobService, useValue: { editingLocked: locked } },
        { provide: Location, useValue: { path: () => '/disponibilites', replaceState: vi.fn() } },
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: { queryParamMap: convertToParamMap(queryParams) },
            queryParamMap: of(convertToParamMap(queryParams)),
          },
        },
      ],
    });
    const fixture = TestBed.createComponent(DisponibilitesPage);
    // The first render runs ngOnInit, which starts the load.
    fixture.detectChanges();
    await fixture.whenStable();
    return fixture;
  }

  beforeEach(() => {
    vi.clearAllMocks();
    locked = signal(false);
    ask = vi.fn(() => Promise.resolve(true));
    dialogAnswer = null;
  });

  it('disables « Appliquer » and « Refuser » while a solve holds the edition, and says why', async () => {
    locked.set(true);
    const fixture = await mount();
    await fixture.whenStable();

    expect(button(fixture, 'Appliquer').disabled).toBe(true);
    expect(button(fixture, 'Refuser').disabled).toBe(true);
    expect((fixture.nativeElement as HTMLElement).querySelector('.locked-hint')).not.toBeNull();
  });

  it('leaves them enabled without a solve', async () => {
    const fixture = await mount();
    await fixture.whenStable();

    expect(button(fixture, 'Appliquer').disabled).toBe(false);
    expect((fixture.nativeElement as HTMLElement).querySelector('.locked-hint')).toBeNull();
  });

  it('sends nothing when a solve started while the confirmation was open, and says so', async () => {
    ask = vi.fn(() => {
      locked.set(true);
      return Promise.resolve(true);
    });
    const fixture = await mount();
    await fixture.whenStable();

    button(fixture, 'Appliquer').click();
    await fixture.whenStable();

    expect(api.decide).not.toHaveBeenCalled();
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ variant: 'warning' }));
  });

  it('applies every declaration shown on one confirmation, a refusal of one naming its id and stopping nothing', async () => {
    const second: DeclarationAdminView = {
      ...DECLARATION,
      id: 'D2',
      animateurId: 'a2',
      souhaitsLabels: ['Ambiance'],
    };
    api.declarations.mockResolvedValueOnce([DECLARATION, second]);
    api.decide.mockImplementation((id: string) =>
      id === 'D1' ? Promise.reject(new Error('Fiche introuvable')) : Promise.resolve(undefined),
    );
    const fixture = await mount();
    await fixture.whenStable();

    button(fixture, 'Appliquer les 2 déclarations affichées').click();
    await fixture.whenStable();

    expect(ask).toHaveBeenCalledTimes(1);
    expect(ask).toHaveBeenCalledWith(
      expect.objectContaining({
        message: expect.stringContaining(
          "2 personne(s), 2 jour(s) d'indisponibilité et 1 souhait(s)",
        ),
      }),
    );
    expect(api.decide.mock.calls.map(([id]) => id)).toEqual(['D1', 'D2']);
    const report = notify.mock.calls.at(-1)?.[0];
    expect(report.title).toContain('1 déclaration(s) appliquée(s), 1 refusée(s)');
    expect(report.message).toContain('a1 : ');
    expect(report.message).not.toContain('A. N.');
    api.decide.mockImplementation(() => Promise.resolve(undefined));
  });

  it('applies as usual once confirmed, no solve running', async () => {
    const fixture = await mount();
    await fixture.whenStable();

    button(fixture, 'Appliquer').click();
    await fixture.whenStable();

    expect(api.decide).toHaveBeenCalledWith('D1', 'application', null);
  });

  it('keeps the covoiturage requests off the declarations tab', async () => {
    api.carpools.mockResolvedValueOnce([pendingCarpool()]);
    const fixture = await mount();
    await fixture.whenStable();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';

    expect(text).not.toContain('Alice Martin, Bob Durand');
    expect(
      (fixture.nativeElement as HTMLElement).querySelector('.dispo-onglet-compte')?.textContent,
    ).toBe('(1)');
  });

  it('shows a pending carpool on its tab with its badge and its divergent days, and validates it', async () => {
    api.carpools.mockResolvedValueOnce([pendingCarpool()]);
    const fixture = await mount({ onglet: 'covoiturage' });
    await fixture.whenStable();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';

    expect(text).toContain('Alice Martin, Bob Durand');
    expect(text).toContain('Confirmé par tous');
    expect(text).toContain('2 jour(s) où leurs indisponibilités déclarées divergent');
    expect(text).not.toContain('Animateur D1');

    button(fixture, "Valider l'arrivée groupée").click();
    await fixture.whenStable();

    expect(api.validateCarpool).toHaveBeenCalledWith('K1');
  });

  it('keeps the default duration of a notification that carries a link', async () => {
    api.carpools.mockResolvedValueOnce([pendingCarpool()]);
    api.validateCarpool.mockResolvedValueOnce({
      request: null,
      avertissements: [
        {
          type: 'MINEUR_SANS_REPRESENTANT',
          message: 'À voir',
          targets: [{ screen: 'ANIMATEURS', ids: ['D1'] }],
        },
      ],
    });
    const fixture = await mount({ onglet: 'covoiturage' });
    await fixture.whenStable();
    notify.mockClear();

    button(fixture, "Valider l'arrivée groupée").click();
    await fixture.whenStable();

    const options = notify.mock.calls[0][0];
    expect(options.lien).toBeDefined();
    expect(options.timeout).toBeUndefined();
  });

  it('sets a carpool aside after a confirmation, and sends nothing when it is declined', async () => {
    api.carpools.mockResolvedValue([pendingCarpool()]);
    const fixture = await mount({ onglet: 'covoiturage' });
    await fixture.whenStable();

    button(fixture, 'Écarter').click();
    await fixture.whenStable();
    expect(api.setCarpoolAside).toHaveBeenCalledWith('K1');

    ask.mockResolvedValue(false);
    button(fixture, 'Écarter').click();
    await fixture.whenStable();
    expect(api.setCarpoolAside).toHaveBeenCalledTimes(1);
    api.carpools.mockReset();
    api.carpools.mockResolvedValue([]);
  });

  it('offers to cancel a validated group once', async () => {
    api.carpools.mockResolvedValueOnce([
      decidedCarpool('K1', 'VALIDEE'),
      // Bob's own demand, validated with the same car: one action for the group.
      decidedCarpool('K2', 'VALIDEE', { animateurId: 'A2' }),
    ]);
    const fixture = await mount({ onglet: 'covoiturage' });
    await fixture.whenStable();

    const actions = [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')].filter(
      (candidate) => candidate.textContent?.includes("Annuler l'arrivée groupée"),
    );
    expect(actions).toHaveLength(1);
  });

  it('cancels a validated group after a confirmation, then no longer lists it', async () => {
    api.carpools.mockResolvedValueOnce([decidedCarpool('K1', 'VALIDEE')]).mockResolvedValue([]);
    const fixture = await mount({ onglet: 'covoiturage' });
    await fixture.whenStable();

    button(fixture, "Annuler l'arrivée groupée").click();
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();

    expect(api.cancelCarpool).toHaveBeenCalledWith('K1');
    expect(button(fixture, "Annuler l'arrivée groupée")).toBeUndefined();
    api.carpools.mockReset();
    api.carpools.mockResolvedValue([]);
  });

  it('sends no cancellation when the confirmation is declined', async () => {
    api.carpools.mockResolvedValueOnce([decidedCarpool('K1', 'VALIDEE')]);
    ask.mockResolvedValue(false);
    const fixture = await mount({ onglet: 'covoiturage' });
    await fixture.whenStable();

    button(fixture, "Annuler l'arrivée groupée").click();
    await fixture.whenStable();

    expect(api.cancelCarpool).not.toHaveBeenCalled();
  });
});
