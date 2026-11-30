import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it, vi } from 'vitest';
import { ResponsableApi } from '../../core/api/responsable-api';
import { AvisResponsable } from '../../core/models';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { AvisResponsablesCard } from './avis-responsables-card';

const LIGNE: AvisResponsable = {
  habilitationId: 'H1',
  compteLibelle: 'Rita',
  standId: 'S1',
  standNom: 'Buvette',
  resume: false,
  alerte: false,
  modifieLe: null,
};

describe('AvisResponsablesCard', () => {
  it('lists the stands of the rights and saves one switch at once, the other kept', async () => {
    const saveAvis = vi.fn((d) => Promise.resolve({ ...LIGNE, ...d }));
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideFake(
          ResponsableApi,
          fakeOf<ResponsableApi>({ avis: () => Promise.resolve([LIGNE]), saveAvis }),
        ),
      ],
    });
    const fixture = TestBed.createComponent(AvisResponsablesCard);
    await fixture.whenStable();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Rita — Buvette');
    await fixture.componentInstance['save'](LIGNE, { resume: true });

    expect(saveAvis).toHaveBeenCalledWith({
      habilitationId: 'H1',
      standId: 'S1',
      resume: true,
      alerte: false,
      modifieLe: null,
    });
  });
});
