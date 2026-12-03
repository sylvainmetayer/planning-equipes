// « Prêt pour l'événement »: the lines the server answers, said in words, a guide link only where a
// check is not in order. Created, never rendered, as the page specs are.

import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminApi } from '../../core/api/admin-api';
import { ReadinessLine } from '../../core/models';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { InstanceSanteCard } from './instance-sante-card';

function ligne(partial: Partial<ReadinessLine> = {}): ReadinessLine {
  return {
    code: 'MAIL_ADMIN',
    libelle: "L'adresse d'administration (MAIL_ADMIN) est renseignée",
    etat: 'OK',
    guide: 'sauvegarde-et-restauration.md',
    compte: null,
    detail: null,
    ...partial,
  };
}

describe('InstanceSanteCard', () => {
  const api = fakeOf<AdminApi>({ instanceReadiness: () => Promise.resolve([]) });

  beforeEach(() => {
    api.instanceReadiness.mockReset();
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), provideFake(AdminApi, api)],
    });
  });

  async function create(lignes: ReadinessLine[]): Promise<HTMLElement> {
    api.instanceReadiness.mockResolvedValue(lignes);
    const fixture = TestBed.createComponent(InstanceSanteCard);
    fixture.detectChanges();
    await vi.waitFor(() => expect(fixture.componentInstance['chargement']()).toBe(false));
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('says each check in words, and links the guide of the ones to check only', async () => {
    const page = await create([
      ligne(),
      ligne({ code: 'BACKUP_RECENT', etat: 'ATTENTION', guide: 'sauvegarde-et-restauration.md' }),
      ligne({ code: 'WEBHOOKS', etat: 'NOT_APPLICABLE', guide: 'appels-sortants.md' }),
    ]);

    const lignes = Array.from(page.querySelectorAll('li'));
    expect(lignes).toHaveLength(3);
    expect(lignes[0].textContent).toContain('En ordre');
    expect(lignes[1].textContent).toContain('À vérifier');
    expect(lignes[2].textContent).toContain('Sans objet');
    expect(page.querySelectorAll('li a')).toHaveLength(1);
    expect(lignes[1].querySelector('a')?.getAttribute('href')).toBe(
      'https://planning.sylvain.dev/docs/installer/sauvegarde-et-restauration/',
    );
  });

  it('counts the minors without an emergency contact beside the state', async () => {
    const page = await create([
      ligne({ code: 'MINORS_EMERGENCY_CONTACT', etat: 'ATTENTION', guide: 'rgpd.md', compte: 3 }),
    ]);

    expect(page.querySelector('li')?.textContent).toContain("Chaque mineur a un contact d'urgence");
    expect(page.querySelector('li')?.textContent).toContain("3 mineurs sans contact d'urgence");
  });

  it('says which edition is announced for purge and the day, beside the state', async () => {
    const page = await create([
      ligne({
        code: 'PURGE_ANNOUNCED',
        etat: 'ATTENTION',
        guide: 'conservation-des-donnees.md',
        compte: 1,
        detail: 'Année 2023 : 2027-01-12',
      }),
    ]);

    expect(page.querySelector('li')?.textContent).toContain(
      "Aucune purge d'édition n'est annoncée",
    );
    expect(page.querySelector('li')?.textContent).toContain('Année 2023 : 2027-01-12');
    expect(page.querySelector('li a')?.getAttribute('href')).toBe(
      'https://planning.sylvain.dev/docs/installer/conservation-des-donnees/',
    );
  });

  it('counts the missing authorisations of the minors under 16 beside the state', async () => {
    const page = await create([
      ligne({ code: 'MINORS_AUTHORISATIONS', etat: 'ATTENTION', guide: 'rgpd.md', compte: 2 }),
    ]);

    expect(page.querySelector('li')?.textContent).toContain(
      'Aucune autorisation de mineur de moins de 16 ans ne manque',
    );
    expect(page.querySelector('li')?.textContent).toContain('2 autorisations manquantes');
  });

  it('shows the error and no line when the server refuses', async () => {
    api.instanceReadiness.mockRejectedValue(new Error('refus'));
    const fixture = TestBed.createComponent(InstanceSanteCard);
    fixture.detectChanges();
    await vi.waitFor(() => expect(fixture.componentInstance['chargement']()).toBe(false));

    expect(fixture.componentInstance['lignes']()).toEqual([]);
    expect(fixture.componentInstance['erreur']()).not.toBe('');
  });
});
