import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { FilEditionStore } from '../core/fil-edition.store';
import { SessionStore } from '../core/session.store';
import { SolverJobService, TrackedJob } from '../core/solver-job.service';
import { etatEdition } from '../core/testing/etat-edition';
import { fakeOf } from '../core/testing/fake';
import { seedStore } from '../core/testing/seed-store';
import { LigneEtat } from './ligne-etat';

const JOB: TrackedJob = {
  id: 'job-1',
  type: 'SOLVE',
  label: 'Le calcul',
  startedAtMs: 0,
  mine: true,
  editionId: 'ed-1',
  editionNom: 'Fête du jeu',
  secondsLimit: 60,
};

describe('LigneEtat', () => {
  const activeJob = signal<TrackedJob | null>(null);
  const cancel = vi.fn(() => Promise.resolve());
  const lectureSeule = signal(false);

  beforeEach(() => {
    activeJob.set(null);
    lectureSeule.set(false);
    cancel.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        {
          provide: SolverJobService,
          useValue: fakeOf<SolverJobService>({
            activeJob,
            activeJobDescription: signal('Le calcul est en cours.'),
            cancel,
          }),
        },
        { provide: SessionStore, useValue: fakeOf<SessionStore>({ lectureSeule }) },
      ],
    });
  });

  function render(): ComponentFixture<LigneEtat> {
    const fixture = TestBed.createComponent(LigneEtat);
    fixture.detectChanges();
    return fixture;
  }

  const text = (fixture: ComponentFixture<unknown>): string =>
    (fixture.nativeElement as HTMLElement).textContent ?? '';

  it('says there is no solve yet while the state is unknown or empty', () => {
    expect(text(render())).toContain('Aucun calcul');
  });

  it('says the last solve, the problems still open and the days read', () => {
    seedStore(
      TestBed.inject(FilEditionStore),
      'etat',
      etatEdition({
        problemes: { bloquants: 1, avertissements: 1 },
        relecture: { journees: 14, journeesValidees: 3 },
      }),
    );

    const content = text(render());

    expect(content).toContain('Dernier calcul');
    expect(content).toContain('2 problème(s) ouvert(s)');
    expect(content).toContain('3 journée(s) relue(s) sur 14');
  });

  it('shows the running solve with its stop button, and stops it', () => {
    activeJob.set(JOB);
    const fixture = render();

    expect(text(fixture)).toContain('Le calcul est en cours.');
    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('button')?.click();

    expect(cancel).toHaveBeenCalledWith('job-1');
  });

  it('offers a lecteur no stop button', () => {
    activeJob.set(JOB);
    lectureSeule.set(true);

    expect((render().nativeElement as HTMLElement).querySelector('button')).toBeNull();
  });
});
