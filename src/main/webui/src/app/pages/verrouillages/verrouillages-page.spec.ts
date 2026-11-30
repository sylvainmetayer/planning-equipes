// A rendering test, against the project's taste for logic tests, because the
// defect it guards lives in the template and nowhere else: an `ngModel` inside
// a `<form>` with no `name` throws NG01352 at init, Angular Material then
// leaves the `mat-label` unrendered, and every field of the lock form loses its
// accessible name. Nothing else fails — the page still paints three boxes — so
// only the DOM tells the truth.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NotificationService } from '../../core/notification.service';
import { PlanningStateService } from '../../core/planning-state.service';
import { BulkResult, ReferenceDataStore } from '../../core/reference-data.store';
import { SessionExpireeError } from '../../core/api.service';
import { SolverJobService } from '../../core/solver-job.service';
import { VerrouillageStore } from '../../core/verrouillage.store';
import {
  Animateur,
  Creneau,
  PlanningEvenement,
  Stand,
  VerrouillagePlanning,
} from '../../core/models';
import { Fake, fakeOf, provideFake } from '../../core/testing/fake';
import { ConfirmService } from '../../shared/confirm-dialog';
import { VerrouillagesPage } from './verrouillages-page';

const CRENEAUX: Creneau[] = [
  { id: 1, jour: 1, date: '2026-07-10', heureDebut: '10:00', heureFin: '12:00' },
  { id: 2, jour: 2, date: '2026-07-11', heureDebut: '10:00', heureFin: '12:00' },
];

function animateur(id: string, prenom: string, nom: string): Animateur {
  return {
    id,
    prenom,
    nom,
    dateNaissance: '1990-01-01',
    manager: false,
    competences: {},
    souhaits: [],
    joursIndisponibles: [],
  };
}

function stand(id: string, nom: string): Stand {
  return {
    id,
    nom,
    typologiesProposees: [],
    effectifMin: 1,
    effectifMax: 2,
    reserveMajeurs: false,
    premium: false,
    niveauEffort: 'NORMAL',
    emplacement: null,
    horaires: [],
  };
}

function mount() {
  const animateurs = signal<Animateur[]>([]);
  const verrouillages = signal<VerrouillagePlanning[]>([]);
  TestBed.configureTestingModule({
    providers: [
      provideZonelessChangeDetection(),
      provideRouter([]),
      provideFake(
        ReferenceDataStore,
        fakeOf<ReferenceDataStore>({
          creneaux: signal(CRENEAUX),
          animateurs,
          stands: signal([]),
          reload: () => Promise.resolve(undefined),
        }),
      ),
      provideFake(
        VerrouillageStore,
        fakeOf<VerrouillageStore>({ verrouillages, reload: () => Promise.resolve(undefined) }),
      ),
      { provide: SolverJobService, useValue: { editingLocked: signal(false) } },
      { provide: NotificationService, useValue: { notify: vi.fn() } },
      { provide: ConfirmService, useValue: { ask: vi.fn(() => Promise.resolve(true)) } },
      {
        provide: PlanningStateService,
        useValue: { loadForDisplay: vi.fn(() => Promise.resolve(null)) },
      },
    ],
  });
  return { fixture: TestBed.createComponent(VerrouillagesPage), animateurs, verrouillages };
}

/**
 * The name a screen reader — and `getByLabel` — would announce for a control,
 * resolved through `aria-labelledby` the way Angular Material wires a
 * `mat-label` to the control of its `mat-form-field`.
 */
function accessibleName(root: HTMLElement, control: Element): string {
  // Material names a mat-select through aria-labelledby, and a plain matInput
  // through a <label for>. Both must resolve to something for the field to be
  // reachable by its label.
  const ids = control.getAttribute('aria-labelledby')?.split(/\s+/) ?? [];
  const byLabelledBy = ids
    .map((id) => root.querySelector(`[id="${id}"]`)?.textContent?.trim() ?? '')
    .join(' ')
    .trim();
  if (byLabelledBy !== '') {
    return byLabelledBy;
  }
  const id = control.getAttribute('id');
  return id ? (root.querySelector(`label[for="${id}"]`)?.textContent?.trim() ?? '') : '';
}

describe('VerrouillagesPage lock form', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('labels every field of the form, so each control can be named and aimed at', async () => {
    const { fixture } = mount();
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;

    const form = root.querySelector('form.form-grid');
    expect(form).not.toBeNull();
    const controls = Array.from(form!.querySelectorAll('mat-select, input[matInput]'));
    // Type, the two target fields of the default type, and the reason.
    expect(controls).toHaveLength(4);
    for (const control of controls) {
      expect(accessibleName(root, control)).not.toBe('');
    }
  });

  it('opens on the animateur-on-a-timeslot type and names its two target fields', async () => {
    const { fixture } = mount();
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;

    // The default type drives which target field is rendered; the e2e suite
    // reaches this very select by its label.
    const selects = Array.from(root.querySelectorAll('form.form-grid mat-select'));
    const names = selects.map((select) => accessibleName(root, select));
    expect(names).toEqual(['Type', 'Animateur', 'Créneau']);
  });

  it('binds each control to a named form control, which is what makes the label render', async () => {
    const { fixture } = mount();
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;

    // The root cause guard: NG01352 is thrown per unnamed ngModel, and it is
    // that throw — not a styling choice — that swallows the labels above.
    const controls = Array.from(
      root.querySelectorAll('form.form-grid mat-select, form.form-grid input[matInput]'),
    );
    for (const control of controls) {
      expect(control.getAttribute('name')).toBeTruthy();
    }
  });
});

describe('VerrouillagesPage impact and list', () => {
  let fixture: ComponentFixture<VerrouillagesPage>;
  let verrous: Fake<VerrouillageStore>;
  let confirm: Fake<ConfirmService>;
  let notify: ReturnType<typeof vi.fn>;
  const editingLocked = signal(false);

  const ANIMATEURS = [animateur('a1', 'Amélie', 'Nothomb'), animateur('a2', 'Marcel', 'Proust')];
  const STANDS = [stand('s1', 'Loup-Garou')];

  /** Three staffed seats: two on day 1 (one per animateur), one on day 2. */
  function planning(): PlanningEvenement {
    const jour1 = CRENEAUX[0];
    const jour2 = CRENEAUX[1];
    return {
      animateurs: ANIMATEURS,
      score: null,
      postes: [
        { id: 'p1', creneau: jour1, stand: STANDS[0], animateur: ANIMATEURS[0] },
        { id: 'p2', creneau: jour1, stand: STANDS[0], animateur: ANIMATEURS[1] },
        { id: 'p3', creneau: jour2, stand: STANDS[0], animateur: ANIMATEURS[0] },
        { id: 'p4', creneau: jour2, stand: STANDS[0], animateur: null },
      ],
    };
  }

  async function rendre(
    evenement: PlanningEvenement | null,
    verrouillages: VerrouillagePlanning[] = [],
  ): Promise<void> {
    editingLocked.set(false);
    notify = vi.fn();
    confirm = fakeOf<ConfirmService>({ ask: () => Promise.resolve(true) });
    verrous = fakeOf<VerrouillageStore>({
      verrouillages: signal(verrouillages),
      reload: () => Promise.resolve(undefined),
      create: () => Promise.resolve([]),
      remove: () => Promise.resolve(undefined),
      removeMany: (ids) => Promise.resolve({ succes: [...ids], echecs: [], avertissements: [] }),
    });
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        {
          provide: ReferenceDataStore,
          useValue: {
            creneaux: signal(CRENEAUX),
            animateurs: signal(ANIMATEURS),
            stands: signal(STANDS),
            reload: vi.fn(() => Promise.resolve(undefined)),
          },
        },
        provideFake(VerrouillageStore, verrous),
        { provide: SolverJobService, useValue: { editingLocked } },
        { provide: NotificationService, useValue: { notify } },
        provideFake(ConfirmService, confirm),
        {
          provide: PlanningStateService,
          useValue: { loadForDisplay: vi.fn(() => Promise.resolve(evenement)) },
        },
      ],
    });
    fixture = TestBed.createComponent(VerrouillagesPage);
    await fixture.whenStable();
  }

  function racine(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  /** Picks an option of a `mat-select` the way a user does: open, then click. */
  async function choisir(name: string, libelle: string): Promise<void> {
    const select = racine().querySelector(`mat-select[name="${name}"]`) as HTMLElement;
    (select.querySelector('.mat-mdc-select-trigger') as HTMLElement).click();
    await fixture.whenStable();
    const option = Array.from(document.querySelectorAll('mat-option')).find(
      (each) => each.textContent!.replace(/\s+/g, ' ').trim() === libelle,
    );
    expect(option, `option « ${libelle} » absente`).toBeDefined();
    (option as HTMLElement).click();
    await fixture.whenStable();
  }

  function message(): string {
    return (racine().querySelector('.verrouillages-apercu')?.textContent ?? '')
      .replace(/\s+/g, ' ')
      .trim();
  }

  function boutonVerrouiller(): HTMLButtonElement {
    return Array.from(racine().querySelectorAll('mat-card-actions button')).find((each) =>
      each.textContent!.includes('Verrouiller'),
    ) as HTMLButtonElement;
  }

  it('stays silent, and refuses to lock, until a target is named', async () => {
    await rendre(planning());

    expect(message()).toBe('');
    expect(boutonVerrouiller().disabled).toBe(true);
  });

  it('counts the already-staffed seats a day-wide lock would freeze', async () => {
    await rendre(planning());

    await choisir('type', 'Journée');

    await choisir('jour', '2026-07-10');

    // "Je verrouille" turns into "je fige deux sièges", before the solve.
    expect(message()).toContain('2 affectation(s) déjà enregistrée(s) seront figées');
    expect(boutonVerrouiller().disabled).toBe(false);
  });

  it('counts one animateur on one timeslot, and ignores the empty seats', async () => {
    await rendre(planning());

    await choisir('animateurId', 'Amélie Nothomb');
    await choisir('creneauId', '2026-07-10 10:00–12:00');

    // One staffed seat for Amélie on that timeslot; her seat of day 2 is not covered.
    expect(message()).toContain('1 affectation(s)');
    // The count is a preview; who and when are read on Journée.
    const lien = racine().querySelector('.verrouillages-apercu a') as HTMLAnchorElement;
    expect(lien.getAttribute('href')).toMatch(/^\/journee\?animateur=/);
  });

  it('says plainly when the target covers nothing yet, instead of showing a bare zero', async () => {
    await rendre(planning());

    await choisir('type', 'Stand sur une journée');
    await choisir('standId', 'Loup-Garou');
    await choisir('jour', '2026-07-10');
    expect(message()).toContain('2 affectation(s)');

    await rendre({ animateurs: [], postes: [], score: null });
    await choisir('type', 'Journée');
    await choisir('jour', '2026-07-10');
    // No plan at all: silence rather than a misleading "0 affectation".
    expect(message()).toBe('');
  });

  it('sends only the field matching the chosen type, and clears the reason on success', async () => {
    await rendre(planning());

    await choisir('animateurId', 'Amélie Nothomb');
    await choisir('creneauId', '2026-07-10 10:00–12:00');
    const raison = racine().querySelector('input[name="raison"]') as HTMLInputElement;
    raison.value = 'Équipe fixée avec le client';
    raison.dispatchEvent(new Event('input'));
    await fixture.whenStable();

    boutonVerrouiller().click();
    await fixture.whenStable();

    expect(verrous.create).toHaveBeenCalledWith({
      type: 'ANIMATEUR_CRENEAU',
      animateurId: 'a1',
      standId: null,
      creneauId: 1,
      jour: null,
      raison: 'Équipe fixée avec le client',
    });
    // Left filled, the reason would silently ride along on the next lock.
    expect((racine().querySelector('input[name="raison"]') as HTMLInputElement).value).toBe('');
    expect(notify.mock.calls.at(-1)![0].variant).toBe('success');
  });

  // A lock is never refused over what it freezes (décision 0003): it pins the
  // seats, it does not exempt them, and the warning is what says so.
  it('shows what the lock froze that already breaks a hard rule, and saves it anyway', async () => {
    await rendre(planning());
    verrous.create.mockResolvedValue([
      {
        type: 'VERROUILLAGE_SUR_VIOLATION_DURE',
        message: 'Le verrouillage V1 fige 2 situation(s)…',
        targets: [],
      },
    ]);

    await choisir('type', 'Journée');

    await choisir('jour', '2026-07-10');
    boutonVerrouiller().click();
    await fixture.whenStable();

    const snack = notify.mock.calls.at(-1)![0];
    expect(snack.variant).toBe('warning');
    expect(snack.timeout).toBe(0);
    expect(snack.message).toContain('V1');
  });

  it('reports a refused lock instead of pretending it was saved', async () => {
    await rendre(planning());
    verrous.create.mockRejectedValue(new Error('déjà verrouillé'));

    await choisir('type', 'Journée');

    await choisir('jour', '2026-07-10');
    boutonVerrouiller().click();
    await fixture.whenStable();

    const dernier = notify.mock.calls.at(-1)![0];
    expect(dernier.variant).toBe('error');
    expect(dernier.message).toContain('déjà verrouillé');
  });

  it('names the target of each lock by its label, never by a raw id', async () => {
    await rendre(planning(), [
      {
        id: '1',
        type: 'ANIMATEUR_CRENEAU',
        animateurId: 'a1',
        standId: null,
        creneauId: 1,
        creneauDate: '2026-07-10',
        creneauHeureDebut: '10:00',
        creneauHeureFin: '12:00',
        jour: null,
        raison: null,
      },
      {
        id: '2',
        type: 'STAND_JOUR',
        animateurId: null,
        standId: 's1',
        creneauId: null,
        jour: '2026-07-10',
        raison: 'Demande du client',
      },
      {
        id: '3',
        type: 'JOUR',
        animateurId: null,
        standId: null,
        creneauId: null,
        jour: '2026-07-10',
        raison: null,
      },
      {
        id: '4',
        type: 'ANIMATEUR_CRENEAU',
        animateurId: 'a2',
        standId: null,
        creneauId: 1,
        creneauDate: '2026-07-10',
        creneauHeureDebut: '10:00',
        creneauHeureFin: '12:00',
        jour: null,
        raison: null,
      },
    ]);

    const cibles = Array.from(racine().querySelectorAll('tbody tr')).map((row) =>
      row.querySelectorAll('td')[2].textContent!.trim(),
    );
    expect(cibles).toEqual([
      'Amélie Nothomb · 2026-07-10 10:00–12:00',
      'Loup-Garou · 2026-07-10',
      '2026-07-10',
      'Marcel Proust · 2026-07-10 10:00–12:00',
    ]);
    expect(
      racine().querySelectorAll('tbody tr')[1].querySelectorAll('td')[1].textContent!,
    ).toContain('Stand sur une journée');
  });

  it('keeps a lock whose vacation the grid no longer holds, and says it is waiting', async () => {
    // Issue #577: the créneau was deleted and never recreated. The lock used to
    // be cascaded away without a word, taking with it the promise a validated
    // échange made; it now waits, and the row says so.
    await rendre(planning(), [
      {
        id: '9',
        type: 'ANIMATEUR_CRENEAU',
        animateurId: 'a1',
        standId: null,
        creneauId: null,
        creneauDate: '2026-07-11',
        creneauHeureDebut: '14:00',
        creneauHeureFin: '18:00',
        jour: null,
        raison: null,
        vacationMissing: true,
      },
    ]);

    const cellules = racine().querySelectorAll('tbody tr')[0].querySelectorAll('td');
    expect(cellules[2].textContent!.trim()).toBe('Amélie Nothomb · 2026-07-11 14:00–18:00');
    expect(cellules[3].textContent!).toContain('En attente');
  });

  it('falls back to the stored id when the target no longer exists', async () => {
    await rendre(planning(), [
      {
        id: '1',
        type: 'STAND_JOUR',
        animateurId: null,
        standId: 'disparu',
        creneauId: null,
        jour: '2026-07-10',
        raison: null,
      },
    ]);

    // A lock aimed at a deleted animateur must stay visible, and removable.
    expect(
      racine().querySelectorAll('tbody tr')[0].querySelectorAll('td')[2].textContent!.trim(),
    ).toBe('disparu · 2026-07-10');
  });

  it('never unlocks without an explicit confirmation', async () => {
    await rendre(planning(), [
      {
        id: '7',
        type: 'JOUR',
        animateurId: null,
        standId: null,
        creneauId: null,
        jour: '2026-07-10',
        raison: null,
      },
    ]);
    confirm.ask.mockResolvedValue(false);

    (racine().querySelector('tbody .row-actions button') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(verrous.remove).not.toHaveBeenCalled();

    confirm.ask.mockResolvedValue(true);
    (racine().querySelector('tbody .row-actions button') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(verrous.remove).toHaveBeenCalledWith('7');
  });

  it('says the planning is fully re-optimisable when no lock is posed', async () => {
    await rendre(planning());

    expect(racine().querySelector('.empty-hint')!.textContent!).toContain(
      'le prochain calcul peut tout changer',
    );
  });

  it('follows an ?ids= a warning link brings while the page is already on screen', async () => {
    await rendre(planning(), [lock('V1', 'a1'), lock('V2', 'a2'), lock('V3', null)]);
    expect(racine().querySelectorAll('tbody tr').length).toBe(3);

    await TestBed.inject(Router).navigateByUrl('/?ids=V1,V3');
    await fixture.whenStable();

    expect(racine().querySelectorAll('tbody tr').length).toBe(2);
    await TestBed.inject(Router).navigateByUrl('/');
  });

  it('disables locking and unlocking while a solve is running', async () => {
    await rendre(planning(), [
      {
        id: '7',
        type: 'JOUR',
        animateurId: null,
        standId: null,
        creneauId: null,
        jour: '2026-07-10',
        raison: null,
      },
    ]);
    await choisir('type', 'Journée');
    await choisir('jour', '2026-07-10');
    editingLocked.set(true);
    await fixture.whenStable();

    // A lock posed mid-solve would not be taken into account by the run anyway.
    expect(boutonVerrouiller().disabled).toBe(true);
    expect(
      (racine().querySelector('tbody .row-actions button') as HTMLButtonElement).disabled,
    ).toBe(true);
  });

  describe('the selection and « Déverrouiller la sélection »', () => {
    const LOCKS = [lock('V1', 'a1'), lock('V2', 'a2'), lock('V3', null)];

    function checkboxes(): HTMLInputElement[] {
      return [...racine().querySelectorAll<HTMLInputElement>('tbody input[type="checkbox"]')];
    }

    function bulkButton(label: string): HTMLButtonElement {
      const button = [...racine().querySelectorAll<HTMLButtonElement>('.bulk-bar button')].find(
        (each) => each.textContent!.includes(label),
      );
      expect(button, `bouton « ${label} » absent`).toBeDefined();
      return button!;
    }

    async function tick(...indexes: number[]): Promise<void> {
      for (const index of indexes) {
        checkboxes()[index].click();
      }
      await fixture.whenStable();
    }

    it('selects every lock of the narrowing with « tout sélectionner », and ticks one with Space', async () => {
      await rendre(planning(), LOCKS);
      const page = fixture.componentInstance;
      page['onlyAnimateurs'].set(['a1', 'a2']);
      await fixture.whenStable();

      racine().querySelector<HTMLInputElement>('thead input[type="checkbox"]')!.click();
      await fixture.whenStable();
      expect(page['selection'].selectedIds()).toEqual(['V1', 'V2']);
      expect(racine().querySelector('.bulk-bar-scope')).not.toBeNull();
      expect(bulkButton('Déverrouiller la sélection')).toBeDefined();

      page['showAll']();
      await fixture.whenStable();
      const row = racine().querySelectorAll<HTMLElement>('tbody tr')[2];
      row.dispatchEvent(new KeyboardEvent('keydown', { key: ' ', bubbles: true }));
      await fixture.whenStable();
      expect(page['selection'].selectedIds()).toEqual(['V1', 'V2', 'V3']);
      expect(row.classList).toContain('row-selected');
    });

    it('unlocks the ticked locks after one confirmation giving their count', async () => {
      await rendre(planning(), LOCKS);
      const changed: unknown[] = [];
      fixture.componentInstance.changed.subscribe((event) => changed.push(event));
      await tick(0, 2);

      bulkButton('Déverrouiller la sélection').click();
      await fixture.whenStable();

      expect(confirm.ask).toHaveBeenCalledOnce();
      expect(confirm.ask.mock.calls[0][0].title).toBe('Déverrouiller 2 verrouillage(s) ?');
      expect(verrous.removeMany).toHaveBeenCalledWith(['V1', 'V3']);
      expect(verrous.remove).not.toHaveBeenCalled();
      expect(changed).toHaveLength(1);
      const report = notify.mock.calls.at(-1)![0];
      expect(report.variant).toBe('success');
      expect(report.title).toBe('Suppression de 2 verrouillages effectuée.');
    });

    it('lifts nothing when the confirmation is declined', async () => {
      await rendre(planning(), LOCKS);
      confirm.ask.mockResolvedValue(false);
      await tick(0);

      bulkButton('Déverrouiller la sélection').click();
      await fixture.whenStable();

      expect(verrous.removeMany).not.toHaveBeenCalled();
      expect(notify).not.toHaveBeenCalled();
    });

    it('reports what was lifted and what a running solve refused, naming nobody', async () => {
      await rendre(planning(), LOCKS);
      const changed: unknown[] = [];
      fixture.componentInstance.changed.subscribe((event) => changed.push(event));
      verrous.removeMany.mockResolvedValue({
        succes: ['V1'],
        echecs: [{ id: 'V2', message: 'Une résolution est en cours sur cette édition.' }],
        avertissements: [],
      });
      await tick(0, 1);

      bulkButton('Déverrouiller la sélection').click();
      await fixture.whenStable();

      // The lifted one is gone: the next solve has something new to respect.
      expect(changed).toHaveLength(1);
      const report = notify.mock.calls.at(-1)![0];
      expect(report.variant).toBe('error');
      expect(report.title).toBe("1 verrouillages n'ont pas pu être supprimés.");
      expect(report.message).toContain('Suppression de 1 verrouillages effectuée.');
      expect(report.message).toContain(
        'Animateur sur un créneau a2 · 1 : Une résolution est en cours sur cette édition.',
      );
      // The report outlives the logout in the notifications log: an id, never a name.
      expect(report.message).not.toContain('Proust');
    });

    it('refuses a second start while a batch runs, and greys the button meanwhile', async () => {
      await rendre(planning(), LOCKS);
      let finish!: (result: BulkResult) => void;
      verrous.removeMany.mockReturnValue(new Promise<BulkResult>((resolve) => (finish = resolve)));
      await tick(0, 1);

      const first = fixture.componentInstance['unlockSelection']();
      await fixture.whenStable();
      expect(bulkButton('Déverrouiller la sélection').disabled).toBe(true);
      // A second click reaching the handler anyway (a double click) starts nothing.
      await fixture.componentInstance['unlockSelection']();

      expect(confirm.ask).toHaveBeenCalledOnce();
      expect(verrous.removeMany).toHaveBeenCalledOnce();

      finish({ succes: ['V1', 'V2'], echecs: [], avertissements: [] });
      await first;
      await fixture.whenStable();
      expect(bulkButton('Déverrouiller la sélection').disabled).toBe(false);
    });

    it('stays silent when the session expired mid-batch, and lets a new batch start', async () => {
      await rendre(planning(), LOCKS);
      verrous.removeMany.mockRejectedValue(new SessionExpireeError());
      await tick(0);

      bulkButton('Déverrouiller la sélection').click();
      await fixture.whenStable();

      // The interceptor is already on its way to the login page.
      expect(notify).not.toHaveBeenCalled();
      expect(fixture.componentInstance['bulkRunning']()).toBe(false);
    });

    it('greys the bulk unlock out while a solve runs, never the deselect', async () => {
      await rendre(planning(), LOCKS);
      await tick(0);
      editingLocked.set(true);
      await fixture.whenStable();

      expect(bulkButton('Déverrouiller la sélection').disabled).toBe(true);
      expect(bulkButton('Tout désélectionner').disabled).toBe(false);
    });
  });
});

function lock(id: string, animateurId: string | null): VerrouillagePlanning {
  return {
    id,
    type: animateurId ? 'ANIMATEUR_CRENEAU' : 'JOUR',
    animateurId,
    standId: null,
    creneauId: animateurId ? 1 : null,
    jour: animateurId ? null : '2026-07-10',
    raison: null,
  };
}

/** `?animateur=a,b`: the locks standing in the way of a forced assignment, until « Tout afficher ». */
describe('VerrouillagesPage narrowed to some animateurs', () => {
  it('lists only the locks of the animateurs the URL names, and all of them once asked', async () => {
    const { fixture, verrouillages } = mount();
    verrouillages.set([lock('V1', 'A1'), lock('V2', 'A2'), lock('V3', null)]);
    const page = fixture.componentInstance;

    expect(page['rows']()).toHaveLength(3);
    page['onlyAnimateurs'].set(['A2']);
    expect(page['rows']().map((row) => row.id)).toEqual(['V2']);
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Tout afficher');

    const listTitle = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll('h2'),
    ).find((title) => title.textContent?.includes('Verrouillages ('));
    expect(listTitle?.textContent).toContain('1 sur 3');

    page['onlyAnimateurs'].set(['A9']);
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'Aucun verrouillage pour ces animateurs',
    );

    page['showAll']();
    expect(page['rows']()).toHaveLength(3);
  });

  it('names the animateurs of the narrowing, and keeps the id of one the referential lost', async () => {
    const { fixture, animateurs } = mount();
    animateurs.set([animateur('A1', 'Amélie', 'Nothomb')]);

    fixture.componentInstance['onlyAnimateurs'].set(['A1', 'A9']);
    await fixture.whenStable();

    const note = (fixture.nativeElement as HTMLElement).querySelector(
      '.calendar-meta',
    )!.textContent!;
    expect(note).toContain('Amélie Nothomb, A9');
    expect(note).not.toContain('A1');
  });
});
