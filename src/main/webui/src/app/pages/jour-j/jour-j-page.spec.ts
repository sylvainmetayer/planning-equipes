// Aujourd'hui, the event day's hub, rendered. The wording is pinned down next
// door in `jour-j-wording.spec.ts`; what is checked here is the flow the issue
// asks for and the promises it makes:
//
//   - somebody is found by a search, never in a list of 86 full buttons;
//   - marking somebody absent goes straight to the seats it freed and asks who
//     can take them, without the operator navigating anywhere;
//   - a new hole and a hole of the published plan are told apart;
//   - applying a replacement reuses the repair assistant's own write, so no
//     solve is ever started from this page;
//   - « Prévenir les N personnes » publishes to those people and nobody else.

import { NotesSiegesApi } from '../../core/api/notes-sieges-api';
import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { PostesApi } from '../../core/api/postes-api';
import { AffichageMuralApi } from '../../core/api/affichage-mural-api';
import { JourJService } from '../../core/jour-j.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { ApiError } from '../../core/api.service';
import { CODE_EDITION_INACTIVE } from '../../core/edition-inactive';
import { EditionStore } from '../../core/edition.store';
import { NotificationService } from '../../core/notification.service';
import { seedStore } from '../../core/testing/seed-store';
import type {
  AbsenceMarquee,
  EtatJourJ,
  PosteAPourvoir,
  SuggestionsReparation,
} from '../../core/models';
import { ConfirmService } from '../../shared/confirm-dialog';
import { JourJPage } from './jour-j-page';
import { SolverJobService } from '../../core/solver-job.service';

function etat(overrides: Partial<EtatJourJ> = {}): EtatJourJ {
  return {
    date: '2026-07-08',
    maintenant: '2026-07-08T13:30:00',
    creneauxDuJour: 2,
    creneauxRestants: [
      { id: 2, date: '2026-07-08', heureDebut: '14:00:00', heureFin: '18:00:00', enCours: false },
    ],
    animateursDeService: [
      {
        animateurId: 'A1',
        nomAffiche: 'Alice Referente',
        postesRestants: 1,
        absent: false,
        prochainPoste: {
          standNom: 'Stand stratégie',
          lieu: 'Mairie',
          heureDebut: '14:00:00',
          heureFin: '18:00:00',
          enCours: false,
          coequipiers: ['Bruno'],
        },
      },
    ],
    postesAPourvoir: [],
    absences: [],
    animateurs: [
      { animateurId: 'A1', nomAffiche: 'Alice Referente', telephone: '06 11 22 33 44' },
      { animateurId: 'A2', nomAffiche: 'Bruno Autonome', telephone: '06 55 66 77 88' },
    ],
    consigne: null,
    signalements: [],
    manques: [],
    jourNumero: 5,
    standsOuverts: 60,
    alertes: [],
    aPrevenir: [],
    echangesAArbitrer: 0,
    ...overrides,
  };
}

const posteLibere: PosteAPourvoir = {
  posteId: 'P2',
  standId: 'STAND-STRAT',
  standNom: 'Stand stratégie',
  creneauId: 2,
  heureDebut: '14:00:00',
  heureFin: '18:00:00',
  verrouille: false,
  nouveau: true,
  resteDuCreneau: false,
};

function marquee(): AbsenceMarquee {
  return {
    animateurId: 'A1',
    nomAffiche: 'Alice Referente',
    entrees: [
      {
        contrainteId: 'absence-jour-j-A1-2',
        creneauId: 2,
        heureDebut: '14:00:00',
        heureFin: '18:00:00',
        raison: 'Absent le 2026-07-08 (mode jour J)',
        creeParUtilisateurId: 'admin',
        creeParNom: null,
        creeLe: '2026-07-08T11:30:00Z',
        annulable: true,
      },
    ],
    postesLiberes: [posteLibere],
  };
}

function suggestions(): SuggestionsReparation {
  return {
    posteId: 'P2',
    animateurActuelId: null,
    scoreAvant: { hardScore: -1, mediumScore: 0, softScore: 0 },
    contraintesVioleesAvant: [],
    candidatsEligibles: 137,
    depuis: 0,
    candidatsEvalues: 20,
    plafond: 20,
    suggestions: [
      {
        animateurId: 'A2',
        scoreApres: { hardScore: 0, mediumScore: 0, softScore: -2 },
        delta: { hardScore: 1, mediumScore: 0, softScore: -2 },
        violationsResolues: [],
        violationsIntroduites: [],
      },
    ],
  };
}

describe('JourJPage', () => {
  let fixture: ComponentFixture<JourJPage>;
  let jourJ: {
    etat: ReturnType<typeof vi.fn>;
    marquerAbsent: ReturnType<typeof vi.fn>;
    annulerAbsence: ReturnType<typeof vi.fn>;
    suggestions: ReturnType<typeof vi.fn>;
    prevenir: ReturnType<typeof vi.fn>;
    fermetures: ReturnType<typeof vi.fn>;
    fermer: ReturnType<typeof vi.fn>;
    rouvrir: ReturnType<typeof vi.fn>;
    controlSheet: ReturnType<typeof vi.fn>;
    classerManque: ReturnType<typeof vi.fn>;
  };
  let reparations: { applyRepair: ReturnType<typeof vi.fn> };
  let notify: ReturnType<typeof vi.fn>;
  let openFiche: ReturnType<typeof vi.fn>;
  let ficheCreated = true;

  async function rendre(premierEtat: EtatJourJ, apresAbsence?: EtatJourJ): Promise<void> {
    const etats = apresAbsence
      ? [premierEtat, apresAbsence, apresAbsence, apresAbsence]
      : [premierEtat];
    let appel = 0;
    jourJ = {
      etat: vi.fn(() => Promise.resolve(etats[Math.min(appel++, etats.length - 1)])),
      marquerAbsent: vi.fn(() => Promise.resolve(marquee())),
      annulerAbsence: vi.fn(() => Promise.resolve(undefined)),
      controlSheet: vi.fn(() => Promise.resolve('')),
      classerManque: vi.fn(() => Promise.resolve(undefined)),
      suggestions: vi.fn(() => Promise.resolve(suggestions())),
      fermetures: vi.fn(() => Promise.resolve({ closures: [], freed: [] })),
      fermer: vi.fn(() =>
        Promise.resolve({
          date: '2026-07-08',
          since: '15:00',
          stands: [{ standId: 'S1', standName: 'Stand 07', seatsRemoved: 2, seatsCut: 1 }],
          freed: [
            {
              animateurId: 'A9',
              displayName: 'Dora Libre',
              telephone: '06 00 00 00 09',
              standNames: ['Stand 07'],
              replaced: null,
            },
          ],
        }),
      ),
      rouvrir: vi.fn(() => Promise.resolve(undefined)),
      prevenir: vi.fn(() =>
        Promise.resolve({
          snapshotId: 9,
          publieLe: '2026-07-08T11:35:00Z',
          envoyes: 2,
          sansEmail: [],
          echecs: [],
          differes: [],
          envoiLance: false,
        }),
      ),
    };
    reparations = { applyRepair: vi.fn(() => Promise.resolve(undefined)) };
    notify = vi.fn();
    openFiche = vi.fn(() => ({ afterClosed: () => of(ficheCreated) }));
    const standsStore = signal<{ id: string; nom: string }[]>([]);
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: JourJService, useValue: jourJ },
        { provide: PostesApi, useValue: reparations },
        {
          provide: ReferenceDataStore,
          useValue: {
            stands: standsStore,
            // Empty on arrival, as after an address or a refresh: the page has to ask for them.
            reload: vi.fn(() => {
              standsStore.set([
                { id: 'S1', nom: 'Stand 07' },
                { id: 'S2', nom: 'Stand 08' },
              ]);
              return Promise.resolve();
            }),
          },
        },
        { provide: NotesSiegesApi, useValue: { ofDay: () => Promise.resolve([]) } },
        { provide: MatDialog, useValue: { open: openFiche } },
        { provide: NotificationService, useValue: { notify } },
        { provide: SolverJobService, useValue: { editingLocked: signal(false) } },
        { provide: ConfirmService, useValue: { ask: vi.fn(() => Promise.resolve(true)) } },
        { provide: AffichageMuralApi, useValue: { list: vi.fn(() => Promise.resolve([])) } },
      ],
    });
    fixture = TestBed.createComponent(JourJPage);
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function racine(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  function text(): string {
    return racine().textContent ?? '';
  }

  function boutons(libelle: string): HTMLButtonElement[] {
    return Array.from(racine().querySelectorAll('button')).filter((each) =>
      (each.textContent ?? '').includes(libelle),
    );
  }

  function bouton(libelle: string): HTMLButtonElement {
    const trouve = boutons(libelle)[0];
    expect(trouve, `bouton « ${libelle} » absent`).toBeDefined();
    return trouve;
  }

  async function cliquer(libelle: string): Promise<void> {
    bouton(libelle).click();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  /** Types in the search field, as a thumb would. */
  async function search(texte: string): Promise<void> {
    const champ = racine().querySelector('input[type=search]') as HTMLInputElement;
    champ.value = texte;
    champ.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    fixture.detectChanges();
  }

  beforeEach(async () => {
    await rendre(etat());
  });

  // « Qui manque demain ? »: the same screen on the next journée, from the server's clock.
  it('offers tomorrow, reads it from the address, and offers the way back', async () => {
    const lien = Array.from(racine().querySelectorAll('a')).find((a) =>
      (a.textContent ?? '').includes('Demain'),
    )!;
    expect(lien.getAttribute('href')).toBe('/aujourdhui?date=2026-07-09');
    expect(jourJ.etat).toHaveBeenLastCalledWith(undefined);

    await TestBed.inject(Router).navigateByUrl('/?date=2026-07-09');
    await fixture.whenStable();
    fixture.detectChanges();
    expect(jourJ.etat).toHaveBeenLastCalledWith('2026-07-09');
    expect(text()).toContain("Revenir à aujourd'hui");
    expect(racine().querySelector('a[href="/journee?date=2026-07-08"]')).not.toBeNull();
    expect(text()).not.toContain('Demain');
  });

  it('shows nobody of today once tomorrow is asked for and cannot be read', async () => {
    await search('alice');
    expect(racine().querySelector('[data-absent-pour]')).not.toBeNull();
    jourJ.etat.mockImplementation(() => Promise.reject(new Error('Réseau perdu')));
    await TestBed.inject(Router).navigateByUrl('/?date=2026-07-09');
    await fixture.whenStable();
    fixture.detectChanges();

    expect(text()).toContain('Réseau perdu');
    expect(racine().querySelector('[data-absent-pour]')).toBeNull();
    expect(racine().querySelector('.aujourdhui-date')).toBeNull();
  });

  it('drops a reading that answers after a later one', async () => {
    let repondre: (valeur: EtatJourJ) => void = () => undefined;
    jourJ.etat.mockImplementationOnce(() => new Promise((resolve) => (repondre = resolve)));
    await TestBed.inject(Router).navigateByUrl('/?date=2026-07-09');
    jourJ.etat.mockImplementation(() => Promise.resolve({ ...etat(), date: '2026-07-10' }));
    await TestBed.inject(Router).navigateByUrl('/?date=2026-07-10');
    await fixture.whenStable();
    repondre({ ...etat(), date: '2026-07-09' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(racine().querySelector('a[href="/journee?date=2026-07-10"]')).not.toBeNull();
  });

  it('downloads the control sheet of the day shown, and reminds that it holds phone numbers', async () => {
    await TestBed.inject(Router).navigateByUrl('/?date=2026-07-09');
    await fixture.whenStable();
    fixture.detectChanges();
    const bouton = Array.from(racine().querySelectorAll('button')).find((b) =>
      (b.textContent ?? '').includes('Feuille de régie'),
    )!;
    expect(bouton.classList).toContain('write-action');
    bouton.click();
    await fixture.whenStable();
    expect(jourJ.controlSheet).toHaveBeenCalledWith('2026-07-09');
    expect(notify).toHaveBeenCalledWith(
      expect.objectContaining({ message: expect.stringContaining('détruisez-la') }),
    );
  });

  /** The work-in-progress banner is gone: the screen is the day's hub now. */
  it('states the day at a glance, with no work-in-progress banner', () => {
    expect(racine().querySelector('.work-in-progress-banner')).toBeNull();
    expect(text()).toContain('J5 · 60 stands ouverts · 1 vacation restante');
    expect(text()).toContain('13:30');
  });

  it('puts the search under the title, and leads a name to its fiche', async () => {
    const champ = racine().querySelector('input[type=search]')!;
    const compteurs = racine().querySelector('.aujourdhui-compteurs')!;
    expect(
      champ.compareDocumentPosition(compteurs) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    // A calm day: one sentence, no button saying zero.
    expect(text()).toContain('Rien à signaler : aucun absent');

    await search('alice');
    expect(racine().querySelector('a.jour-j-nom')?.getAttribute('href')).toBe('/animateurs/A1');
  });

  /** 153 people are found by a search: nobody is listed, no button is shown, before one. */
  it('lists nobody until a name is searched, then the person with their phone', async () => {
    expect(boutons('Marquer absent')).toHaveLength(0);

    await search('alice');

    expect(text()).toContain('Alice Referente');
    const tel = racine().querySelector('a[href^="tel:"]');
    expect(tel?.getAttribute('href')).toBe('tel:0611223344');
    expect(boutons('Marquer absent')).toHaveLength(1);
  });

  it('asks for a confirmation before writing an absence', async () => {
    await search('alice');
    await cliquer('Marquer absent');

    expect(jourJ.marquerAbsent).not.toHaveBeenCalled();
    expect(text()).toContain("Confirmer l'absence");
  });

  it('marks the absence and immediately looks for a replacement on each freed seat', async () => {
    await rendre(etat(), etat({ postesAPourvoir: [posteLibere] }));

    await search('alice');
    await cliquer('Marquer absent');
    await cliquer("Confirmer l'absence");

    expect(jourJ.marquerAbsent).toHaveBeenCalledWith('A1', '', undefined);
    expect(jourJ.suggestions).toHaveBeenCalledWith('P2');
    expect(text()).toContain('Stand stratégie');
  });

  it('shows where the person found is, and their teammates on demand', async () => {
    await rendre(etat());
    await search('alice');

    expect(text()).toContain('Ensuite : Stand stratégie · Mairie · 14:00 – 18:00');
    expect(racine().querySelector('.jour-j-coequipiers')!.textContent).toContain('Bruno');
    await search('bruno');
    expect(text()).toContain('Rien de prévu pour la suite de la journée');
  });

  it('says an absent person is absent, never where they are now', async () => {
    await rendre(
      etat({
        animateursDeService: [
          {
            animateurId: 'A1',
            nomAffiche: 'Alice Referente',
            postesRestants: 1,
            absent: true,
            prochainPoste: null,
          },
        ],
      }),
    );
    await search('alice');

    expect(text()).toContain('Déjà marqué absent');
    expect(text()).not.toContain('En ce moment');
    expect(text()).not.toContain('Rien de prévu');
  });

  it('marks and repairs an absence at the keyboard, the focus never thrown to the top', async () => {
    await rendre(etat(), etat({ postesAPourvoir: [posteLibere] }));
    await search('alice');
    // « / » lands in the search, the count is said, the button names the person.
    expect(racine().querySelector('input[type=search]')!.hasAttribute('data-page-filter')).toBe(
      true,
    );
    expect(text()).toContain('1 personne(s) trouvée(s)');
    expect(bouton('Marquer absent').getAttribute('aria-label')).toBe(
      'Marquer absent : Alice Referente',
    );

    await cliquer('Marquer absent');
    await vi.waitFor(() =>
      expect(document.activeElement).toBe(racine().querySelector('[data-raison]')),
    );

    await cliquer('Annuler');
    await vi.waitFor(() =>
      expect(document.activeElement).toBe(racine().querySelector('[data-absent-pour="A1"]')),
    );

    await cliquer('Marquer absent');
    await cliquer("Confirmer l'absence");
    await vi.waitFor(() =>
      expect(document.activeElement).toBe(
        racine().querySelector('[data-poste="P2"] .jour-j-cible'),
      ),
    );
  });

  /**
   * The timeslot under way: the rest of the split seat is offered as such, and
   * three taps — mark absent, confirm, assign — repair it.
   */
  it('repairs the rest of the timeslot under way in three taps', async () => {
    const reste: PosteAPourvoir = {
      ...posteLibere,
      posteId: 'P2~0920',
      heureDebut: '09:20:00',
      heureFin: '12:00:00',
      resteDuCreneau: true,
    };
    await rendre(etat(), etat({ postesAPourvoir: [reste] }));
    jourJ.marquerAbsent = vi.fn(() => Promise.resolve({ ...marquee(), postesLiberes: [reste] }));

    await search('alice');
    await cliquer('Marquer absent');
    await cliquer("Confirmer l'absence");
    expect(text()).toContain('Remplacer sur le reste du créneau');
    await cliquer('Affecter');

    expect(reparations.applyRepair).toHaveBeenCalledWith('P2~0920', 'A2');
  });

  /** « Nouveau depuis ce matin » vs « Places vides connues ». */
  it('tells a hole opened this morning from a hole of the published plan', async () => {
    const connu: PosteAPourvoir = {
      ...posteLibere,
      posteId: 'P9',
      standNom: 'Homme-jeu',
      nouveau: false,
    };
    await rendre(etat({ postesAPourvoir: [posteLibere, connu] }));

    const nouveau = racine().querySelector('#aujourdhui-nouveau')?.textContent ?? '';
    const connues = racine().querySelector('#aujourdhui-connues')?.textContent ?? '';
    expect(nouveau).toContain('Stand stratégie');
    expect(nouveau).not.toContain('Homme-jeu');
    expect(connues).toContain('Homme-jeu');
    expect(connues).toContain('Qui peut tenir ce siège ?');
    expect(racine().querySelectorAll('.aujourdhui-connu')).toHaveLength(1);
  });

  /**
   * The plafond, said out loud. A list of 20 shown bare would read as "there is
   * nobody else", which is the failure mode the issue explicitly names.
   */
  it('says the suggestion list is capped and not the whole pool', async () => {
    await rendre(etat({ postesAPourvoir: [posteLibere] }));

    await cliquer('Remplacer');

    expect(text()).toContain('20');
    expect(text()).toContain('137');
    expect(text()).toContain('pas tout le vivier');
  });

  /**
   * « Aucun remplaçant viable parmi les 20 premiers » helps nobody: the button
   * becomes « Chercher plus loin », and one click goes on, a hundred at a
   * time, until somebody is viable.
   */
  it('searches further from where the first batch stopped until somebody is viable', async () => {
    await rendre(etat({ postesAPourvoir: [posteLibere] }));
    const personne = { ...suggestions(), candidatsEligibles: 153, suggestions: [] };
    jourJ.suggestions
      .mockResolvedValueOnce(personne)
      .mockResolvedValueOnce({ ...personne, depuis: 20, candidatsEvalues: 100, plafond: 100 })
      .mockResolvedValueOnce({
        ...suggestions(),
        candidatsEligibles: 153,
        depuis: 120,
        candidatsEvalues: 33,
        plafond: 100,
      });

    await cliquer('Remplacer');
    expect(text()).toContain('Aucun remplaçant viable');
    await cliquer('Chercher plus loin');
    await fixture.whenStable();
    fixture.detectChanges();

    expect(jourJ.suggestions).toHaveBeenNthCalledWith(2, 'P2', { depuis: 20, plafond: 100 });
    expect(jourJ.suggestions).toHaveBeenNthCalledWith(3, 'P2', { depuis: 120, plafond: 100 });
    expect(text()).toContain('Bruno Autonome');
    expect(text()).toContain('Tous les candidats éligibles (153)');
    expect(boutons('Chercher plus loin')).toHaveLength(0);
  });

  it('says nobody at all can take the seat once every eligible candidate was tried', async () => {
    await rendre(etat({ postesAPourvoir: [posteLibere] }));
    const personne = { ...suggestions(), candidatsEligibles: 30, suggestions: [] };
    jourJ.suggestions
      .mockResolvedValueOnce(personne)
      .mockResolvedValueOnce({ ...personne, depuis: 20, candidatsEvalues: 10, plafond: 100 });

    await cliquer('Remplacer');
    await cliquer('Chercher plus loin');
    await fixture.whenStable();
    fixture.detectChanges();

    expect(text()).toContain('Personne parmi les 30 candidats éligibles');
    expect(text()).not.toContain('Aucun remplaçant viable parmi les candidats évalués');
    expect(racine().querySelector('a[href*="siege=P2"]')).not.toBeNull();
    expect(boutons('Chercher plus loin')).toHaveLength(0);
  });

  /** Somebody found among the first twenty, with more unseen: a quieter « Chercher plus loin » stays. */
  it('keeps a secondary « Chercher plus loin » while the list is partial', async () => {
    await rendre(etat({ postesAPourvoir: [posteLibere] }));

    await cliquer('Remplacer');

    expect(text()).toContain('Bruno Autonome');
    expect(boutons('Chercher plus loin')).toHaveLength(1);
  });

  /**
   * One tap, one seat, and the write is the repair assistant's surgical UPDATE
   * — nothing on this page ever posts to a solve endpoint. The replacement is
   * named from the roster, with the number to call them on.
   */
  it('applies a replacement through the repair assistant, starting no solve', async () => {
    await rendre(etat({ postesAPourvoir: [posteLibere] }));
    await cliquer('Remplacer');
    expect(text()).toContain('Bruno Autonome');
    expect(text()).toContain('06 55 66 77 88');

    await cliquer('Affecter');

    expect(reparations.applyRepair).toHaveBeenCalledWith('P2', 'A2');
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ variant: 'success' }));
  });

  it('adds a walk-in from a seat, then searches the candidates of that seat again', async () => {
    ficheCreated = true;
    await rendre(etat({ postesAPourvoir: [posteLibere] }));
    await cliquer('Ajouter une personne');

    expect(openFiche).toHaveBeenCalledWith(
      expect.anything(),
      expect.objectContaining({
        data: expect.objectContaining({ animateur: null, competencesOuvertes: true }),
      }),
    );
    expect(jourJ.etat).toHaveBeenCalledTimes(2);
    expect(jourJ.suggestions).toHaveBeenCalledWith('P2');
    expect(text()).toContain('Bruno Autonome');
  });

  it('loads the game categories and timeslots itself, so the walk-in form works on a direct arrival', () => {
    expect(TestBed.inject(ReferenceDataStore).reload).toHaveBeenCalledWith([
      'stands',
      'typologies',
      'creneaux',
    ]);
  });

  it('names the seat in the form and confirms the creation', async () => {
    ficheCreated = true;
    await rendre(etat({ postesAPourvoir: [posteLibere] }));
    await cliquer('Ajouter une personne');

    expect(openFiche).toHaveBeenCalledWith(
      expect.anything(),
      expect.objectContaining({
        data: expect.objectContaining({ pour: expect.stringContaining('Stand stratégie') }),
      }),
    );
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ variant: 'success' }));
  });

  it('searches nothing when the fiche form is dismissed', async () => {
    ficheCreated = false;
    await rendre(etat({ postesAPourvoir: [posteLibere] }));
    await cliquer('Ajouter une personne');

    expect(jourJ.etat).toHaveBeenCalledTimes(1);
    expect(jourJ.suggestions).not.toHaveBeenCalled();
    ficheCreated = true;
  });

  /** After a replacement: « Prévenir les N personnes », to them and nobody else. */
  it('warns the people whose schedule moved, and only them', async () => {
    await rendre(etat({ aPrevenir: ['A1', 'A2'] }));

    expect(text()).toContain('2 personnes ont un planning différent');
    await cliquer('Prévenir les 2 personnes');

    expect(jourJ.prevenir).toHaveBeenCalledWith(['A1', 'A2']);
  });

  it('says the send started, not « 0 planning(s) envoyé(s) », when the mails leave in the background', async () => {
    await rendre(etat({ aPrevenir: ['A1', 'A2'] }));
    jourJ.prevenir.mockResolvedValueOnce({
      snapshotId: 9,
      publieLe: '2026-07-08T11:35:00Z',
      envoyes: 0,
      sansEmail: [],
      echecs: [],
      differes: [],
      envoiLance: true,
    });

    await cliquer('Prévenir les 2 personnes');

    expect(notify).toHaveBeenCalledWith(
      expect.objectContaining({ title: expect.stringContaining('Envoi lancé') }),
    );
    expect(notify).not.toHaveBeenCalledWith(
      expect.objectContaining({ title: expect.stringContaining('0 planning') }),
    );
  });

  it('greys out « Prévenir » on an inactive edition, the sentence next to it', async () => {
    await rendre(etat({ aPrevenir: ['A1', 'A2'] }));
    seedStore(TestBed.inject(EditionStore), 'courant', {
      id: 'E1',
      nom: 'Année 2025',
      active: false,
      creeLe: null,
    });
    await fixture.whenStable();
    fixture.detectChanges();

    const prevenir = bouton('Prévenir les 2 personnes');
    expect(prevenir.disabled).toBe(true);
    expect(prevenir.getAttribute('aria-describedby')).toBe('prevenir-edition-inactive');
    expect(racine().querySelector('#prevenir-edition-inactive')!.textContent).toContain(
      "Cette édition n'est pas active",
    );
  });

  it('leaves an inactive-edition refusal to the interceptor: no second message', async () => {
    await rendre(etat({ aPrevenir: ['A1', 'A2'] }));
    jourJ.prevenir.mockRejectedValueOnce(
      new ApiError(409, 'conflict', 'inactive', CODE_EDITION_INACTIVE),
    );
    notify.mockClear();

    await cliquer('Prévenir les 2 personnes');

    expect(jourJ.prevenir).toHaveBeenCalled();
    expect(notify).not.toHaveBeenCalled();
  });

  it('offers no send when everybody has the last version', () => {
    expect(boutons('Prévenir')).toHaveLength(0);
    expect(text()).toContain('dernière version');
  });

  /**
   * The write is a surgical UPDATE that checks locks and nothing else, so a list
   * computed against the previous plan is enough to hand the same person two
   * seats on the same hour — an overlap this screen would never report. Every
   * other list is therefore dropped, and searched again.
   */
  it('never leaves a suggestion list that was computed before the write', async () => {
    const autrePoste = { ...posteLibere, posteId: 'P3', standNom: 'Homme-jeu' };
    await rendre(etat({ postesAPourvoir: [posteLibere, autrePoste] }));
    for (const bloc of boutons('Remplacer')) {
      bloc.click();
      await fixture.whenStable();
      fixture.detectChanges();
    }
    expect(jourJ.suggestions).toHaveBeenCalledTimes(2);

    await cliquer('Affecter');

    // The other seat's list was thrown away and asked for again — never shown
    // stale.
    expect(jourJ.suggestions).toHaveBeenCalledTimes(3);
    expect(jourJ.suggestions).toHaveBeenLastCalledWith('P3');
  });

  /** A lock is refused server-side, so the button is not offered at all. */
  it('explains a locked seat instead of offering a search that would be refused', async () => {
    await rendre(etat({ postesAPourvoir: [{ ...posteLibere, verrouille: true }] }));

    expect(text()).toContain('verrou');
    expect(boutons('Remplacer')).toHaveLength(0);
  });

  /**
   * A contradiction with an existing forced assignment, or a locked seat: the
   * server names both sides and the page shows that message whole, with no
   * timeout — it is the only place the operator will read it.
   */
  it('keeps a refusal on screen, message and all', async () => {
    jourJ.marquerAbsent = vi.fn(() =>
      Promise.reject(new Error('La contrainte FORCE-1 force A1 sur le créneau …')),
    );

    await search('alice');
    await cliquer('Marquer absent');
    await cliquer("Confirmer l'absence");

    expect(notify).toHaveBeenCalledWith(
      expect.objectContaining({
        variant: 'error',
        timeout: 0,
        message: expect.stringContaining('FORCE-1'),
      }),
    );
  });

  /**
   * An exception naming several animateurs is not this screen's to undo. Offering
   * the block button anyway meant answering "Annulation impossible" on a control
   * the screen had just proposed.
   */
  it('does not offer to undo an absence it cannot undo', async () => {
    await rendre(
      etat({
        absences: [
          {
            animateurId: 'A1',
            nomAffiche: 'Alice Referente',
            entrees: [
              {
                contrainteId: 'EXCEPTION-PARTAGEE',
                creneauId: 2,
                heureDebut: '14:00:00',
                heureFin: '18:00:00',
                raison: null,
                creeParUtilisateurId: 'admin',
                creeParNom: null,
                creeLe: '2026-07-08T11:30:00Z',
                annulable: false,
              },
            ],
          },
        ],
      }),
    );

    expect(boutons("Annuler toute l'absence")).toHaveLength(0);
    expect(text()).toContain('Ajustement partagé');
  });

  /**
   * With nothing published the server lists the day off all the same, with the
   * bare entries it writes (no author, no reason): the card must show it and
   * the whole absence must stay cancellable.
   */
  it('shows and cancels an absence recorded before any publication', async () => {
    await rendre(
      etat({
        absences: [
          {
            animateurId: 'A1',
            nomAffiche: 'Alice Referente',
            entrees: [
              {
                contrainteId: 'A1-2',
                creneauId: 2,
                heureDebut: '14:00:00',
                heureFin: '18:00:00',
                raison: null,
                creeParUtilisateurId: null,
                creeParNom: null,
                creeLe: null,
                annulable: true,
              },
            ],
          },
        ],
      }),
    );

    expect(text()).toContain('Absences du jour');
    await cliquer("Annuler toute l'absence");

    expect(jourJ.annulerAbsence).toHaveBeenCalledWith('A1', undefined, undefined);
  });

  it('offers only « Classer » on an announced late arrival, and counts it', async () => {
    await rendre(
      etat({
        signalements: [
          {
            id: 4,
            animateurId: 'A1',
            nomAffiche: 'Alice Referente',
            portee: 'POSTE',
            date: '2026-07-08',
            creneauId: 2,
            standId: 'S1',
            standNom: 'Cirque',
            heureDebut: '14:00:00',
            heureFin: '18:00:00',
            motif: null,
            delayMinutes: 30,
            signaleLe: '2026-07-08T11:30:00Z',
          },
          {
            id: 5,
            animateurId: 'A2',
            nomAffiche: 'Bruno Petit',
            portee: 'JOUR',
            date: '2026-07-08',
            creneauId: null,
            standId: null,
            standNom: null,
            heureDebut: null,
            heureFin: null,
            motif: 'TRANSPORT',
            delayMinutes: null,
            signaleLe: '2026-07-08T11:31:00Z',
          },
        ],
      }),
    );

    const lignes = Array.from(racine().querySelectorAll('.jour-j-signalement'));
    expect(lignes).toHaveLength(2);
    expect(lignes[0].textContent).toContain("Retard d'environ 30 minutes");
    expect(lignes[0].textContent).toContain('Classer');
    expect(lignes[0].textContent).not.toContain('Marquer absent et remplacer');
    expect(lignes[1].textContent).toContain('Marquer absent et remplacer');
    expect(text()).toContain('1 retard annoncé');
  });

  it('lists what a stand lead reported with « Classer » only, and files it', async () => {
    await rendre(
      etat({
        manques: [
          {
            id: 7,
            standId: 'S1',
            standNom: 'Cirque',
            debut: '2026-07-08T14:00:00',
            fin: '2026-07-08T18:00:00',
            signaleLe: '2026-07-08T14:20:00Z',
          },
        ],
      }),
    );

    const lignes = Array.from(racine().querySelectorAll('.jour-j-signalement'));
    expect(lignes).toHaveLength(1);
    expect(lignes[0].textContent).toContain("Il manque quelqu'un");
    expect(lignes[0].textContent).toContain('Cirque');
    expect(lignes[0].textContent).not.toContain('Marquer absent et remplacer');
    expect(text()).toContain('1 manque signalé par un stand');
    await cliquer('Classer');

    expect(jourJ.classerManque).toHaveBeenCalledWith(7);
  });

  it('lists the stands itself on arrival, narrowed by what is typed', async () => {
    expect(racine().querySelectorAll('mat-checkbox').length).toBe(2);
    const champ = racine().querySelector('input[name="filtre-stands"]') as HTMLInputElement;
    champ.value = '08';
    champ.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(racine().querySelectorAll('mat-checkbox').length).toBe(1);
    expect(text()).toContain('Stand 08');
  });

  // « Fermer maintenant »: a storm at 15:00 — the stands, a reason, and who is left free.
  it('closes the ticked stands from now and lists who they freed, with a phone to call', async () => {
    // Sent incomplete: the button stays live and names what is missing.
    await cliquer('Fermer maintenant');
    expect(jourJ.fermer).not.toHaveBeenCalled();
    expect(text()).toContain('À compléter');

    const case07 = racine().querySelector('mat-checkbox input') as HTMLInputElement;
    case07.click();
    const champ = racine().querySelector('input[name="raison-fermeture"]') as HTMLInputElement;
    champ.value = 'Orage';
    champ.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    fixture.detectChanges();

    // The server keeps the list: the reload that follows the closure brings it back.
    jourJ.fermetures.mockResolvedValue({
      closures: [{ standId: 'S1', standName: 'Stand 07', since: '15:00', reason: 'Orage' }],
      freed: [
        {
          animateurId: 'A9',
          displayName: 'Dora Libre',
          telephone: '06 00 00 00 09',
          standNames: ['Stand 07'],
          replaced: null,
        },
        {
          animateurId: 'A8',
          displayName: 'Eli Replace',
          telephone: null,
          standNames: ['Stand 07'],
          replaced: { standName: 'Stand 08', from: '17:30:00', to: '19:00:00' },
        },
      ],
    });
    await cliquer('Fermer maintenant');

    expect(jourJ.fermer).toHaveBeenCalledWith(['S1'], 'Orage');
    expect(text()).toContain('Libérés par la fermeture');
    expect(text()).toContain('Dora Libre');
    expect(text()).toContain('à replacer');
    expect(text()).toContain('replacé(e) : Stand 08, 17 h 30–19 h 00');
    expect(racine().querySelector('a[href="tel:0600000009"]')).not.toBeNull();
    // The notification, which outlives the session in a log, names no one.
    expect(JSON.stringify(notify.mock.calls)).not.toContain('Dora');
  });

  it('reopens a stand closed from here', async () => {
    jourJ.fermetures.mockResolvedValue({
      closures: [{ standId: 'S1', standName: 'Stand 07', since: '15:00:00', reason: 'Orage' }],
      freed: [],
    });
    await fixture.componentInstance['recharger']();
    fixture.detectChanges();
    expect(text()).toContain('Fermés pour la suite de la journée');
    expect(text()).toContain('Orage');
    expect(text()).toContain('depuis 15 h 00');
    expect(text()).not.toContain('15:00:00');

    await cliquer('Rouvrir');

    expect(jourJ.rouvrir).toHaveBeenCalledWith('S1');
  });
});
