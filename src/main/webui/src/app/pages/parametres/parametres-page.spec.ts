// The rendered page — this screen holds the most destructive button of the
// application (replay a SQL dump, every edition included). The polyvalent picker and
// the end-of-solve mail are « Paramètres › Calcul », tested in
// `parametres-calcul.spec.ts`.
//
// The scenario operations left this screen: they are covered by
// `scenario-preenregistre.spec.ts` (Débogage), `import-scenario-card.spec.ts`
// (Imports) and `exports-page.spec.ts`.

import { provideSession } from '../../core/testing/session';
import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { ApiService } from '../../core/api.service';
import { AdminApi } from '../../core/api/admin-api';
import { DisponibilitesApi } from '../../core/api/disponibilites-api';
import { EchangesApi } from '../../core/api/echanges-api';
import { JourJService } from '../../core/jour-j.service';
import { EditionsApi } from '../../core/api/editions-api';
import { EditionStore } from '../../core/edition.store';
import { NotificationService } from '../../core/notification.service';
import { PlanSnapshotStore } from '../../core/plan-snapshot.store';
import { PlanningResolutionStore } from '../../core/planning-resolution.store';
import { PlanningStateService } from '../../core/planning-state.service';
import { ProblemesStore } from '../../core/problemes.store';
import { SolverJobService } from '../../core/solver-job.service';
import { ConfirmationRecopie } from '../../shared/confirmation-recopie';
import { InstantaneAvantAction } from '../../shared/instantane-avant-action';
import { ScenarioImportService } from '../../core/scenario-import.service';
import { ParametresPage } from './parametres-page';
import type { EtatSauvegarde, WeatherSettingsView } from '../../core/models';
import { Fake, fakeOf, provideFake } from '../../core/testing/fake';
import { WeatherApi } from '../../core/api/weather-api';

const METEO: WeatherSettingsView = {
  settings: {
    actif: true,
    horizonJours: 5,
    seuilTemperature: 33,
    seuilRafales: 60,
    orage: true,
    prereglageChaleur: null,
    prereglageVent: null,
    prereglageOrage: null,
    modifieLe: '2026-07-01T08:00:00Z',
  },
  state: {
    outcome: 'UNREACHABLE',
    lastAttemptAt: '2026-07-12T04:00:00Z',
    lastReadAt: null,
    unreachableSince: '2026-07-11T04:00:00Z',
    error: 'Le service météo a répondu 500.',
  },
  serviceEnabled: true,
  editionMayEmit: true,
};

function text(element: HTMLElement): string {
  return element.textContent!.replace(/\s+/g, ' ').trim();
}

describe('ParametresPage rendering', () => {
  let fixture: ComponentFixture<ParametresPage>;
  let api: { get: ReturnType<typeof vi.fn> };
  let adminApi: Fake<AdminApi>;
  let weatherApi: Fake<WeatherApi>;
  let recopie: { demander: ReturnType<typeof vi.fn> };
  let instantane: { proposer: ReturnType<typeof vi.fn> };
  let notify: ReturnType<typeof vi.fn>;
  let rename: ReturnType<typeof vi.fn>;
  let saveFoire: ReturnType<typeof vi.fn>;
  let saveSignalements: ReturnType<typeof vi.fn>;
  const editingLocked = signal(false);

  const SAUVEGARDE: EtatSauvegarde = {
    configured: true,
    directory: '/backups',
    active: true,
    retention: 10,
    cron: '0 0 4 * * ?',
    zone: 'Europe/Paris',
    nextRun: '2026-03-09T03:00:00Z',
    lastRun: {
      attemptedAt: '2026-03-08T03:00:00Z',
      succeeded: true,
      file: 'planning-20260308-040000.dump',
      message: null,
    },
    files: [
      {
        name: 'planning-20260308-040000.dump',
        sizeBytes: 5 * 1024 * 1024,
        createdAt: '2026-03-08T03:00:00Z',
      },
      {
        name: 'planning-20260307-040000.dump',
        sizeBytes: 5 * 1024 * 1024,
        createdAt: '2026-03-07T03:00:00Z',
      },
    ],
    directoryError: null,
    alertRecipientMissing: false,
    encrypted: false,
    manualRunning: false,
    manualRun: { attemptedAt: null, succeeded: false, file: null, message: null },
    manualFile: null,
  };

  async function rendre(
    options: {
      adminEmail?: string | null;
      sauvegarde?: EtatSauvegarde;
      /** Which tab to open; the page opens on « Édition » (issue #720). */
      onglet?: 'Instance' | 'Affichage mural';
    } = {},
  ): Promise<void> {
    editingLocked.set(false);
    notify = vi.fn();
    rename = vi.fn(() => Promise.resolve(undefined));
    saveSignalements = vi.fn((actifs: boolean) => Promise.resolve({ actifs }));
    saveFoire = vi.fn((configuration: { foireOuverte: boolean }) =>
      Promise.resolve({
        ...configuration,
        debut: null,
        fin: null,
        ouverteAujourdhui: configuration.foireOuverte,
      }),
    );
    recopie = { demander: vi.fn(() => Promise.resolve(true)) };
    instantane = { proposer: vi.fn(() => Promise.resolve(undefined)) };
    api = { get: vi.fn(() => Promise.resolve([])) };
    adminApi = fakeOf<AdminApi>({
      mailConfig: () =>
        Promise.resolve({
          adminEmail: options.adminEmail === undefined ? 'admin@exemple.test' : options.adminEmail,
        }),
      backups: () => Promise.resolve(options.sauvegarde ?? SAUVEGARDE),
      startManualBackup: () =>
        Promise.resolve({
          ...(options.sauvegarde ?? SAUVEGARDE),
          manualRun: {
            attemptedAt: '2026-03-09T10:00:00Z',
            succeeded: false,
            file: null,
            message: 'pg_dump failed (exit 1): connection refused',
          },
        }),
      setBackupsActive: (active) =>
        Promise.resolve({
          ...(options.sauvegarde ?? SAUVEGARDE),
          active,
        }),
      notificationSettings: () =>
        Promise.resolve({
          actives: false,
          heureRappelVeille: '18:00:00',
          delaiRelanceHeures: 72,
          ancienneteEchangeJours: 3,
          alarmeVacationMinutes: 30,
        }),
      organisationContact: () => Promise.resolve({ telephone: '01 23 45 67 89', email: null }),
      saveOrganisationContact: (contact) => Promise.resolve(contact),
    });
    weatherApi = fakeOf<WeatherApi>({
      settings: () => Promise.resolve(METEO),
      save: (settings) => Promise.resolve({ ...METEO, settings }),
      test: () =>
        Promise.resolve({
          outOfForecast: false,
          noPlace: false,
          error: null,
          days: [
            {
              date: '2026-07-15',
              maxTemperature: 36,
              maxGust: 40,
              storm: false,
              places: 2,
              exceeded: ['chaleur'],
            },
          ],
        }),
    });
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        provideSession(),
        { provide: ApiService, useValue: api },
        provideFake(AdminApi, adminApi),
        provideFake(WeatherApi, weatherApi),
        {
          provide: EditionStore,
          useValue: {
            courant: () => ({ id: 'E1', nom: 'Festival 2026' }),
            reload: vi.fn(() => Promise.resolve(undefined)),
          },
        },
        { provide: EditionsApi, useValue: { rename } },
        {
          provide: DisponibilitesApi,
          useValue: {
            configuration: vi.fn(() =>
              Promise.resolve({ collecteOuverte: false, debut: null, fin: null }),
            ),
            saveConfiguration: vi.fn(),
          },
        },
        {
          provide: JourJService,
          useValue: {
            configurationSignalements: vi.fn(() => Promise.resolve({ actifs: true })),
            configureSignalements: saveSignalements,
          },
        },
        {
          provide: EchangesApi,
          useValue: {
            configuration: vi.fn(() =>
              Promise.resolve({
                foireOuverte: false,
                debut: null,
                fin: null,
                ouverteAujourdhui: false,
              }),
            ),
            saveConfiguration: saveFoire,
          },
        },
        {
          provide: ProblemesStore,
          useValue: {
            report: () => null,
            reloadFeasibility: vi.fn(() => Promise.resolve(undefined)),
          },
        },
        { provide: PlanningStateService, useValue: { set: vi.fn() } },
        {
          provide: PlanningResolutionStore,
          useValue: { reload: vi.fn(() => Promise.resolve(undefined)) },
        },
        {
          provide: SolverJobService,
          useValue: {
            solverBusy: () => editingLocked(),
            editingLocked,
            activeJobDescription: () => 'Une résolution est en cours.',
          },
        },
        { provide: NotificationService, useValue: { notify } },
        {
          provide: PlanSnapshotStore,
          useValue: { capturer: vi.fn(() => Promise.resolve(undefined)) },
        },
        { provide: InstantaneAvantAction, useValue: instantane },
        { provide: ConfirmationRecopie, useValue: recopie },
        {
          provide: ScenarioImportService,
          useValue: {
            importer: vi.fn(() => Promise.resolve({ status: 'imported', result: null })),
            rechargerApresImport: vi.fn(() => Promise.resolve(undefined)),
          },
        },
      ],
    });
    fixture = TestBed.createComponent(ParametresPage);
    await fixture.whenStable();
    if (options.onglet) {
      await openTab(options.onglet);
    }
  }

  /** Clicks a tab of the toggle group, as a reader does — the cards under it are then rendered. */
  async function openTab(nom: string): Promise<void> {
    // The instance's tabs are folded under « Réglages avancés » (ADR 0090).
    const avance = Array.from(racine().querySelectorAll('button')).find((each) =>
      each.textContent!.includes('Réglages avancés'),
    );
    if (avance && avance.getAttribute('aria-expanded') !== 'true') {
      avance.click();
      await fixture.whenStable();
    }
    const onglet = Array.from(racine().querySelectorAll('mat-button-toggle')).find((each) =>
      each.textContent!.includes(nom),
    );
    expect(onglet, `onglet « ${nom} » absent`).toBeDefined();
    (onglet as HTMLElement).querySelector('button')!.click();
    await fixture.whenStable();
  }

  function racine(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  /** One card of the page, found by its heading — several now carry a switch. */
  function carte(titre: string): HTMLElement {
    const trouve = Array.from(racine().querySelectorAll('mat-card')).find((each) =>
      each.textContent!.includes(titre),
    );
    expect(trouve, `carte « ${titre} » absente`).toBeDefined();
    return trouve as HTMLElement;
  }

  it('shows the weather alert, its last state and the attribution, and tests it on demand', async () => {
    await rendre();

    const text = racine().textContent!.replace(/\s+/g, ' ');
    expect(text).toContain('Alerte météo');
    expect(text).toContain('Service météo injoignable depuis le');
    expect(text).toContain('Open-Meteo.com');
    const tester = Array.from(racine().querySelectorAll('button')).find((bouton) =>
      bouton.textContent!.includes('Tester maintenant'),
    )!;
    tester.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(weatherApi.test).toHaveBeenCalledOnce();
    expect(racine().textContent).toContain('seuil franchi : chaleur');
  });

  it('opens the advanced fold for an expert tab, and leaving it does not fold the tabs away', async () => {
    await rendre();
    const bouton = () =>
      Array.from(racine().querySelectorAll('button')).find((each) =>
        each.textContent!.includes('Réglages avancés'),
      )!;
    expect(bouton().getAttribute('aria-expanded')).toBe('false');

    fixture.componentInstance['changerOnglet']('instance');
    await fixture.whenStable();
    expect(bouton().getAttribute('aria-expanded')).toBe('true');

    fixture.componentInstance['changerOnglet']('comptes');
    await fixture.whenStable();
    const noms = Array.from(racine().querySelectorAll('mat-button-toggle')).map(
      (each) => each.textContent ?? '',
    );
    expect(noms.some((nom) => nom.includes('Instance'))).toBe(true);
    expect(bouton().getAttribute('aria-expanded')).toBe('true');
  });

  it('points to « Règles du planning » for what decides the plan', async () => {
    await rendre();

    const lien = racine().querySelector('a[href="/regles"]');
    expect(lien?.textContent).toContain('Règles du planning');
  });

  it('renames the edition from its own tab, once the name changed', async () => {
    await rendre();
    const champ = racine().querySelector('input[name="nomEdition"]') as HTMLInputElement;
    expect(champ.value).toBe('Festival 2026');

    champ.value = 'Festival 2027';
    champ.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    carte("Nom de l'édition").querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();

    expect(rename).toHaveBeenCalledExactlyOnceWith('E1', 'Festival 2027');
  });

  /** Échanges keeps one line of the foire's state: its switch and its dates live here. */
  it('opens the foire from the guichets, with its dates', async () => {
    await rendre();
    const guichets = carte('Guichets');
    const foire = guichets.querySelector('section[aria-labelledby="guichet-foire"]') as HTMLElement;
    (foire.querySelector('mat-slide-toggle button[role="switch"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    (
      Array.from(foire.querySelectorAll('button')).find((each) =>
        each.textContent!.includes('Enregistrer'),
      ) as HTMLButtonElement
    ).click();
    await fixture.whenStable();

    expect(saveFoire).toHaveBeenCalledExactlyOnceWith({
      foireOuverte: true,
      debut: null,
      fin: null,
    });
  });

  /** « Je ne pourrai pas venir » has no dates: the switch writes at once. */
  it('switches « Je ne pourrai pas venir » off from the guichets, at once', async () => {
    await rendre();
    const section = carte('Guichets').querySelector(
      'section[aria-labelledby="guichet-signalements"]',
    ) as HTMLElement;
    const bascule = section.querySelector(
      'mat-slide-toggle button[role="switch"]',
    ) as HTMLButtonElement;
    expect(bascule.getAttribute('aria-checked')).toBe('true');

    bascule.click();
    await fixture.whenStable();

    expect(saveSignalements).toHaveBeenCalledExactlyOnceWith(false);
    expect(notify).toHaveBeenCalledWith(
      expect.objectContaining({ title: expect.stringContaining("n'est plus proposé") }),
    );
    expect(bascule.getAttribute('aria-checked')).toBe('false');
  });

  it('keeps the reason on screen when the switch could not be saved', async () => {
    await rendre();
    saveSignalements.mockRejectedValueOnce(new Error('serveur indisponible'));
    const section = carte('Guichets').querySelector(
      'section[aria-labelledby="guichet-signalements"]',
    ) as HTMLElement;
    const bascule = section.querySelector(
      'mat-slide-toggle button[role="switch"]',
    ) as HTMLButtonElement;

    bascule.click();
    await fixture.whenStable();

    expect(carte('Guichets').textContent).toContain('serveur indisponible');
    expect(bascule.getAttribute('aria-checked')).toBe('true');
  });

  it("shows the organisation's contact the espace will display", async () => {
    await rendre();

    const telephone = carte("Contact de l'organisation").querySelector(
      'input[name="telephone"]',
    ) as HTMLInputElement;
    expect(telephone.value).toBe('01 23 45 67 89');
  });

  // The automatic backup. What an administrator comes to this card for is one
  // question — "is the database still being backed up?" — so what it must
  // never do is answer it by silence: a missing directory, a failed night and
  // a dead deployment all look the same on a card that only shows a switch.

  it('shows where the dumps go, how many are kept and which ones are there', async () => {
    await rendre({ onglet: 'Instance' });

    const contenu = text(carte('Sauvegarde automatique'));
    expect(contenu).toContain('/backups');
    expect(contenu).toContain('10 sauvegardes');
    expect(contenu).toContain('planning-20260308-040000.dump');
    expect(contenu).toContain('5.0 Mo');
  });

  it('reports the last failed night instead of looking idle', async () => {
    await rendre({
      onglet: 'Instance',
      sauvegarde: {
        ...SAUVEGARDE,
        lastRun: {
          attemptedAt: '2026-03-08T03:00:00Z',
          succeeded: false,
          file: null,
          message: 'pg_dump failed (exit 1): connection refused',
        },
      },
    });

    expect(text(carte('Sauvegarde automatique'))).toContain('connection refused');
  });

  it('warns that a failed night alerts nobody when no admin address is configured', async () => {
    await rendre({
      onglet: 'Instance',
      sauvegarde: { ...SAUVEGARDE, alertRecipientMissing: true },
    });
    expect(text(carte('Sauvegarde automatique'))).toContain('MAIL_ADMIN');
  });

  it('says whether the copies are encrypted', async () => {
    await rendre({ onglet: 'Instance' });
    expect(text(carte('Sauvegarde automatique'))).toContain('Copies non chiffrées');

    await rendre({ onglet: 'Instance', sauvegarde: { ...SAUVEGARDE, encrypted: true } });
    expect(text(carte('Sauvegarde automatique'))).toContain('Copies chiffrées');
  });

  it('says nothing about alerts when an admin address will receive them', async () => {
    await rendre({ onglet: 'Instance' });
    expect(text(carte('Sauvegarde automatique'))).not.toContain('MAIL_ADMIN');
  });

  it('says the feature is inert when the deployment configured no directory', async () => {
    await rendre({
      onglet: 'Instance',
      sauvegarde: { ...SAUVEGARDE, configured: false, directory: null, files: [], nextRun: null },
    });

    const contenu = text(carte('Sauvegarde automatique'));
    expect(contenu).toContain('BACKUP_DIR');
    // No switch to flip: turning one on would promise a backup nothing writes.
    expect(carte('Sauvegarde automatique').querySelector('mat-slide-toggle')).toBeNull();
  });

  it('suspends the nightly backup through the server, never in the browser alone', async () => {
    await rendre({ onglet: 'Instance' });

    const bascule = carte('Sauvegarde automatique').querySelector(
      'mat-slide-toggle button[role="switch"]',
    ) as HTMLButtonElement;
    bascule.click();
    await fixture.whenStable();

    expect(adminApi.setBackupsActive).toHaveBeenCalledExactlyOnceWith(false);
    expect(notify).toHaveBeenCalled();
  });

  it('starts a manual backup through the server and shows why it failed', async () => {
    await rendre({ onglet: 'Instance' });

    const bouton = Array.from(carte('Sauvegarde automatique').querySelectorAll('button')).find(
      (b) => b.textContent?.includes('Sauvegarder maintenant'),
    ) as HTMLButtonElement;
    expect(bouton.classList.contains('write-action')).toBe(true);
    bouton.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(adminApi.startManualBackup).toHaveBeenCalledOnce();
    expect(text(carte('Sauvegarde automatique'))).toContain('connection refused');
  });

  it('offers no manual backup when the deployment configured no directory', async () => {
    await rendre({
      onglet: 'Instance',
      sauvegarde: { ...SAUVEGARDE, configured: false, directory: null, files: [], nextRun: null },
    });

    expect(text(carte('Sauvegarde automatique'))).not.toContain('Sauvegarder maintenant');
  });

  it('disables the button while a manual backup is being written', async () => {
    await rendre({ onglet: 'Instance', sauvegarde: { ...SAUVEGARDE, manualRunning: true } });

    const bouton = Array.from(carte('Sauvegarde automatique').querySelectorAll('button')).find(
      (b) => b.textContent?.includes('Sauvegarder maintenant'),
    ) as HTMLButtonElement;
    expect(bouton.disabled).toBe(true);
    expect(text(carte('Sauvegarde automatique'))).toContain('Sauvegarde en cours');
  });
});
