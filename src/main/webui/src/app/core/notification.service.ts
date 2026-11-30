// Non-blocking user feedback: Material snack bars, plus desktop notifications
// when the browser tab is in the background and the user granted the permission.
//
// Every call also appends to a persisted log (localStorage) so warnings that
// would otherwise vanish with the snack bar — post-solve feasibility issues,
// failed constraints, solver job status, CRUD errors — stay reviewable from
// the recent messages of the home page. What the log keeps names nobody: a
// caller whose title or message names a person gives a version by id
// (`titreJournal`, `messageJournal`), and the logout empties the log of every
// edition (site/src/docs/installer/rgpd-limites-a-consigner.md).

import { Injectable, computed, inject, signal } from '@angular/core';
import { MatSnackBar, MatSnackBarConfig } from '@angular/material/snack-bar';
import { NotificationSnack, NotificationSnackData } from '../shared/notification-snack';
import { FeasibilityReport } from './models';
import { editionScopedKey } from './edition-courante';
import { hardScoreNegativeMessage } from '../shared/feasibility-messages';

const SNACK_TIMEOUT_MS = 9000;
const STORAGE_KEY_BASE = 'planning-equipes.notifications';

/**
 * One log per edition: a warning about 2026's data has no business showing up
 * while looking at 2025 (docs/decisions/0001-cloisonnement-par-edition.md §6). Resolved lazily rather than
 * once at module scope — the key must follow the edition the page was loaded
 * with, and switching edition reloads the page anyway.
 */
function storageKey(): string {
  return editionScopedKey(STORAGE_KEY_BASE);
}
/** Caps the persisted log so localStorage cannot grow unbounded over a long session. */
const MAX_NOTIFICATIONS = 200;

export type ToastVariant = 'info' | 'success' | 'warning' | 'error';

/** The three severities surfaced on the recent messages of the home page. */
export type NotificationSeverity = 'info' | 'warning' | 'alert';

export interface NotifyOptions {
  title: string;
  /** What the persisted log keeps instead of `title`, when the title names a person: see `messageJournal`. */
  titreJournal?: string;
  message?: string;
  /**
   * What the persisted log keeps instead of `message`, when what is shown must
   * not survive the session. The snack bar always shows `message`; only this
   * goes to `localStorage`. Left out, the two are the same — which is the case
   * everywhere but the write-time warnings naming a minor (`site/src/docs/installer/rgpd.md` §7).
   */
  messageJournal?: string;
  variant?: ToastVariant;
  /** 0 keeps the snack bar open until the user dismisses it — the default of a message carrying a `lien`. */
  timeout?: number;
  desktop?: boolean;
  /** Logs the notification without popping a snack bar (e.g. a banner already shows it inline). */
  silent?: boolean;
  /**
   * The screen that acts on what the message says, as the snack bar's action
   * in place of « Fermer »: a warning naming a fiche offers the fiche. Kept
   * in the log with the message, so it must name nobody: a fixed label, a
   * route and ids.
   */
  lien?: LienNotification;
  /** Further destinations of the same message, offered next to `lien` (a warning with several places to look into). */
  autresLiens?: LienNotification[];
}

/** An in-app destination a notification offers: a route and what to open there. */
export interface LienNotification {
  route: string;
  queryParams?: Record<string, string>;
  libelle: string;
}

export interface AppNotification {
  id: string;
  severity: NotificationSeverity;
  title: string;
  message: string;
  timestamp: number;
  read: boolean;
  /** The message's action, kept so the history still offers it once the snack bar is gone. */
  lien?: LienNotification;
}

function severityOf(variant: ToastVariant): NotificationSeverity {
  if (variant === 'warning') {
    return 'warning';
  }
  if (variant === 'error') {
    return 'alert';
  }
  return 'info';
}

function loadPersisted(): AppNotification[] {
  try {
    const raw = localStorage.getItem(storageKey());
    return raw ? (JSON.parse(raw) as AppNotification[]) : [];
  } catch {
    return []; // corrupted or unavailable storage: start from an empty log
  }
}

@Injectable({ providedIn: 'root' })
export class NotificationService {
  private readonly snackBar = inject(MatSnackBar);

  /** Newest first. */
  private readonly _notifications = signal<AppNotification[]>(loadPersisted());
  readonly notifications = this._notifications.asReadonly();
  readonly unreadCount = computed(
    () => this.notifications().filter((notification) => !notification.read).length,
  );

  notify({
    title,
    titreJournal,
    message = '',
    messageJournal,
    variant = 'info',
    lien,
    autresLiens,
    // An action that vanished in nine seconds was out of reach of a keyboard or a screen reader.
    timeout = lien ? 0 : SNACK_TIMEOUT_MS,
    desktop = false,
    silent = false,
  }: NotifyOptions): void {
    if (!silent) {
      const text = message ? `${title} — ${message}` : title;
      const config: MatSnackBarConfig = {
        duration: timeout > 0 ? timeout : undefined,
        panelClass: `snack-${variant}`,
        horizontalPosition: 'right',
        verticalPosition: 'bottom',
      };
      if (lien) {
        // Two actions — the link and « Fermer » — which the plain bar cannot hold.
        this.snackBar.openFromComponent(NotificationSnack, {
          ...config,
          data: { message: text, lien, autresLiens } satisfies NotificationSnackData,
        });
      } else {
        this.snackBar.open(text, $localize`:@@notification.close:Fermer`, config);
      }
    }
    // A journal that keeps less than what was shown keeps no link either: the
    // link would say what the withheld sentence does not (a minor's warning).
    const kept = messageJournal === undefined || messageJournal === message;
    this.push(
      severityOf(variant),
      titreJournal ?? title,
      messageJournal ?? message,
      kept ? lien : undefined,
    );
    if (desktop) {
      // Desktop notifications are handed to the operating system, which keeps
      // its own history: same restraint as the log.
      this.showDesktopNotification(titreJournal ?? title, messageJournal ?? message);
    }
  }

  /** Appends an entry straight to the recent messages of the home page, e.g. from the debug test actions. */
  push(severity: NotificationSeverity, title: string, message = '', lien?: LienNotification): void {
    const entry: AppNotification = {
      id: crypto.randomUUID(),
      severity,
      title,
      message,
      timestamp: Date.now(),
      read: false,
      ...(lien ? { lien } : {}),
    };
    this._notifications.update((list) => [entry, ...list].slice(0, MAX_NOTIFICATIONS));
    this.persist();
  }

  /**
   * Logs a post-solve feasibility issue to the recent messages of the home page, so
   * it stays reviewable even for whoever isn't looking at the Solveur or
   * Contraintes page when the background job completes — both already show
   * the same wording inline via `app-feasibility-banner`, so this is always
   * `silent` to avoid a duplicate toast on top of that persisted banner.
   * No-op when the result is actually feasible.
   */
  notifyFeasibility(faisabilite: FeasibilityReport | null, hardScore: number | null): void {
    if (faisabilite && !faisabilite.feasible) {
      this.notify({
        title: $localize`:@@feasibility.notification.notFeasible:Planning non totalement réalisable`,
        message: this.feasibilityMessage(faisabilite),
        variant: 'warning',
        silent: true,
      });
      return;
    }
    if (hardScore !== null && hardScore < 0) {
      this.notify({
        title: $localize`:@@feasibility.notification.hardScoreNegative:Planning non totalement réalisable`,
        message: hardScoreNegativeMessage(hardScore),
        variant: 'error',
        silent: true,
      });
    }
  }

  /**
   * The server-built summary, followed by how many causes back it and by the
   * worst one — the log entry must stand on its own, away from the banner that
   * lists them all.
   */
  private feasibilityMessage(faisabilite: FeasibilityReport): string {
    const causes = faisabilite.causes ?? [];
    if (faisabilite.totalCauses <= 0 || causes.length === 0) {
      return faisabilite.message;
    }
    const total = faisabilite.totalCauses;
    const first = causes[0].message;
    const detail = $localize`:@@feasibility.notification.causes:${total}:count: cause(s) identifiée(s), la plus grave : ${first}:cause:`;
    return `${faisabilite.message} ${detail}`;
  }

  markRead(id: string): void {
    this._notifications.update((list) =>
      list.map((notification) =>
        notification.id === id ? { ...notification, read: true } : notification,
      ),
    );
    this.persist();
  }

  markAllRead(): void {
    this._notifications.update((list) =>
      list.map((notification) =>
        notification.read ? notification : { ...notification, read: true },
      ),
    );
    this.persist();
  }

  clear(): void {
    this._notifications.set([]);
    this.persist();
  }

  /**
   * The logout: the log of every edition goes, from memory and from the
   * browser — the next person at a shared computer reads nothing of it.
   */
  forgetAll(): void {
    this._notifications.set([]);
    try {
      for (const key of Object.keys(localStorage)) {
        if (key === STORAGE_KEY_BASE || key.startsWith(`${STORAGE_KEY_BASE}.`)) {
          localStorage.removeItem(key);
        }
      }
    } catch {
      /* storage unavailable: nothing was kept there */
    }
  }

  /** Asks once, from a user gesture, so a long job can notify a backgrounded tab. */
  requestDesktopPermission(): void {
    if (!('Notification' in window) || Notification.permission !== 'default') {
      return;
    }
    Notification.requestPermission().catch(() => {
      /* permission prompts can be blocked; snack bars remain the fallback */
    });
  }

  private showDesktopNotification(title: string, message: string): void {
    if (!('Notification' in window) || Notification.permission !== 'granted') {
      return;
    }
    if (document.visibilityState === 'visible') {
      return;
    }
    try {
      new Notification(title, { body: message });
    } catch {
      /* some browsers require a service worker; the snack bar already covered it */
    }
  }

  private persist(): void {
    try {
      localStorage.setItem(storageKey(), JSON.stringify(this.notifications()));
    } catch {
      /* storage full or unavailable: the in-memory log still works for this session */
    }
  }
}
