// The Planning page's day selector, for what its arrows do with the focus:
// the one pressed is disabled at either end of the event, and the focus must
// not fall to the top of the page with it.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it, vi } from 'vitest';
import { ConsignesStore } from '../../core/consignes.store';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { ValidationsStore } from '../../core/validations.store';
import { VerrouillageStore } from '../../core/verrouillage.store';
import { JourEvenement } from './journee';
import { MiniMois } from './mini-mois';

const jour = (n: number): JourEvenement => ({
  jour: n,
  date: `2026-07-0${n}`,
  key: `2026-07-0${n}`,
  title: `J${n}`,
});

describe('MiniMois', () => {
  it('moves the focus to the toggle when the arrow pressed reaches the last day', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideFake(
          ValidationsStore,
          fakeOf<ValidationsStore>({
            progression: signal(null),
            reload: () => Promise.resolve(undefined),
            acceptedDays: signal(new Set<string>()),
          }),
        ),
        provideFake(
          VerrouillageStore,
          fakeOf<VerrouillageStore>({
            reload: () => Promise.resolve(undefined),
            estJourVerrouille: () => false,
          }),
        ),
        provideFake(
          ConsignesStore,
          fakeOf<ConsignesStore>({
            etat: signal(null),
            reload: () => Promise.resolve(undefined),
            consigneOf: () => null,
            aujourdhui: signal(null),
          }),
        ),
      ],
    });
    const fixture = TestBed.createComponent(MiniMois);
    const jours = [jour(1), jour(2)];
    fixture.componentRef.setInput('jours', jours);
    fixture.componentRef.setInput('courant', jours[0]);
    fixture.componentInstance.choisi.subscribe((key) =>
      fixture.componentRef.setInput(
        'courant',
        jours.find((candidate) => candidate.key === key),
      ),
    );
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    const suivant = root.querySelector<HTMLButtonElement>('[data-page-suivant]')!;
    suivant.focus();

    suivant.click();
    await fixture.whenStable();

    await vi.waitFor(() =>
      expect(document.activeElement).toBe(root.querySelector('.mini-mois-bascule')),
    );
    expect(suivant.disabled).toBe(true);
  });
});
