// The home screen's feed as rendered: the alerts by name, the anomalies, the
// local history, one list, narrowed by the type of the address.

import { provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AnalysesApi } from '../../core/api/analyses-api';
import { ConstraintsApi } from '../../core/api/constraints-api';
import { NotificationService } from '../../core/notification.service';
import { FilAccueil, MESSAGES_OPEN_STORAGE_KEY } from './fil-accueil';

const rapport = {
  bloquants: 1,
  aVerifier: 0,
  informations: 0,
  familles: [],
  anomalies: [
    {
      famille: 'CRENEAUX' as const,
      gravite: 'BLOQUANT' as const,
      code: 'CRENEAU_HORS_OUVERTURE_STANDS',
      message: "Aucun des 2 stands n'est ouvert pendant le créneau.",
      objet: 'CRENEAU' as const,
      objetId: '7',
      date: null,
    },
  ],
};

describe('FilAccueil', () => {
  const analysesApi = { alerts: vi.fn() };
  const constraintsApi = { catalogue: vi.fn() };
  let fixture: ComponentFixture<FilAccueil>;

  beforeEach(() => {
    localStorage.clear();
    analysesApi.alerts.mockReset();
    constraintsApi.catalogue.mockResolvedValue({ contraintes: [] });
    analysesApi.alerts.mockResolvedValue([
      {
        type: 'RAPPEL_VEILLE_INJOIGNABLE',
        cle: 'A1|2026-07-11',
        declencheLe: '2026-07-10T18:00:00Z',
        libelle: 'Rappel de la veille impossible : aucune adresse e-mail sur la fiche.',
        severite: 'WARNING',
        animateurId: 'A1',
        nomAffiche: 'Camille Dupont',
      },
    ]);
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: AnalysesApi, useValue: analysesApi },
        { provide: ConstraintsApi, useValue: constraintsApi },
      ],
    });
  });

  function create(): HTMLElement {
    fixture = TestBed.createComponent(FilAccueil);
    fixture.componentRef.setInput('coherence', rapport);
    return fixture.nativeElement as HTMLElement;
  }

  /** Unfolds every family of anomalies. */
  function unfold(): void {
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    element
      .querySelectorAll<HTMLButtonElement>(
        'li[data-type="coherence"] button[aria-expanded="false"]',
      )
      .forEach((bouton) => bouton.click());
  }

  function text(): string {
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  }

  it('gathers the alerts by name, the anomalies and the local history in one list', async () => {
    localStorage.setItem(MESSAGES_OPEN_STORAGE_KEY, 'true');
    TestBed.inject(NotificationService).push('info', 'Import terminé');
    const element = create();
    await fixture.whenStable();

    await vi.waitFor(() => expect(text()).toContain('Camille Dupont'));
    expect(text()).toContain('aucune adresse e-mail');
    unfold();
    expect(text()).toContain("n'est ouvert pendant le créneau");
    expect(text()).toContain('Import terminé');
    expect(text()).toContain('Tout marquer comme lu');
    expect(element.querySelectorAll('li.notification-item')).toHaveLength(3);
    // Blocking first, then the warning, then the message.
    expect(
      Array.from(element.querySelectorAll('li.notification-item')).map((li) =>
        li.getAttribute('data-gravite'),
      ),
    ).toEqual(['blocage', 'avertissement', 'message']);
  });

  it('counts only what the list shows while the messages are folded', async () => {
    TestBed.inject(NotificationService).push('info', 'Import terminé');
    const element = create();
    await fixture.whenStable();
    await vi.waitFor(() => expect(text()).toContain('Camille Dupont'));

    expect(element.querySelector('#fil-accueil-titre')!.textContent).toContain(
      'Alertes et messages (2)',
    );
    expect(text()).toContain('Tout (2)');
    expect(text()).toContain('Messages (1)');
    expect(text()).not.toContain('Import terminé');
  });

  it('counts « Tout » the same under a type filter as on the unfiltered feed', async () => {
    TestBed.inject(NotificationService).push('alert', 'Import raté');
    await TestBed.inject(Router).navigateByUrl('/?type=coherence');
    const element = create();
    await fixture.whenStable();
    // The unread alert-severity message shows in « Tout », so it is in its count.
    await vi.waitFor(() => expect(text()).toContain('Tout (3)'));
    expect(element.querySelector('#fil-accueil-titre')!.textContent).toContain('(3)');
  });

  it('narrows to the type of the address, and counts every type in its filter', async () => {
    await TestBed.inject(Router).navigateByUrl('/?type=coherence');
    const element = create();
    await fixture.whenStable();
    await vi.waitFor(() => expect(text()).toContain('Alertes du plan (1)'));

    expect(element.querySelectorAll('li.notification-item')).toHaveLength(1);
    unfold();
    expect(text()).toContain("n'est ouvert pendant le créneau");
    expect(text()).not.toContain('Camille Dupont');
    expect(element.querySelector('a[aria-current="true"]')!.textContent).toContain(
      'Cohérence du référentiel (1)',
    );
    // A filter keeps the rest of the address and the bell's anchor.
    expect(element.querySelectorAll('nav a')[1].getAttribute('href')).toBe(
      '/?type=alertes#a-traiter',
    );
    expect(element.querySelectorAll('nav a')[0].getAttribute('href')).toBe('/#a-traiter');
    await TestBed.inject(Router).navigateByUrl('/');
  });

  it('offers no filter that holds nothing, unless the address selects it', async () => {
    await TestBed.inject(Router).navigateByUrl('/');
    const element = create();
    await fixture.whenStable();
    await vi.waitFor(() => expect(text()).toContain('Tout ('));
    const labels = () =>
      Array.from(element.querySelectorAll('nav a')).map((each) => each.textContent!.trim());
    expect(labels().every((label) => !label.endsWith('(0)') || label.startsWith('Tout'))).toBe(
      true,
    );

    await TestBed.inject(Router).navigateByUrl('/?type=blocages');
    await fixture.whenStable();
    expect(element.querySelector('a[aria-current="true"]')!.textContent).toContain(
      'Blocages du plan',
    );
    await TestBed.inject(Router).navigateByUrl('/');
  });

  it('renders no empty actions bar under another filter, and keeps the controlled list in the page', async () => {
    await TestBed.inject(Router).navigateByUrl('/?type=alertes');
    const element = create();
    await fixture.whenStable();
    await vi.waitFor(() => expect(text()).toContain('Camille Dupont'));

    expect(element.querySelector('.card-actions')).toBeNull();
    expect(element.querySelector('#fil-liste')).not.toBeNull();
    await TestBed.inject(Router).navigateByUrl('/');
  });

  it('marks a message as read from its own line', async () => {
    localStorage.setItem(MESSAGES_OPEN_STORAGE_KEY, 'true');
    const notifications = TestBed.inject(NotificationService);
    notifications.push('info', 'Import terminé');
    const element = create();
    await fixture.whenStable();
    fixture.detectChanges();

    const bouton = Array.from(element.querySelectorAll('button')).find((each) =>
      each.textContent!.includes('Marquer comme lu'),
    )!;
    bouton.click();
    expect(notifications.unreadCount()).toBe(0);
  });

  it('folds the messages by default behind a button that counts them, and remembers the choice', async () => {
    TestBed.inject(NotificationService).push('info', 'Import terminé');
    const element = create();
    await fixture.whenStable();
    await vi.waitFor(() => expect(text()).toContain('Camille Dupont'));

    expect(text()).not.toContain('Import terminé');
    expect(text()).not.toContain("Effacer l'historique");
    const bouton = element.querySelector<HTMLButtonElement>('button[aria-controls="fil-liste"]')!;
    expect(bouton.textContent).toContain('Messages (1)');
    expect(bouton.getAttribute('aria-expanded')).toBe('false');

    bouton.click();
    fixture.detectChanges();
    expect(bouton.getAttribute('aria-expanded')).toBe('true');
    expect(text()).toContain('Import terminé');
    expect(localStorage.getItem(MESSAGES_OPEN_STORAGE_KEY)).toBe('true');
    expect(element.querySelector('#fil-liste')).not.toBeNull();

    bouton.click();
    fixture.detectChanges();
    expect(text()).not.toContain('Import terminé');
    expect(localStorage.getItem(MESSAGES_OPEN_STORAGE_KEY)).toBe('false');
  });

  it('keeps an unread alert-severity message visible even when the messages are folded', async () => {
    TestBed.inject(NotificationService).push('alert', 'Résolution en échec');
    create();
    await fixture.whenStable();
    await vi.waitFor(() => expect(text()).toContain('Résolution en échec'));
  });

  it('shows the messages under their own filter whatever the fold', async () => {
    TestBed.inject(NotificationService).push('info', 'Import terminé');
    await TestBed.inject(Router).navigateByUrl('/?type=messages');
    const element = create();
    await fixture.whenStable();
    await vi.waitFor(() => expect(text()).toContain('Import terminé'));

    expect(element.querySelector('button[aria-controls="fil-liste"]')).toBeNull();
    expect(text()).toContain("Effacer l'historique");
    await TestBed.inject(Router).navigateByUrl('/');
  });

  it('lists the hard rules the last solve broke, with a link to the Problèmes tab and no person', async () => {
    constraintsApi.catalogue.mockResolvedValue({
      contraintes: [
        {
          name: 'mineurSeul',
          niveau: 'HARD',
          libelleCourt: 'Mineur seul sur un stand',
          matchCount: 2,
        },
        { name: 'ok', niveau: 'HARD', libelleCourt: 'Sans écart', matchCount: 0 },
        { name: 'souple', niveau: 'SOFT', libelleCourt: 'Préférence', matchCount: 9 },
      ],
    });
    fixture = TestBed.createComponent(FilAccueil);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    const rows = el.querySelectorAll('[data-type="blocages"]');
    expect(rows).toHaveLength(1);
    expect(rows[0].textContent).toContain('Mineur seul sur un stand');
    expect(rows[0].textContent).toContain('2 correspondance(s)');
    expect(rows[0].querySelector('a')?.getAttribute('href')).toBe('/diagnostic?onglet=problemes');
  });

  // Unfiltered, the page says « Rien n'attend de décision » once for both;
  // under a filter, the feed says it itself.
  it('leaves the empty sentence to the page, and says it under a filter', async () => {
    analysesApi.alerts.mockResolvedValue([]);
    fixture = TestBed.createComponent(FilAccueil);
    await fixture.whenStable();
    expect(text()).not.toContain('Rien à signaler.');
    expect(fixture.componentInstance.rien()).toBe(true);

    await TestBed.inject(Router).navigateByUrl('/?type=alertes');
    await fixture.whenStable();
    expect(text()).toContain('Rien à signaler.');
  });

  it('gathers the anomalies of a family on one line that says its count and its fold', async () => {
    analysesApi.alerts.mockResolvedValue([]);
    const anomalie = rapport.anomalies[0];
    fixture = TestBed.createComponent(FilAccueil);
    fixture.componentRef.setInput('coherence', {
      ...rapport,
      anomalies: [
        anomalie,
        { ...anomalie, objetId: '8', message: 'Autre créneau sans stand.' },
        {
          ...anomalie,
          famille: 'ANIMATEURS',
          objet: 'ANIMATEUR',
          objetId: 'a-1',
          message: 'Sans compétence.',
        },
      ],
    });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();

    const lignes = element.querySelectorAll('li[data-type="coherence"]');
    expect(lignes).toHaveLength(2);
    expect(lignes[0].textContent).toContain('Créneaux');
    const bouton = lignes[0].querySelector<HTMLButtonElement>('button')!;
    expect(bouton.textContent).toContain('Voir les 2 anomalie(s)');
    expect(bouton.getAttribute('aria-expanded')).toBe('false');
    expect(text()).not.toContain('Autre créneau sans stand.');
    // The family is counted by its anomalies, not as one line.
    expect(text()).toContain('Cohérence du référentiel (3)');

    bouton.click();
    fixture.detectChanges();
    expect(bouton.getAttribute('aria-expanded')).toBe('true');
    const liste = element.querySelector(`#${bouton.getAttribute('aria-controls')}`)!;
    expect(liste.querySelectorAll('li')).toHaveLength(2);
    expect(liste.textContent).toContain('Autre créneau sans stand.');
  });

  it('shows five lines, then the rest on demand', async () => {
    analysesApi.alerts.mockResolvedValue(
      Array.from({ length: 8 }, (_, index) => ({
        type: 'RAPPEL_VEILLE_INJOIGNABLE',
        cle: `A${index}`,
        declencheLe: '2026-07-10T18:00:00Z',
        libelle: `Alerte ${index}`,
        severite: 'WARNING',
        animateurId: `A${index}`,
        nomAffiche: null,
      })),
    );
    const element = create();
    await fixture.whenStable();
    await vi.waitFor(() => expect(text()).toContain('Voir les 4 autres'));
    expect(element.querySelectorAll('li.notification-item')).toHaveLength(5);

    Array.from(element.querySelectorAll<HTMLButtonElement>('button'))
      .find((bouton) => bouton.textContent!.includes('Voir les 4 autres'))!
      .click();
    expect(text()).not.toContain('autres');
    expect(element.querySelectorAll('li.notification-item')).toHaveLength(9);
  });

  it('says how the feed empties only when asked', async () => {
    const element = create();
    await fixture.whenStable();
    expect(text()).not.toContain('Du plus grave au plus récent');
    const bouton = Array.from(element.querySelectorAll<HTMLButtonElement>('button')).find((b) =>
      b.textContent!.includes('Comment ce fil se vide'),
    )!;
    expect(bouton.getAttribute('aria-expanded')).toBe('false');
    bouton.click();
    expect(text()).toContain('Du plus grave au plus récent');
    expect(bouton.getAttribute('aria-expanded')).toBe('true');
  });
});

describe('FilAccueil — a weather alert', () => {
  it('leads to the consigne it suggests, without applying anything', async () => {
    const lien = '/regles?onglet=consignes&date=2026-07-15&nouvelle=1&prereglage=P1';
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        {
          provide: ConstraintsApi,
          useValue: { catalogue: () => Promise.resolve({ contraintes: [] }) },
        },
        {
          provide: AnalysesApi,
          useValue: {
            alerts: vi.fn().mockResolvedValue([
              {
                type: 'METEO_ALERTE',
                cle: '2026-07-15|HEAT|1',
                declencheLe: '2026-07-13T04:00:00Z',
                libelle:
                  'Mer. 15/07 : 36 °C prévus à Kiosque (seuil 33 °C). Suggestion : Plan canicule.',
                severite: 'WARNING',
                animateurId: null,
                nomAffiche: null,
                lien,
              },
            ]),
          },
        },
      ],
    });
    const navigateByUrl = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(FilAccueil);
    await fixture.whenStable();

    const element = fixture.nativeElement as HTMLElement;
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelector('li a')).not.toBeNull();
    });
    const lienPreparer = element.querySelector<HTMLAnchorElement>('li a')!;
    expect(lienPreparer.textContent).toContain('Préparer la consigne');
    expect(lienPreparer.getAttribute('href')).toBe(lien);
    lienPreparer.click();
    expect(navigateByUrl).toHaveBeenCalledWith(lien);
  });
});
