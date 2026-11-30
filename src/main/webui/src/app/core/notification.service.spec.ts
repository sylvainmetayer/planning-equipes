import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { NotificationSnack } from '../shared/notification-snack';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NotificationService } from './notification.service';

function configure(): {
  service: NotificationService;
  snackBar: { open: ReturnType<typeof vi.fn> };
} {
  const snackBar = { open: vi.fn() };
  TestBed.configureTestingModule({
    providers: [
      provideZonelessChangeDetection(),
      NotificationService,
      { provide: MatSnackBar, useValue: snackBar },
    ],
  });
  return { service: TestBed.inject(NotificationService), snackBar };
}

describe('NotificationService', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('starts with an empty, persisted log', () => {
    const { service } = configure();
    expect(service.notifications()).toEqual([]);
    expect(service.unreadCount()).toBe(0);
  });

  it('notify() shows a snack bar and logs the notification, newest first', () => {
    const { service, snackBar } = configure();
    service.notify({ title: 'First' });
    service.notify({ title: 'Second', message: 'details' });
    expect(snackBar.open).toHaveBeenCalledTimes(2);
    const [first, second] = service.notifications();
    expect(first.title).toBe('Second');
    expect(second.title).toBe('First');
  });

  it.each([
    ['info' as const, 'info' as const],
    ['success' as const, 'info' as const],
    ['warning' as const, 'warning' as const],
    ['error' as const, 'alert' as const],
  ])('maps toast variant %s to severity %s', (variant, severity) => {
    const { service } = configure();
    service.notify({ title: 'x', variant });
    expect(service.notifications()[0].severity).toBe(severity);
  });

  /**
   * The log is written to `localStorage` and stays until the next logout, so a sentence
   * that may be shown is not always a sentence that may be kept — a warning
   * naming a minor, typically (site/src/docs/installer/rgpd.md §7).
   */
  it('keeps messageJournal in the log while the snack bar shows message', () => {
    const { service, snackBar } = configure();

    service.notify({
      title: 'Saved',
      message: 'A1 is a minor · off day 2027-08-15',
      messageJournal: 'off day 2027-08-15',
    });

    expect(snackBar.open).toHaveBeenCalledWith(
      expect.stringContaining('A1 is a minor'),
      expect.anything(),
      expect.anything(),
    );
    expect(service.notifications()[0].message).toBe('off day 2027-08-15');

    // And nothing of it survives into the next session either.
    TestBed.resetTestingModule();
    const { service: relu } = configure();
    expect(relu.notifications()[0].message).toBe('off day 2027-08-15');
  });

  it('keeps titreJournal in the log while the snack bar shows the title naming somebody', () => {
    const { service, snackBar } = configure();

    service.notify({
      title: 'Jean Dupont est marqué absent',
      titreJournal: 'A12 est marqué absent',
    });

    expect(snackBar.open).toHaveBeenCalledWith(
      'Jean Dupont est marqué absent',
      expect.anything(),
      expect.anything(),
    );
    expect(service.notifications()[0].title).toBe('A12 est marqué absent');
    expect(JSON.stringify(localStorage)).not.toContain('Dupont');
  });

  it('forgetAll() empties the log of every edition, in memory and in the browser', () => {
    localStorage.setItem('planning-equipes.notifications.ed-2025', '[{"title":"x"}]');
    localStorage.setItem('planning-equipes.locale', 'en');
    const { service } = configure();
    service.push('info', 'A');

    service.forgetAll();

    expect(service.notifications()).toEqual([]);
    expect(Object.keys(localStorage)).toEqual(['planning-equipes.locale']);
  });

  /**
   * A warning naming a fiche offers the fiche (issue #489): the bar then
   * carries two actions — the link and « Fermer » — which the plain bar
   * cannot hold, so it is the two-action component that opens, with the
   * sentence and the link as its data. Without a link the plain bar stays.
   */
  it('notify() with a lien opens the two-action snack with the link as its data', () => {
    const openFromComponent = vi.fn();
    const open = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        NotificationService,
        { provide: MatSnackBar, useValue: { open, openFromComponent } },
      ],
    });
    const service = TestBed.inject(NotificationService);
    const lien = { route: '/animateurs', queryParams: { edit: 'A1' }, libelle: 'Voir la fiche' };

    service.notify({ title: 'Saved', message: 'dates to check', lien, timeout: 0 });

    expect(open).not.toHaveBeenCalled();
    expect(openFromComponent).toHaveBeenCalledWith(
      NotificationSnack,
      expect.objectContaining({
        data: { message: 'Saved — dates to check', lien },
        duration: undefined,
      }),
    );
    expect(service.notifications()[0].title).toBe('Saved');
  });

  /**
   * « Calcul terminé — Voir le résultat » used to vanish in nine seconds, out
   * of reach of the keyboard: a message carrying an action stays until it is
   * closed, and the history keeps the action — a label, a route and ids, the
   * title kept being the one that names nobody.
   */
  it('keeps a message carrying a lien open, and its lien in the history', () => {
    const openFromComponent = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        NotificationService,
        { provide: MatSnackBar, useValue: { open: vi.fn(), openFromComponent } },
      ],
    });
    const service = TestBed.inject(NotificationService);
    const lien = { route: '/journee', queryParams: { onglet: 'calculer' }, libelle: 'Voir' };

    service.notify({ title: 'Calcul de Léa terminé', titreJournal: 'Calcul terminé', lien });

    expect(openFromComponent.mock.calls[0][1].duration).toBeUndefined();
    expect(service.notifications()[0]).toMatchObject({ title: 'Calcul terminé', lien });
    const storageKey = Object.keys(localStorage).find((key) => key.includes('notifications'))!;
    expect(JSON.parse(localStorage.getItem(storageKey)!)[0].lien).toEqual(lien);
  });

  it('notify() without a lien keeps the plain bar and its « Fermer » action', () => {
    const openFromComponent = vi.fn();
    const open = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        NotificationService,
        { provide: MatSnackBar, useValue: { open, openFromComponent } },
      ],
    });
    TestBed.inject(NotificationService).notify({ title: 'Saved' });

    expect(open).toHaveBeenCalledWith('Saved', 'Fermer', expect.anything());
    expect(openFromComponent).not.toHaveBeenCalled();
  });

  it('silent notify() logs without showing a snack bar', () => {
    const { service, snackBar } = configure();
    service.notify({ title: 'Quiet', silent: true });
    expect(snackBar.open).not.toHaveBeenCalled();
    expect(service.notifications()).toHaveLength(1);
  });

  it('push() logs an entry directly, unread by default', () => {
    const { service } = configure();
    service.push('alert', 'Broken constraint', 'detail');
    expect(service.unreadCount()).toBe(1);
    expect(service.notifications()[0]).toMatchObject({
      severity: 'alert',
      title: 'Broken constraint',
      read: false,
    });
  });

  it('markRead() clears the unread flag for one entry only', () => {
    const { service } = configure();
    service.push('info', 'A');
    service.push('warning', 'B');
    const [newest] = service.notifications();
    service.markRead(newest.id);
    expect(service.unreadCount()).toBe(1);
    expect(service.notifications().find((n) => n.id === newest.id)?.read).toBe(true);
  });

  it('markAllRead() clears every unread flag', () => {
    const { service } = configure();
    service.push('info', 'A');
    service.push('warning', 'B');
    service.markAllRead();
    expect(service.unreadCount()).toBe(0);
  });

  it('clear() empties the log', () => {
    const { service } = configure();
    service.push('info', 'A');
    service.clear();
    expect(service.notifications()).toEqual([]);
  });

  it('persists across service instances via localStorage', () => {
    const { service: first } = configure();
    first.push('warning', 'Persisted entry');

    TestBed.resetTestingModule();
    const { service: second } = configure();
    expect(second.notifications()).toHaveLength(1);
    expect(second.notifications()[0].title).toBe('Persisted entry');
  });
});
