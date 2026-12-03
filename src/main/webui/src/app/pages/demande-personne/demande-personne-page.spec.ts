// « Demande d'une personne »: what the page asks the server, in which order, and what it refuses to
// do before it has been told who asks. Created, never rendered in a browser, as the page specs are.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { DemandePersonneApi } from '../../core/api/demande-personne-api';
import { PersonCandidate, PersonOutcome, PersonPreview } from '../../core/models';
import { SessionStore } from '../../core/session.store';
import { Fake, fakeOf, provideFake } from '../../core/testing/fake';
import { ConfirmService } from '../../shared/confirm-dialog';
import { DemandePersonnePage } from './demande-personne-page';

function candidat(editionId: string, partial: Partial<PersonCandidate> = {}): PersonCandidate {
  return {
    editionId,
    editionNom: `Année ${editionId}`,
    animateurId: 'A1',
    prenom: 'Nina',
    nom: 'Blanc',
    email: 'nina@example.org',
    dateNaissance: '2010-05-01',
    ...partial,
  };
}

const APERCU: PersonPreview = {
  fiches: [
    {
      editionId: 'E1',
      editionNom: 'Année E1',
      animateurId: 'A1',
      prenom: 'Nina',
      nom: 'Blanc',
      lines: [
        { table: 'poste_affectation', lignes: 3, anonymisation: 'KEPT', suppression: 'EMPTIED' },
        { table: 'animateur_contact', lignes: 1, anonymisation: 'REMOVED', suppression: 'REMOVED' },
      ],
    },
  ],
  copies: [{ editionId: 'E1', id: 7, origine: 'RESET', creeLe: '2026-06-01T10:00:00Z' }],
  dumpsConserves: 7,
  notes: [
    { code: 'BIRTH_DATE_KEPT', portee: 'ANONYMISATION' },
    { code: 'SEATS_EMPTIED_LOCKS_LIFTED', portee: 'SUPPRESSION' },
    { code: 'NIGHTLY_DUMPS', portee: 'TOUTES' },
  ],
};

const ISSUE: PersonOutcome = {
  editions: [
    { editionId: 'E1', objets: { poste_affectation: 3, animateur: 1 }, etat: 'DONE', refus: null },
  ],
  copiesSupprimees: 1,
};

describe('DemandePersonnePage', () => {
  let api: Fake<DemandePersonneApi>;
  let confirm: Fake<ConfirmService>;

  beforeEach(() => {
    api = fakeOf<DemandePersonneApi>({
      candidates: () => Promise.resolve([candidat('E1'), candidat('E2')]),
      preview: () => Promise.resolve(APERCU),
      exportPdf: () => Promise.resolve('donnees-personnelles.pdf téléchargé'),
      anonymise: () => Promise.resolve(ISSUE),
      erase: () => Promise.resolve(ISSUE),
    });
    confirm = fakeOf<ConfirmService>({ ask: () => Promise.resolve(true) });
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideFake(DemandePersonneApi, api),
        provideFake(ConfirmService, confirm),
        provideFake(
          SessionStore,
          fakeOf<SessionStore>({
            known: signal(true).asReadonly(),
            isAdmin: signal(true).asReadonly(),
          }),
        ),
      ],
    });
  });

  it('proposes the fiches of every edition and keeps those the administrator confirms', async () => {
    const page = TestBed.createComponent(DemandePersonnePage).componentInstance;

    page['query'].set('blanc');
    await page['search']();
    expect(api.candidates).toHaveBeenCalledWith('blanc');
    expect(page['candidats']()).toHaveLength(2);
    // Nothing is decided by the search: no fiche is confirmed until it is ticked.
    expect(page['confirmees']()).toEqual([]);

    page['basculer'](page['candidats']()[0]);
    page['basculer'](page['candidats']()[1]);
    page['basculer'](page['candidats']()[1]);
    expect(page['confirmees']().map((fiche) => fiche.editionId)).toEqual(['E1']);
  });

  it('asks the preview for the confirmed fiches only, and refuses to decide before it was seen', async () => {
    const page = TestBed.createComponent(DemandePersonnePage).componentInstance;
    page['query'].set('blanc');
    await page['search']();
    page['basculer'](page['candidats']()[0]);
    page['demandeur'].set('REPRESENTANT_LEGAL');
    page['verification'].set('PIECE_IDENTITE');

    // Who asked is known, the preview not yet: an export may go, an outcome may not.
    expect(page['peutAgir']()).toBe(true);
    expect(page['peutDecider']()).toBe(false);

    await page['voirApercu']();
    expect(api.preview).toHaveBeenCalledWith([{ editionId: 'E1', animateurId: 'A1' }]);
    expect(page['peutDecider']()).toBe(true);

    // Changing the set of fiches throws the preview away: it described another request.
    page['basculer'](page['candidats']()[1]);
    expect(page['peutDecider']()).toBe(false);
  });

  it('does nothing until who asks and how the identity was checked are both chosen', async () => {
    const page = TestBed.createComponent(DemandePersonnePage).componentInstance;
    page['query'].set('blanc');
    await page['search']();
    page['basculer'](page['candidats']()[0]);
    page['demandeur'].set('PERSONNE');

    expect(page['peutAgir']()).toBe(false);
    page['verification'].set('COURRIEL_DEPUIS_ADRESSE_CONNUE');
    expect(page['peutAgir']()).toBe(true);
  });

  it('exports, anonymises and deletes with the identity check, the last two after a confirmation', async () => {
    const page = TestBed.createComponent(DemandePersonnePage).componentInstance;
    page['query'].set('blanc');
    await page['search']();
    page['basculer'](page['candidats']()[0]);
    page['demandeur'].set('PERSONNE');
    page['verification'].set('PIECE_IDENTITE');
    const attendue = {
      fiches: [{ editionId: 'E1', animateurId: 'A1' }],
      demandeur: 'PERSONNE',
      verification: 'PIECE_IDENTITE',
    };

    await page['exporter']();
    expect(api.exportPdf).toHaveBeenCalledWith(attendue);
    expect(confirm.ask).not.toHaveBeenCalled();

    await page['voirApercu']();
    await page['anonymiser']();
    expect(confirm.ask).toHaveBeenCalledTimes(1);
    expect(api.anonymise).toHaveBeenCalledWith(attendue);
    // The outcome says what it did, in counts: the preview is spent.
    expect(page['peutDecider']()).toBe(false);

    await page['voirApercu']();
    await page['erase']();
    expect(confirm.ask).toHaveBeenCalledTimes(2);
    expect(api.erase).toHaveBeenCalledWith(attendue);
    // The erased fiche is no longer a candidate nor a confirmed one.
    expect(page['confirmees']()).toEqual([]);
  });

  it('leaves everything as it was when the confirmation is declined', async () => {
    confirm.ask.mockResolvedValue(false);
    const page = TestBed.createComponent(DemandePersonnePage).componentInstance;
    page['query'].set('blanc');
    await page['search']();
    page['basculer'](page['candidats']()[0]);
    page['demandeur'].set('PERSONNE');
    page['verification'].set('PIECE_IDENTITE');
    await page['voirApercu']();

    await page['erase']();

    expect(api.erase).not.toHaveBeenCalled();
    expect(page['confirmees']()).toHaveLength(1);
  });

  it('drops a preview that comes back for a set the administrator has changed since', async () => {
    let resolve: (vue: PersonPreview) => void = () => undefined;
    api.preview.mockReturnValue(new Promise<PersonPreview>((done) => (resolve = done)));
    const page = TestBed.createComponent(DemandePersonnePage).componentInstance;
    page['query'].set('blanc');
    await page['search']();
    page['basculer'](page['candidats']()[0]);
    page['basculer'](page['candidats']()[1]);

    const pending = page['voirApercu']();
    page['basculer'](page['candidats']()[1]);
    resolve(APERCU);
    await pending;

    expect(page['apercu']()).toBeNull();
    expect(page['apercuMatches']()).toBe(false);
  });

  it('keeps the confirmed set and says which edition failed, so that a retry can finish', async () => {
    api.erase.mockResolvedValue({
      editions: [
        { editionId: 'E1', objets: {}, etat: 'DONE', refus: null },
        { editionId: 'E2', objets: {}, etat: 'FAILED', refus: 'Échec technique.' },
      ],
      copiesSupprimees: 0,
    });
    const page = TestBed.createComponent(DemandePersonnePage).componentInstance;
    page['query'].set('blanc');
    await page['search']();
    page['basculer'](page['candidats']()[0]);
    page['basculer'](page['candidats']()[1]);
    page['demandeur'].set('PERSONNE');
    page['verification'].set('PIECE_IDENTITE');
    await page['voirApercu']();
    api.preview.mockResolvedValue(APERCU);

    await page['erase']();

    expect(page['erreur']()).toContain('E2');
    expect(page['confirmees']()).toHaveLength(2);
  });

  async function confirmedPage(): Promise<DemandePersonnePage> {
    const page = TestBed.createComponent(DemandePersonnePage).componentInstance;
    page['query'].set('blanc');
    await page['search']();
    page['basculer'](page['candidats']()[0]);
    page['demandeur'].set('PERSONNE');
    page['verification'].set('PIECE_IDENTITE');
    return page;
  }

  it('shows the refusal of a too broad search and offers no fiche to confirm', async () => {
    api.candidates.mockRejectedValue(new Error('affinez la recherche'));
    const page = TestBed.createComponent(DemandePersonnePage).componentInstance;
    page['query'].set('ni');

    await page['search']();

    expect(page['erreurRecherche']()).toContain('affinez');
    expect(page['candidats']()).toEqual([]);
  });

  it('reports each edition of an anonymisation and keeps the set when one failed', async () => {
    api.anonymise.mockResolvedValue({
      editions: [
        { editionId: 'E1', objets: { animateur: 1 }, etat: 'DONE', refus: null },
        { editionId: 'E2', objets: {}, etat: 'ALREADY_DONE', refus: null },
        { editionId: 'E3', objets: {}, etat: 'FAILED', refus: 'Un calcul tient cette édition.' },
      ],
      copiesSupprimees: 2,
    });
    const page = await confirmedPage();
    page['basculer'](page['candidats']()[1]);
    await page['voirApercu']();

    await page['anonymiser']();

    expect(confirm.ask).toHaveBeenCalledTimes(1);
    expect(page['succes']()).toContain('1 lignes');
    expect(page['erreur']()).toContain('E3');
    expect(page['erreur']()).toContain('Un calcul tient cette édition.');
    // Nothing is forgotten: a retry finishes what failed.
    expect(page['confirmees']()).toHaveLength(2);
  });

  it('shows the error of a refused export and of a refused preview', async () => {
    const page = await confirmedPage();
    api.exportPdf.mockRejectedValue(new Error('Indiquez qui fait la demande'));

    await page['exporter']();

    expect(page['erreur']()).toContain('Indiquez');
    api.preview.mockRejectedValue(new Error('Fiche introuvable'));
    await page['voirApercu']();
    expect(page['erreur']()).toContain('Fiche');
  });

  it('says every sentence of the preview in words and no outcome without one', () => {
    const page = TestBed.createComponent(DemandePersonnePage).componentInstance;
    const texts = [
      'BIRTH_DATE_KEPT',
      'SEATS_EMPTIED_LOCKS_LIFTED',
      'PRE_WIPE_COPIES_DELETED',
      'NIGHTLY_DUMPS',
      'DOWNLOADED_PAPERS',
      'FREE_TEXT_NOT_ATTRIBUTABLE',
    ].map((code) => page['noteText']({ code, portee: 'TOUTES' }, APERCU));

    expect(new Set(texts).size).toBe(6);
    expect(texts[3]).toContain('7');
    expect(page['noteText']({ code: 'INCONNU', portee: 'TOUTES' }, APERCU)).toBe('INCONNU');
    expect(page['notesFor'](APERCU, 'SUPPRESSION')).toHaveLength(1);
    expect(
      (['KEPT', 'REDACTED', 'REMOVED', 'EMPTIED'] as const).map((fate) =>
        page['libelleSort'](fate),
      ),
    ).toEqual([
      'Conservée',
      'Vidée de ce qui identifie',
      'Supprimée',
      'La personne en est retirée',
    ]);
    expect(page['libelleVerification']('AUTRE_JUSTIFICATIF')).toBe('Autre justificatif');
    expect(page['libelleVerification']('COURRIEL_DEPUIS_ADRESSE_CONNUE')).toContain('adresse');
    expect(page['libelleVerification']('CONNU_DE_L_ORGANISATION')).toContain('connue');
    expect(page['libelleTable']('poste_affectation')).toContain('Places');
    expect(page['libelleTable']('table_inconnue')).toBe('table_inconnue');
  });

  it('says it is for administrators when the session is not one', () => {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideFake(DemandePersonneApi, api),
        provideFake(ConfirmService, confirm),
        provideFake(
          SessionStore,
          fakeOf<SessionStore>({
            known: signal(true).asReadonly(),
            isAdmin: signal(false).asReadonly(),
          }),
        ),
      ],
    });
    const fixture = TestBed.createComponent(DemandePersonnePage);
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'Cet écran est réservé aux administrateurs.',
    );
    expect(vi.isMockFunction(api.candidates)).toBe(true);
    expect(api.candidates).not.toHaveBeenCalled();
  });
});
