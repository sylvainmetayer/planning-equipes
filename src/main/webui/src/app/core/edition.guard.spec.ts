import { Injector, provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, UrlTree, provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ConfirmService } from '../shared/confirm-dialog';
import { EditionsApi } from './api/editions-api';
import { clearStoredEditionId, getStoredEditionId, setStoredEditionId } from './edition-courante';
import { firstEditionChoice, openLink } from './edition.guard';
import { Edition } from './models';
import { NotificationService } from './notification.service';
import { SessionStore } from './session.store';
import { Fake, fakeOf, provideFake } from './testing/fake';

function edition(id: string, active = false): Edition {
  return { id, nom: id, active, creeLe: null };
}

describe('firstEditionChoice', () => {
  it('lands a browser that never chose on the active edition', () => {
    expect(firstEditionChoice([edition('E1'), edition('E2', true), edition('E3')])?.id).toBe('E2');
  });

  it('lands it on the most recent edition between two events', () => {
    expect(firstEditionChoice([edition('E1'), edition('E2')])?.id).toBe('E2');
  });

  it('has nothing to choose from an empty list', () => {
    expect(firstEditionChoice([])).toBeNull();
  });
});

// A mail's link names its edition (`?edition=`): no screen may open, let alone
// write, in an edition the link is not about.
describe('openLink', () => {
  const editions = [edition('E2025'), edition('E2026', true)];
  let editionsApi: Fake<EditionsApi>;
  let session: Fake<SessionStore>;
  let confirm: Fake<ConfirmService>;
  let notifications: Fake<NotificationService>;
  const assign = vi.fn();

  beforeEach(() => {
    clearStoredEditionId();
    localStorage.clear();
    sessionStorage.clear();
    assign.mockClear();
    vi.spyOn(window, 'location', 'get').mockReturnValue({ ...window.location, assign });
    editionsApi = fakeOf<EditionsApi>({ list: () => Promise.resolve(editions) });
    session = fakeOf<SessionStore>({ refresh: () => Promise.resolve() });
    confirm = fakeOf<ConfirmService>({ ask: () => Promise.resolve(false) });
    notifications = fakeOf<NotificationService>({ notify: () => undefined });
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        provideFake(EditionsApi, editionsApi),
        provideFake(SessionStore, session),
        provideFake(ConfirmService, confirm),
        provideFake(NotificationService, notifications),
      ],
    });
  });

  afterEach(() => {
    clearStoredEditionId();
    vi.restoreAllMocks();
  });

  function open(linked: string): Promise<UrlTree | false> {
    return openLink(
      linked,
      '/regles?onglet=consignes&date=2026-07-15&edition=' + linked,
      TestBed.inject(Injector),
    );
  }

  function serialized(result: UrlTree | false): string | false {
    return result === false ? false : TestBed.inject(Router).serializeUrl(result);
  }

  it("opens the screen as is when the link is about the tab's edition", async () => {
    setStoredEditionId('E2026');

    expect(serialized(await open('E2026'))).toBe('/regles?onglet=consignes&date=2026-07-15');
    expect(confirm.ask).not.toHaveBeenCalled();
  });

  it('asks before switching, and a refusal lands on the home of the tab edition', async () => {
    setStoredEditionId('E2025');

    expect(serialized(await open('E2026'))).toBe('/');
    expect(confirm.ask.mock.calls[0][0].title).toContain('E2026');
    expect(getStoredEditionId()).toBe('E2025');
    expect(assign).not.toHaveBeenCalled();
  });

  it('switches the tab and opens the screen once accepted', async () => {
    setStoredEditionId('E2025');
    confirm.ask.mockResolvedValue(true);

    expect(await open('E2026')).toBe(false);
    expect(getStoredEditionId()).toBe('E2026');
    expect(assign).toHaveBeenCalledExactlyOnceWith('/regles?onglet=consignes&date=2026-07-15');
  });

  it('says an edition out of the account reach without naming it', async () => {
    setStoredEditionId('E2025');

    expect(serialized(await open('E-SECRETE'))).toBe('/');
    expect(JSON.stringify(notifications.notify.mock.calls[0][0])).not.toContain('E-SECRETE');
    expect(getStoredEditionId()).toBe('E2025');
  });

  it('lets the link choose in a browser that never chose', async () => {
    expect(serialized(await open('E2026'))).toBe('/regles?onglet=consignes&date=2026-07-15');
    expect(getStoredEditionId()).toBe('E2026');
    expect(confirm.ask).not.toHaveBeenCalled();
  });
});
