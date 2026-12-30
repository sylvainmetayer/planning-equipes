// « Où la placer » on the fiche: the lines, what is said of a cut or an empty list,
// the link that opens the seat. Nothing here writes.

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { AnimateursApi } from '../../core/api/animateurs-api';
import { PlacementSearch } from '../../core/models';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { AnimateurPlacements } from './animateur-placements';

const score = (soft: number) => ({ hardScore: 0, mediumScore: 0, softScore: soft });

function search(overrides: Partial<PlacementSearch> = {}): PlacementSearch {
  return {
    animateurId: 'a1',
    scoreBefore: score(0),
    emptySeats: 3,
    eligibleSeats: 3,
    evaluatedSeats: 3,
    cap: 20,
    truncated: false,
    reason: null,
    placements: [
      {
        posteId: 'p7',
        standId: 'S1',
        date: '2027-09-04',
        heureDebut: '10:00:00',
        heureFin: '13:00:00',
        dayMinutes: 180,
        scoreApres: score(-1),
        delta: score(4),
        violationsResolues: [],
        violationsIntroduites: [],
      },
    ],
    ...overrides,
  };
}

describe('AnimateurPlacements', () => {
  const api = { placements: vi.fn() };
  let fixture: ComponentFixture<AnimateurPlacements>;

  async function render(result: PlacementSearch): Promise<string> {
    api.placements.mockResolvedValue(result);
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: AnimateursApi, useValue: api },
        {
          provide: ReferenceDataStore,
          useValue: { stands: () => [{ id: 'S1', nom: 'Plateau' }] },
        },
      ],
    });
    fixture = TestBed.createComponent(AnimateurPlacements);
    fixture.componentRef.setInput('animateurId', 'a1');
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.fiche-placements, .empty-hint')).not.toBeNull();
    });
    return (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  }

  it('lists the seats with their gain and opens each one in the Planning', async () => {
    const text = await render(search());

    expect(api.placements).toHaveBeenCalledWith('a1');
    expect(text).toContain('Plateau');
    expect(text).toContain('10:00–13:00');
    // Said as the Siège panel says it, never as raw score levels.
    expect(text).toContain('+4 points de préférence');
    expect(text).not.toMatch(/hard|medium|soft/);
    const link = fixture.nativeElement.querySelector('li a') as HTMLAnchorElement;
    expect(link.getAttribute('href')).toBe('/journee?date=2027-09-04&siege=p7');
    expect(text).not.toContain('liste complète');
  });

  it('says when the list is only the best of what was looked at', async () => {
    const text = await render(search({ truncated: true, evaluatedSeats: 20, eligibleSeats: 57 }));

    expect(text).toContain('20 sièges simulés sur 57 possibles');
  });

  it('gives the reason of an empty list', async () => {
    const text = await render(search({ placements: [], reason: 'UNAVAILABLE_ALL_PERIOD' }));

    expect(fixture.nativeElement.querySelector('li')).toBeNull();
    expect(text).toContain('indisponible sur toute la période');
  });
});
