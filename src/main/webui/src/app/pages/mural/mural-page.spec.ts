import { HttpErrorResponse } from '@angular/common/http';
import { provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AffichageMuralApi } from '../../core/api/affichage-mural-api';
import { AffichageMuralView } from '../../core/models';
import { MuralPage } from './mural-page';

const JOUR = '2026-07-08';

const VIEW: AffichageMuralView = {
  edition: 'Année 2026',
  libelle: 'TV PC sécurité',
  jour: JOUR,
  now: `${JOUR}T10:00:00`,
  nextDay: null,
  stands: [
    {
      standId: 'jeux',
      standNom: 'Jeux géants',
      emplacementId: 'nord',
      emplacementNom: 'Zone nord',
      vacations: [
        {
          start: `${JOUR}T09:00:00`,
          end: `${JOUR}T13:00:00`,
          noms: ['Camille D.'],
          emptySeats: 2,
          newEmptySeats: 1,
        },
        {
          start: `${JOUR}T14:00:00`,
          end: `${JOUR}T18:00:00`,
          noms: ['Léo M.'],
          emptySeats: 0,
          newEmptySeats: 0,
        },
      ],
    },
    {
      standId: 'bar',
      standNom: 'Buvette',
      emplacementId: 'nord',
      emplacementNom: 'Zone nord',
      vacations: [
        {
          start: `${JOUR}T15:00:00`,
          end: `${JOUR}T19:00:00`,
          noms: [],
          emptySeats: 2,
          newEmptySeats: 0,
        },
      ],
    },
  ],
  alerts: [
    {
      type: 'NEW_EMPTY_SEATS',
      standNom: 'Jeux géants',
      start: `${JOUR}T09:00:00`,
      end: `${JOUR}T13:00:00`,
      count: 1,
      nom: null,
    },
  ],
  consigne: null,
  closures: [],
  unpublishedChanges: 0,
  version: '5.1.0',
};

/** Six stands open at 10:00, for the pages to turn over. */
function ouverts(nombre: number): AffichageMuralView['stands'] {
  return Array.from({ length: nombre }, (_, index) => ({
    standId: `s${index}`,
    standNom: `Stand ${index + 1}`,
    emplacementId: null,
    emplacementNom: null,
    vacations: [
      {
        start: `${JOUR}T09:00:00`,
        end: `${JOUR}T13:00:00`,
        noms: [],
        emptySeats: 0,
        newEmptySeats: 0,
      },
    ],
  }));
}

describe('MuralPage', () => {
  let fixture: ComponentFixture<MuralPage>;
  let view: ReturnType<typeof vi.fn>;

  let preview: ReturnType<typeof vi.fn>;

  async function rendre(
    query: Record<string, string> = {},
    route: { params?: Record<string, string>; data?: Record<string, unknown> } = {},
  ): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: AffichageMuralApi, useValue: { view, preview } },
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              paramMap: convertToParamMap(route.params ?? { jeton: 'abc' }),
              queryParamMap: convertToParamMap(query),
              data: route.data ?? {},
            },
          },
        },
      ],
    });
    fixture = TestBed.createComponent(MuralPage);
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(0);
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  }

  beforeEach(() => {
    vi.useFakeTimers({
      toFake: ['setInterval', 'clearInterval', 'setTimeout', 'clearTimeout', 'performance'],
    });
    view = vi.fn(() => Promise.resolve(VIEW));
    preview = vi.fn(() => Promise.resolve(VIEW));
  });

  afterEach(() => {
    fixture?.destroy();
    vi.useRealTimers();
  });

  it('shows the shift under way, the next one, the new and the known empty seats', async () => {
    await rendre();

    expect(view).toHaveBeenCalledWith('abc');
    expect(text()).toContain('Zone nord');
    expect(text()).toContain('09:00–13:00');
    expect(text()).toContain('Camille D.');
    const racine = fixture.nativeElement as HTMLElement;
    // One seat opened this morning, in red; one the published plan already had, faded.
    expect(racine.querySelectorAll('.mural-tuile .mural-place-libre')).toHaveLength(1);
    expect(racine.querySelectorAll('.mural-tuile .mural-place-connue')).toHaveLength(1);
    // Told apart in words, not by colour alone: a television across a room.
    expect(racine.querySelector('.mural-tuile .mural-place-libre')?.textContent).toContain(
      'Nouveau siège libre',
    );
    expect(racine.querySelector('.mural-tuile .mural-place-connue')?.textContent?.trim()).toBe(
      'Place libre',
    );
    expect(text()).toContain('Ensuite 14:00–18:00');
    expect(text()).toContain('Jeux géants : 1 × siège libre depuis ce matin 09:00–13:00');
  });

  /** Read from six metres: the summary by the clock, the stand short of people framed and titled. */
  it('says at a glance whether every seat is held, and which tile is short', async () => {
    await rendre();

    const racine = fixture.nativeElement as HTMLElement;
    expect(racine.querySelector('.mural-synthese')?.textContent).toContain(
      '1 en poste · 2 sièges libres',
    );
    const tuile = racine.querySelector('.mural-tuile');
    expect(tuile?.classList).toContain('mural-tuile-manque');
    expect(tuile?.querySelector('.mural-tuile-libres')?.textContent).toBe('2 sièges libres');

    fixture.destroy();
    TestBed.resetTestingModule();
    view.mockResolvedValue({ ...VIEW, stands: ouverts(2), alerts: [] });
    await rendre();
    expect(text()).toContain('Tout est pourvu');
    expect((fixture.nativeElement as HTMLElement).querySelector('.mural-tuile-manque')).toBeNull();
  });

  /** A closed stand is one line, not a tile of its own in the rotation. */
  it('keeps the closed stands out of the tiles, on one line', async () => {
    await rendre();

    const tuiles = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll('.mural-tuile h3'),
    );
    expect(tuiles.map((titre) => titre.textContent)).toEqual(['Jeux géants']);
    expect(text()).toContain("1 stand fermé jusqu'à 15:00 : Buvette");
  });

  /** « Peut différer » only when something differs, and with how many people. */
  it('says the screen may differ from what was sent only when it does', async () => {
    await rendre();
    expect(text()).not.toContain('Peut différer');

    fixture.destroy();
    TestBed.resetTestingModule();
    view.mockResolvedValue({ ...VIEW, unpublishedChanges: 3 });
    await rendre();
    expect(text()).toContain('Peut différer du planning envoyé : 3 personnes');
  });

  /** Before any measure, jsdom's 1024 × 768 holds four tiles: six open stands take two pages. */
  it('turns the pages every fifteen seconds, saying which one is on screen', async () => {
    view.mockResolvedValue({ ...VIEW, stands: ouverts(6), alerts: [] });
    await rendre();
    expect(text()).toContain('Page 1/2');
    expect(text()).not.toContain('Stand 5');

    await vi.advanceTimersByTimeAsync(15_000);
    fixture.detectChanges();

    expect(text()).toContain('Page 2/2');
    expect(text()).toContain('Stand 5');
  });

  it('keeps the last state when a read fails, and says it is offline', async () => {
    await rendre();
    view.mockRejectedValue(new HttpErrorResponse({ status: 0 }));

    await vi.advanceTimersByTimeAsync(60_000);
    fixture.detectChanges();

    expect(text()).toContain('Camille D.');
    expect(text()).toContain('Hors ligne depuis');
  });

  /** At 8:00 nothing is open: the 10:00 team, its empty seats with it. */
  it('shows the next shift before the opening, titled with its hour', async () => {
    view.mockResolvedValue({ ...VIEW, now: `${JOUR}T08:00:00` });
    await rendre();

    expect(text()).toContain('À 09:00');
    expect(text()).toContain('Camille D.');
    expect(text()).toContain('1 à venir · 2 sièges libres');
    expect(text()).toContain("1 stand fermé jusqu'à 15:00 : Buvette");
    expect(text()).not.toContain('Ensuite 09:00');
  });

  it('says the day is over after its last shift, and when the next one is', async () => {
    view.mockResolvedValue({ ...VIEW, now: `${JOUR}T20:00:00`, nextDay: '2026-07-09' });
    await rendre();

    expect(text()).toContain('Journée terminée — demain');
    expect((fixture.nativeElement as HTMLElement).querySelector('.mural-tuile')).toBeNull();
  });

  it('says « Lien non reconnu » when the very first read is refused', async () => {
    view.mockRejectedValue(new HttpErrorResponse({ status: 404 }));
    await rendre();

    expect(text()).toContain('Lien non reconnu');
    expect(text()).not.toContain('Serveur injoignable');
  });

  /** Three minutes without a read: greyed, and the hour of the data in a band. */
  it('never lets data older than three minutes pass for fresh', async () => {
    await rendre();
    expect(text()).toContain('Mis à jour à 10:00');
    view.mockRejectedValue(new HttpErrorResponse({ status: 0 }));

    await vi.advanceTimersByTimeAsync(2 * 60_000);
    fixture.detectChanges();
    expect(text()).not.toContain('Données de');

    await vi.advanceTimersByTimeAsync(60_000 + 1000);
    fixture.detectChanges();
    const racine = fixture.nativeElement as HTMLElement;
    expect(racine.querySelector('.mural-ecran')?.classList).toContain('mural-perime');
    expect(text()).toContain('Données de 10:00 — serveur injoignable');
    expect(text()).not.toContain('Mis à jour');
  });

  it('reloads itself when the application answers with another version', async () => {
    await rendre();
    const recharger = vi.fn();
    fixture.componentInstance.recharger = recharger;

    await vi.advanceTimersByTimeAsync(60_000);
    expect(recharger).not.toHaveBeenCalled();

    view.mockResolvedValue({ ...VIEW, version: '5.2.0' });
    await vi.advanceTimersByTimeAsync(60_000);
    expect(recharger).toHaveBeenCalledOnce();
  });

  it('concludes the link is dead only after three 404s in a row, then asks every five minutes', async () => {
    await rendre();
    view.mockRejectedValue(new HttpErrorResponse({ status: 404 }));

    await vi.advanceTimersByTimeAsync(60_000);
    fixture.detectChanges();
    // One 404 may be a restart or a proxy hiccup: the last state stays.
    expect(text()).toContain('Jeux géants : 1 × siège libre');
    expect(text()).not.toContain('Lien inconnu, révoqué, ou édition terminée');

    await vi.advanceTimersByTimeAsync(120_000);
    fixture.detectChanges();
    expect(text()).toContain('Lien inconnu, révoqué, ou édition terminée');
    expect(view).toHaveBeenCalledTimes(4);

    await vi.advanceTimersByTimeAsync(240_000);
    expect(view).toHaveBeenCalledTimes(4);
    view.mockResolvedValue(VIEW);
    await vi.advanceTimersByTimeAsync(60_000);
    fixture.detectChanges();
    expect(view).toHaveBeenCalledTimes(5);
    expect(text()).toContain('Jeux géants : 1 × siège libre');
  });

  it('gives up on a read that hangs, and says the screen is offline', async () => {
    await rendre();
    view.mockImplementation(() => new Promise(() => undefined));

    await vi.advanceTimersByTimeAsync(60_000 + 20_000);
    fixture.detectChanges();

    expect(text()).toContain('Jeux géants : 1 × siège libre');
    expect(text()).toContain('Hors ligne depuis');
  });

  it('drops an answer that comes back after its read was given up', async () => {
    await rendre();
    let lateAnswer: (value: AffichageMuralView) => void = () => undefined;
    view.mockImplementationOnce(
      () => new Promise<AffichageMuralView>((resolve) => (lateAnswer = resolve)),
    );
    view.mockResolvedValueOnce({ ...VIEW, libelle: 'Récente' });

    await vi.advanceTimersByTimeAsync(60_000 + 25_000);
    lateAnswer({ ...VIEW, libelle: 'Ancienne' });
    await vi.advanceTimersByTimeAsync(0);
    fixture.detectChanges();
    expect(text()).not.toContain('Ancienne');
    expect(text()).toContain('Hors ligne depuis');

    await vi.advanceTimersByTimeAsync(35_000);
    fixture.detectChanges();
    expect(text()).toContain('Récente');
    expect(text()).not.toContain('Hors ligne depuis');
  });

  it('writes « minuit » for a consigne running until midnight', async () => {
    view.mockResolvedValue({
      ...VIEW,
      consigne: { closedFrom: '20:00:00', closedUntil: null, motif: 'Arrêté' },
    });
    await rendre();

    expect(text()).toContain('tous les stands fermés 20:00–minuit');
  });

  it('shows both shifts under way when they overlap on one stand', async () => {
    view.mockResolvedValue({
      ...VIEW,
      now: `${JOUR}T13:00:00`,
      stands: [
        {
          ...VIEW.stands[0],
          vacations: [
            {
              start: `${JOUR}T10:00:00`,
              end: `${JOUR}T14:00:00`,
              noms: ['Camille D.'],
              emptySeats: 0,
              newEmptySeats: 0,
            },
            {
              start: `${JOUR}T12:00:00`,
              end: `${JOUR}T16:00:00`,
              noms: ['Léo M.'],
              emptySeats: 1,
              newEmptySeats: 1,
            },
          ],
        },
      ],
    });
    await rendre();

    expect(text()).toContain('10:00–14:00');
    expect(text()).toContain('Camille D.');
    expect(text()).toContain('12:00–16:00');
    expect(text()).toContain('Léo M.');
    expect(text()).toContain('Nouveau siège libre');
  });

  it('is dark unless the address asks for light', async () => {
    await rendre();
    expect((fixture.nativeElement as HTMLElement).querySelector('.mural-clair')).toBeNull();

    fixture.destroy();
    TestBed.resetTestingModule();
    await rendre({ clair: '1' });
    expect(
      (fixture.nativeElement as HTMLElement).querySelector('.mural-ecran.mural-clair'),
    ).not.toBeNull();
  });

  it('lays out the day for print as a table of stands × shifts, with neither clock nor band', async () => {
    await rendre({ impression: '1' });

    const entetes = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll('.mural-tableau thead th'),
    ).map((cellule) => cellule.textContent?.trim());
    expect(entetes).toEqual(['Stand', '09:00–13:00', '14:00–18:00', '15:00–19:00']);

    expect(text()).toContain('09:00–13:00');
    expect(text()).toContain('14:00–18:00');
    expect(text()).toContain('15:00–19:00');
    expect((fixture.nativeElement as HTMLElement).querySelector('.mural-horloge')).toBeNull();
    expect((fixture.nativeElement as HTMLElement).querySelector('.mural-bandeau')).toBeNull();
  });

  // #712: « Imprimer cette journée » of the Planning page — the same print
  // layout, read under the admin session for the day asked, no token at all.
  it("prints the admin's day through the session, never through a token", async () => {
    await rendre({}, { params: { date: '2026-07-08' }, data: { apercu: true } });

    expect(preview).toHaveBeenCalledWith('2026-07-08');
    expect(view).not.toHaveBeenCalled();
    expect(text()).toContain('09:00–13:00');
    expect((fixture.nativeElement as HTMLElement).querySelector('.mural-horloge')).toBeNull();
  });
});
