// « Journal de conservation »: the lines the server answers, said in words. Created, never rendered
// in a browser, as the page specs are.

import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminApi } from '../../core/api/admin-api';
import { ConservationLineView } from '../../core/models';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { JournalConservationCard } from './journal-conservation-card';

function ligne(partial: Partial<ConservationLineView> = {}): ConservationLineView {
  return {
    id: 1,
    survenuLe: '2026-12-03T04:05:00Z',
    nature: 'EDITION_PURGEE',
    objetId: 'E3',
    nombreObjets: 1234,
    detail: '{"animateur": 150}',
    compteId: null,
    ...partial,
  };
}

describe('JournalConservationCard', () => {
  const api = fakeOf<AdminApi>({ conservationJournal: () => Promise.resolve([]) });

  beforeEach(() => {
    api.conservationJournal.mockReset();
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), provideFake(AdminApi, api)],
    });
  });

  async function create(lignes: ConservationLineView[]): Promise<HTMLElement> {
    api.conservationJournal.mockResolvedValue(lignes);
    const fixture = TestBed.createComponent(JournalConservationCard);
    fixture.detectChanges();
    await vi.waitFor(() => expect(fixture.componentInstance['chargement']()).toBe(false));
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('says each operation in words with its identifier and its count', async () => {
    const page = await create([
      ligne(),
      ligne({ id: 2, nature: 'COMPTE_PSEUDONYMISE', objetId: null, nombreObjets: 2 }),
    ]);

    const rows = Array.from(page.querySelectorAll('tbody tr'));
    expect(rows).toHaveLength(2);
    expect(rows[0].textContent).toContain('Édition purgée');
    expect(rows[0].textContent).toContain('E3');
    expect(rows[0].textContent).toContain('1234');
    expect(rows[1].textContent).toContain('Comptes pseudonymisés');
  });

  it('says so when nothing was ever purged', async () => {
    const page = await create([]);

    expect(page.querySelector('table')).toBeNull();
    expect(page.textContent).toContain('Aucune purge ni pseudonymisation enregistrée.');
  });
});
