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

function setUp(): void {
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
}

describe('MiniMois', () => {
  it('moves the focus to the toggle when the arrow pressed reaches the last day', async () => {
    setUp();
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

  it('picks a range of days in any order and hands it over ordered, closing the panel', async () => {
    setUp();
    const fixture = TestBed.createComponent(MiniMois);
    const jours = [jour(1), jour(2), jour(3)];
    fixture.componentRef.setInput('jours', jours);
    fixture.componentRef.setInput('courant', jours[0]);
    const plages: { debut: string; fin: string }[] = [];
    fixture.componentInstance.plage.subscribe((plage) => plages.push(plage));
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    root.querySelector<HTMLButtonElement>('.mini-mois-bascule')!.click();
    await fixture.whenStable();

    root.querySelector<HTMLButtonElement>('.mini-mois-plage button')!.click();
    await fixture.whenStable();
    expect(root.querySelector('.mini-mois-plage [aria-live]')?.textContent).toContain('première');
    const cases = () => [...root.querySelectorAll<HTMLButtonElement>('button.mini-mois-jour')];
    cases()[2].click();
    await fixture.whenStable();
    expect(root.querySelector('.mini-mois-plage [aria-live]')?.textContent).toContain('dernière');
    cases()[0].click();
    await fixture.whenStable();

    expect(plages).toEqual([{ debut: '2026-07-01', fin: '2026-07-03' }]);
    expect(root.querySelector('#mini-mois-panneau')).toBeNull();
  });

  it('offers no range for a single day', async () => {
    setUp();
    const fixture = TestBed.createComponent(MiniMois);
    fixture.componentRef.setInput('jours', [jour(1)]);
    fixture.componentRef.setInput('courant', jour(1));
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    root.querySelector<HTMLButtonElement>('.mini-mois-bascule')!.click();
    await fixture.whenStable();

    expect(root.querySelector('.mini-mois-plage')).toBeNull();
  });
});
