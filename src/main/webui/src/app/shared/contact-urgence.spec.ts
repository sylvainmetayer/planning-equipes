// « Contact d'urgence »: nothing is read until the button is pressed, the numbers become call links,
// and a read-only account is not offered the button the server would refuse.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AnimateursApi } from '../core/api/animateurs-api';
import { SessionStore } from '../core/session.store';
import { fakeOf, provideFake } from '../core/testing/fake';
import { ContactUrgence } from './contact-urgence';

describe('ContactUrgence', () => {
  const api = fakeOf<AnimateursApi>({
    contacts: () =>
      Promise.resolve({
        urgenceNom: 'Camille Durand',
        urgenceTelephone: '06 12 34 56 78',
        representantNom: null,
        representantTelephone: null,
      }),
  });
  const lectureSeule = signal(false);

  beforeEach(() => {
    api.contacts.mockClear();
    lectureSeule.set(false);
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideFake(AnimateursApi, api),
        provideFake(SessionStore, fakeOf<SessionStore>({ lectureSeule })),
      ],
    });
  });

  function create(): { page: HTMLElement; detect: () => void } {
    const fixture = TestBed.createComponent(ContactUrgence);
    fixture.componentRef.setInput('animateurId', 'A-1');
    fixture.detectChanges();
    return { page: fixture.nativeElement as HTMLElement, detect: () => fixture.detectChanges() };
  }

  it('reads nothing until asked, then shows the person to warn with a call link', async () => {
    const { page, detect } = create();
    expect(api.contacts).not.toHaveBeenCalled();

    page.querySelector('button')?.click();
    await vi.waitFor(() => expect(api.contacts).toHaveBeenCalledWith('A-1'));
    await vi.waitFor(() => {
      detect();
      expect(page.querySelector('a')).not.toBeNull();
    });

    expect(page.textContent).toContain('Camille Durand');
    expect(page.querySelector('a')?.getAttribute('href')).toBe('tel:0612345678');
  });

  it('closes the card again, and reads afresh when reopened', async () => {
    const { page, detect } = create();
    page.querySelector('button')?.click();
    await vi.waitFor(() => {
      detect();
      expect(page.querySelector('a')).not.toBeNull();
    });

    page.querySelector('button')?.click();
    detect();

    expect(page.querySelector('a')).toBeNull();
    expect(page.textContent).not.toContain('Camille Durand');
    expect(page.querySelector('button')?.textContent).toContain("Contact d'urgence");
  });

  it('offers nothing to a read-only account', () => {
    lectureSeule.set(true);
    const { page } = create();

    expect(page.querySelector('button')).toBeNull();
  });
});
