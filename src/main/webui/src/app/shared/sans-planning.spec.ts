// With no plan, a reading of it leads to Calculer — or to Préparer while
// the edition holds nothing to calculate.

import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it } from 'vitest';
import { EditionsApi } from '../core/api/editions-api';
import { SansPlanning } from './sans-planning';

async function render(stands: number): Promise<HTMLElement> {
  TestBed.resetTestingModule();
  TestBed.configureTestingModule({
    providers: [
      provideZonelessChangeDetection(),
      provideRouter([]),
      {
        provide: EditionsApi,
        useValue: {
          etat: () => Promise.resolve({ referentiels: { stands, animateurs: 0, creneaux: 0 } }),
        },
      },
    ],
  });
  const fixture = TestBed.createComponent(SansPlanning);
  await fixture.whenStable();
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

describe('SansPlanning', () => {
  it('leads to Calculer once the edition holds something', async () => {
    const element = await render(3);
    expect(element.querySelector('a')!.getAttribute('href')).toBe('/journee?onglet=calculer');
    expect(element.textContent).toContain('Ouvrir Calculer');
  });

  it('leads to Préparer on an empty edition', async () => {
    const element = await render(0);
    expect(element.querySelector('a')!.getAttribute('href')).toBe('/stands?onglet=typologies');
    expect(element.textContent).toContain('Ouvrir Préparer');
  });
});
