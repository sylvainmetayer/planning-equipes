import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { AdminApi } from '../../core/api/admin-api';
import { ResponsableApi } from '../../core/api/responsable-api';
import { ContactResponsable, ResponsableView, StandResponsable } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { ResponsablePage } from './responsable-page';

const STAND: StandResponsable = {
  standId: 'S1',
  standNom: 'Buvette',
  emplacementNom: 'Hall A',
  nominatif: true,
  vacations: [
    {
      debut: '2026-08-01T10:00:00',
      fin: '2026-08-01T12:00:00',
      pourvus: 1,
      vides: 1,
      manqueSignale: false,
      personnes: [{ prenom: 'Ada', nom: 'Lovelace' }],
    },
  ],
};

describe('ResponsablePage', () => {
  function setup(
    stands: () => Promise<ResponsableView>,
    logout?: () => Promise<{ urlDeconnexion: string | null }>,
    contact: ContactResponsable = { telephone: null, email: null },
  ) {
    const api = fakeOf<ResponsableApi>({
      stands,
      affichette: () => Promise.resolve('ok'),
      signalerManque: vi.fn(() => Promise.resolve()),
      contact: () => Promise.resolve(contact),
    });
    const adminApi = fakeOf<AdminApi>({
      logout: logout ?? (() => Promise.resolve({ urlDeconnexion: null })),
    });
    const notifications = fakeOf<NotificationService>({ notify: vi.fn() });
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        provideFake(ResponsableApi, api),
        provideFake(AdminApi, adminApi),
        provideFake(NotificationService, notifications),
      ],
    });
    return { api, adminApi, notifications };
  }

  async function render() {
    const fixture = TestBed.createComponent(ResponsablePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  const text = (fixture: { nativeElement: HTMLElement }) => fixture.nativeElement.textContent ?? '';

  it('shows the shifts of the stand, its seats to fill and the names when they are shown', async () => {
    setup(() =>
      Promise.resolve({
        editionNom: 'Édition 2026',
        publieLe: '2026-07-01T08:00:00',
        stands: [STAND],
      }),
    );
    const fixture = await render();
    const content = text(fixture);
    expect(content).toContain('Édition 2026');
    expect(content).toContain('Buvette');
    expect(content).toContain('Hall A');
    expect(content).toContain('10:00 – 12:00');
    expect(content).toContain('1 sur 2 — 1 siège à pourvoir');
    expect(content).toContain("Aucun siège à pourvoir aujourd'hui, 1 sur l'événement");
    expect(content).toContain('Ada Lovelace');
    expect(content).toContain('Planning publié le');
  });

  it('links « Mon compte », where the second factor is set up outside the administration', async () => {
    setup(() => Promise.resolve({ stands: [STAND] }));
    const fixture = await render();
    expect(fixture.nativeElement.querySelector('a[href="/mon-compte"]')?.textContent).toContain(
      'Mon compte',
    );
  });

  it('hides the names when the stand is not nominative and says when they come', async () => {
    setup(() =>
      Promise.resolve({
        editionNom: 'Édition 2026',
        publieLe: '2026-07-01T08:00:00',
        stands: [{ ...STAND, nominatif: false, nomsAttendus: '2026-07-20T09:00:00' }],
      }),
    );
    const content = text(await render());
    expect(content).not.toContain('Ada Lovelace');
    expect(content).toContain("Les noms s'afficheront à partir du");
  });

  it('says why no name is shown when the organisation does not communicate them', async () => {
    setup(() =>
      Promise.resolve({
        publieLe: '2026-07-01T08:00:00',
        stands: [{ ...STAND, nominatif: false }],
      }),
    );
    const content = text(await render());
    expect(content).toContain("Les noms de l'équipe ne sont pas communiqués pour ce stand");
    expect(content).not.toContain("Les noms s'afficheront");
  });

  it('says nothing is published yet, and that a stand has no shift', async () => {
    setup(() =>
      Promise.resolve({ editionNom: null, publieLe: null, stands: [{ ...STAND, vacations: [] }] }),
    );
    const content = text(await render());
    expect(content).toContain('Mon stand');
    expect(content).toContain('pas encore publié');
    expect(content).toContain('Aucune vacation publiée');
  });

  it('tells a responsable with no stand that there is nothing to show', async () => {
    setup(() => Promise.resolve({ stands: [] }));
    const content = text(await render());
    expect(content).toContain('Aucun stand ne vous est confié');
    expect(content).not.toContain('Planning publié');
  });

  it('shows the error of a failed read instead of the loading message', async () => {
    setup(() => Promise.reject(new Error('Indisponible')));
    const fixture = await render();
    expect(fixture.componentInstance['erreur']()).not.toBe('');
    expect(text(fixture)).not.toContain('Chargement');
  });

  it('prints the sheet of the stand asked for', async () => {
    const { api } = setup(() => Promise.resolve({ stands: [STAND] }));
    const fixture = await render();
    await fixture.componentInstance['imprimer'](STAND);
    expect(api.affichette).toHaveBeenCalledWith('S1', undefined);
  });

  it('prints the whole event as the second choice', async () => {
    const { api } = setup(() => Promise.resolve({ stands: [STAND] }));
    const fixture = await render();
    await fixture.componentInstance['imprimer'](STAND, 'tout');
    expect(api.affichette).toHaveBeenCalledWith('S1', 'tout');
  });

  it('notifies the error when the sheet cannot be printed', async () => {
    const { api, notifications } = setup(() => Promise.resolve({ stands: [STAND] }));
    api.affichette.mockRejectedValue(new Error('PDF en échec'));
    const fixture = await render();
    await fixture.componentInstance['imprimer'](STAND);
    expect(notifications.notify).toHaveBeenCalledWith(
      expect.objectContaining({ variant: 'error' }),
    );
  });

  it('reports a missing person on a shift, by its start and nothing else, and says it was told', async () => {
    const { api } = setup(() => Promise.resolve({ stands: [STAND] }));
    const fixture = await render();
    const vacation = STAND.vacations[0];
    await fixture.componentInstance['signalerManque'](STAND, vacation);
    fixture.detectChanges();
    expect(api.signalerManque).toHaveBeenCalledWith('S1', vacation.debut);
    expect(fixture.componentInstance['signale'](STAND, vacation)).toBe(true);
  });

  it('says the organisation is told, with no button, when a report is already open after a reload', async () => {
    const opened = { ...STAND, vacations: [{ ...STAND.vacations[0], manqueSignale: true }] };
    setup(() => Promise.resolve({ stands: [opened] }));
    const fixture = await render();
    expect(fixture.componentInstance['signale'](opened, opened.vacations[0])).toBe(true);
  });

  it('notifies the error and keeps the button when the report is refused', async () => {
    const { api, notifications } = setup(() => Promise.resolve({ stands: [STAND] }));
    api.signalerManque.mockRejectedValue(new Error('refusé'));
    const fixture = await render();
    await fixture.componentInstance['signalerManque'](STAND, STAND.vacations[0]);
    expect(notifications.notify).toHaveBeenCalledWith(
      expect.objectContaining({ variant: 'error' }),
    );
    expect(fixture.componentInstance['signale'](STAND, STAND.vacations[0])).toBe(false);
  });

  describe('today first, one tab per stand', () => {
    const second = { ...STAND, standId: 'S2', standNom: 'Tombola', vacations: [] };

    it('puts today block first and folds the days already gone', async () => {
      // The phone says 2030: only the server's clock counts.
      vi.useFakeTimers({ toFake: ['Date'], now: new Date(2030, 0, 1, 3, 0) });
      setup(() =>
        Promise.resolve({
          publieLe: '2026-07-01T08:00:00',
          maintenant: '2026-08-01T11:00:00',
          stands: [STAND],
        }),
      );
      const fixture = await render();
      const root = fixture.nativeElement as HTMLElement;
      expect(root.querySelector('.responsable-aujourdhui')?.textContent).toContain('10:00 – 12:00');
      expect(root.querySelector('.responsable-en-cours')).not.toBeNull();
      expect(text(fixture)).toContain('À jour à');
      vi.useRealTimers();
    });

    it('shows tabs only from two stands, one stand at a time', async () => {
      setup(() => Promise.resolve({ stands: [STAND, second] }));
      const fixture = await render();
      const root = fixture.nativeElement as HTMLElement;
      expect(root.querySelectorAll('.responsable-onglets mat-button-toggle')).toHaveLength(2);
      expect(root.querySelectorAll('.responsable-stand')).toHaveLength(1);
      fixture.componentInstance['choisirStand']('S2');
      fixture.detectChanges();
      expect(text(fixture)).toContain('Aucune vacation publiée');
    });

    it('has no tabs for a single stand', async () => {
      setup(() => Promise.resolve({ stands: [STAND] }));
      const fixture = await render();
      expect(
        (fixture.nativeElement as HTMLElement).querySelector('.responsable-onglets'),
      ).toBeNull();
    });

    it('reads the stands again when the page comes back to the foreground', async () => {
      const { api } = setup(() => Promise.resolve({ stands: [STAND] }));
      const fixture = await render();
      const calls = api.stands.mock.calls.length;
      document.dispatchEvent(new Event('visibilitychange'));
      await fixture.whenStable();
      expect(api.stands.mock.calls.length).toBeGreaterThan(calls);
    });
  });

  describe('reaching the organisation, and what an empty screen says', () => {
    const CONTACT = { telephone: '06 12 34 56 78', email: 'orga@example.org' };
    const links = (fixture: { nativeElement: HTMLElement }) =>
      [...fixture.nativeElement.querySelectorAll('.responsable-contact a')].map((a) =>
        a.getAttribute('href'),
      );

    it('offers a phone and a mail link to touch', async () => {
      setup(
        () => Promise.resolve({ publieLe: '2026-07-01T08:00:00', stands: [STAND] }),
        undefined,
        CONTACT,
      );
      const fixture = await render();
      expect(text(fixture)).toContain('Un problème sur votre stand ?');
      expect(links(fixture)).toEqual(['tel:0612345678', 'mailto:orga@example.org']);
    });

    it('shows no contact line when the organisation gave none', async () => {
      setup(() => Promise.resolve({ publieLe: '2026-07-01T08:00:00', stands: [STAND] }));
      const fixture = await render();
      expect(text(fixture)).not.toContain('Un problème sur votre stand ?');
    });

    it('tells a responsable with no stand whom to contact', async () => {
      setup(() => Promise.resolve({ stands: [] }), undefined, CONTACT);
      const fixture = await render();
      expect(text(fixture)).toContain('Aucun stand ne vous est confié pour le moment.');
      expect(text(fixture)).toContain("Si c'est une erreur, contactez");
      expect(links(fixture)).toEqual(['tel:0612345678', 'mailto:orga@example.org']);
    });

    it('offers no sheet to print while nothing is published', async () => {
      setup(() => Promise.resolve({ publieLe: null, stands: [STAND] }));
      const fixture = await render();
      expect(text(fixture)).not.toContain('Affichette du jour à imprimer');
    });

    it('says the event is over once every shift has ended', async () => {
      setup(() =>
        Promise.resolve({
          publieLe: '2026-07-01T08:00:00',
          maintenant: '2026-09-01T09:00:00',
          stands: [STAND],
        }),
      );
      const fixture = await render();
      expect(text(fixture)).toContain("L'événement est terminé.");
    });
  });

  it('offers the way to the compliance report only to an account that is also an RH one', async () => {
    const { adminApi } = setup(() => Promise.resolve({ stands: [STAND] }));
    adminApi.session = vi.fn(() =>
      Promise.resolve({
        authentifie: true,
        nom: 'X',
        roles: ['responsable_stand', 'rh'],
        compteId: 'C',
        lectureSeule: false,
      }),
    );
    const fixture = await render();
    expect((fixture.nativeElement as HTMLElement).querySelector('a[href="/rh"]')).not.toBeNull();
  });

  describe('logging out', () => {
    it("leaves for the provider's route when it names one", async () => {
      const assign = vi.fn();
      vi.spyOn(window, 'location', 'get').mockReturnValue({ ...window.location, assign });
      setup(
        () => Promise.resolve({ stands: [] }),
        () => Promise.resolve({ urlDeconnexion: 'https://idp.example/logout' }),
      );
      const fixture = await render();
      await fixture.componentInstance['logout']();
      expect(assign).toHaveBeenCalledExactlyOnceWith('https://idp.example/logout');
      vi.restoreAllMocks();
    });

    it('leaves for /login when the provider names none', async () => {
      const assign = vi.fn();
      vi.spyOn(window, 'location', 'get').mockReturnValue({ ...window.location, assign });
      setup(() => Promise.resolve({ stands: [] }));
      const fixture = await render();
      await fixture.componentInstance['logout']();
      expect(assign).toHaveBeenCalledExactlyOnceWith('/login');
      vi.restoreAllMocks();
    });
  });
});
