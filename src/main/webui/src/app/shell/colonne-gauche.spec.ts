import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { FilEditionStore } from '../core/fil-edition.store';
import { DayStateView } from '../core/models';
import { etatEdition } from '../core/testing/etat-edition';
import { fakeOf } from '../core/testing/fake';
import { seedStore } from '../core/testing/seed-store';
import { ValidationsStore } from '../core/validations.store';
import { ColonneGauche, ModeColonne } from './colonne-gauche';

describe('ColonneGauche', () => {
  const reload = vi.fn(() => Promise.resolve());
  const etats = signal<DayStateView[]>([]);

  beforeEach(() => {
    reload.mockClear();
    etats.set([
      { jour: '2027-08-10', etat: 'RELUE' },
      { jour: '2027-08-09', etat: 'FIGEE' },
    ]);
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: ValidationsStore, useValue: fakeOf<ValidationsStore>({ etats, reload }) },
      ],
    });
  });

  function render(mode: ModeColonne): ComponentFixture<ColonneGauche> {
    const fixture = TestBed.createComponent(ColonneGauche);
    fixture.componentRef.setInput('mode', mode);
    fixture.detectChanges();
    return fixture;
  }

  const hrefs = (fixture: ComponentFixture<unknown>): (string | null)[] =>
    Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('a')).map((a) =>
      a.getAttribute('href'),
    );

  describe('« À traiter »', () => {
    it('lists what blocks the next step, each line leading to the screen that settles it', () => {
      seedStore(
        TestBed.inject(FilEditionStore),
        'etat',
        etatEdition({ problemes: { bloquants: 2, avertissements: 0 } }),
      );

      const fixture = render('atraiter');

      expect(hrefs(fixture)).toEqual(['/diagnostic?onglet=problemes', '/relire']);
      expect((fixture.nativeElement as HTMLElement).textContent).toContain(
        '2 problème(s) à corriger dans le plan',
      );
    });

    it('says when nothing waits for a decision', () => {
      seedStore(
        TestBed.inject(FilEditionStore),
        'etat',
        etatEdition({
          relecture: { journees: 14, journeesValidees: 14 },
          publication: { jamaisPublie: false, personnesAPrevenir: 0, envoisEnEchec: 0 },
        }),
      );

      const fixture = render('atraiter');

      expect((fixture.nativeElement as HTMLElement).textContent).toContain(
        "Rien n'attend de décision",
      );
    });
  });

  describe('the days', () => {
    it('lists the days in order, the whole edition first', () => {
      const fixture = render('jours');

      expect(hrefs(fixture)).toEqual([
        '/relire/edition',
        '/relire',
        '/relire/2027-08-09',
        '/relire/2027-08-10',
      ]);
    });

    it('says the state of each day in words, not in colour alone', () => {
      const fixture = render('jours');

      const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
      expect(text).toContain('Figée');
      expect(text).toContain('Relue');
    });

    it('reads the day states when the page that holds them has not', () => {
      etats.set([]);

      render('jours');

      expect(reload).toHaveBeenCalledOnce();
    });
  });
});
