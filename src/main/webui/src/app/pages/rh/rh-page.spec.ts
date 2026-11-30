import { provideZonelessChangeDetection } from '@angular/core';
import { provideRouter } from '@angular/router';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it, vi } from 'vitest';
import { AdminApi } from '../../core/api/admin-api';
import { RhApi } from '../../core/api/rh-api';
import { EditionAccessible, StatutSession } from '../../core/models';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { RhPage } from './rh-page';

describe('RhPage', () => {
  function setup(editions: EditionAccessible[], roles: string[] = ['rh']) {
    const api = fakeOf<RhApi>({
      editions: () => Promise.resolve(editions),
      rapport: () => Promise.reject(new Error('rien')),
      contacts: () => Promise.resolve([]),
    });
    const adminApi = fakeOf<AdminApi>({
      logout: vi.fn(() => Promise.resolve({ urlDeconnexion: null })),
      session: () =>
        Promise.resolve<StatutSession>({
          authentifie: true,
          nom: 'X',
          roles,
          compteId: 'C1',
          lectureSeule: false,
        }),
    });
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        provideFake(RhApi, api),
        provideFake(AdminApi, adminApi),
      ],
    });
    return { api };
  }

  async function render() {
    const fixture = TestBed.createComponent(RhPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('reads the report of the first edition its rights name', async () => {
    const { api } = setup([
      { id: 'E1', nom: 'Première', active: false },
      { id: 'E2', nom: 'Seconde', active: true },
    ]);
    await render();
    expect(api.rapport).toHaveBeenCalledWith('E2');
  });

  it('falls back on the first edition when none is active', async () => {
    const { api } = setup([
      { id: 'E1', nom: 'Première', active: false },
      { id: 'E2', nom: 'Seconde', active: false },
    ]);
    await render();
    expect(api.rapport).toHaveBeenCalledWith('E1');
  });

  it('lists the contacts even when nothing is published, and has legal links and a language button', async () => {
    const { api } = setup([{ id: 'E1', nom: 'Première', active: true }]);
    const fixture = await render();
    expect(api.contacts).toHaveBeenCalledWith('E1');
    const text = fixture.nativeElement.textContent ?? '';
    expect(text).toContain('Mentions légales');
    expect(text).toContain('Accessibilité');
    expect(fixture.nativeElement.querySelector('app-language-toggle')).not.toBeNull();
  });

  it('offers the way to « Mon stand » only to an account that is also a responsable', async () => {
    setup([{ id: 'E1', nom: 'Première', active: true }], ['rh', 'responsable_stand']);
    const withResponsable = await render();
    expect(withResponsable.nativeElement.textContent).toContain('Mon stand');
    TestBed.resetTestingModule();
    setup([{ id: 'E1', nom: 'Première', active: true }]);
    expect((await render()).nativeElement.textContent).not.toContain('Mon stand');
  });

  it('links « Mon compte », where the second factor is set up outside the administration', async () => {
    setup([{ id: 'E1', nom: 'Première', active: true }]);
    const fixture = await render();
    const link = fixture.nativeElement.querySelector('a[href="/mon-compte"]');
    expect(link?.textContent).toContain('Mon compte');
  });

  it('says so when no edition is named', async () => {
    const { api } = setup([]);
    const fixture = await render();
    expect(api.rapport).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Aucune édition à afficher');
  });
});
