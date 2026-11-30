// The editions (`edition`) the whole referential is partitioned into, and which
// one this browser is working in.
//
// Loaded once in the app shell rather than per page: the "Édition actuelle"
// strip sits in the shell and is shown on every screen. Which edition is
// current is not server state — it is this tab's own choice, sent as
// `X-Edition-Id` (see `edition-courante.ts`), so two tabs can work on two
// editions at the same time.

import { Injectable, computed, inject, signal } from '@angular/core';
import { SessionStore } from './session.store';
import { EditionsApi } from './api/editions-api';
import { Edition, EditionSituation } from './models';
import {
  EDITION_STORAGE_KEY,
  lastBrowserChoice,
  setStoredEditionIdAndOpen,
  setStoredEditionIdAndReload,
} from './edition-courante';

@Injectable({ providedIn: 'root' })
export class EditionStore {
  private readonly _editions = signal<Edition[]>([]);
  readonly editions = this._editions.asReadonly();

  /**
   * What the server says this browser's requests are resolved to. A stored
   * id naming a since-deleted edition is refused (`EDITION_INCONNUE`, ADR
   * 0072), which `editionInterceptor` answers by choosing again.
   */
  private readonly _courant = signal<Edition | null>(null);
  readonly courant = this._courant.asReadonly();

  readonly autres = computed(() =>
    this.editions().filter((edition) => edition.id !== this.courant()?.id),
  );

  private readonly _situations = signal<EditionSituation[]>([]);
  /**
   * What the editions' state asks of the organiser today — the active edition
   * is over, or an inactive one starts within a few days. The shell's strip
   * shows a banner when it is not empty; the Éditions page gives the detail.
   */
  readonly situations = this._situations.asReadonly();

  /** Where the edition this browser works in stands in its cycle (ADR 0115); `null` until known. */
  readonly phase = computed(() => this.courant()?.phase ?? null);

  /** In `PUBLIEE` only: the structure was reopened for a last-minute change — the shell says so. */
  readonly structureDebloquee = computed(
    () => this.courant()?.phase === 'PUBLIEE' && this.courant()?.structureDebloquee === true,
  );

  /** The one edition allowed to reach outside, `null` between two events. */
  readonly active = computed(() => this.editions().find((edition) => edition.active) ?? null);

  /**
   * The edition this browser works in is known and is not the active one: the
   * server then refuses everything that reaches outside (publication, mails —
   * ADR 0072, `EDITION_INACTIVE`). Unknown (not loaded yet) is not inactive:
   * a button must not flicker off while the shell is still reading.
   */
  readonly inactive = computed(() => {
    const courant = this._courant();
    return courant !== null && !courant.active;
  });

  private readonly _dernierChoix = signal<string | null>(lastBrowserChoice());
  /** The browser's last choice (another tab's, typically), heard as it changes. */
  readonly dernierChoix = this._dernierChoix.asReadonly();

  /**
   * The edition last chosen in this browser — in another tab, typically — when
   * it is not the one this tab works in: this tab keeps its own, and says so.
   * `null` when they agree, or while this tab's edition is not known yet.
   */
  readonly autreChoixDuNavigateur = computed(() => {
    const courant = this.courant();
    const dernier = this.dernierChoix();
    if (!courant || !dernier || dernier === courant.id) {
      return null;
    }
    return this.editions().find((edition) => edition.id === dernier) ?? null;
  });

  private readonly editionsApi = inject(EditionsApi);
  private readonly session = inject(SessionStore);

  constructor() {
    // Another tab switching edition writes the browser's last choice: this
    // tab hears it, keeps its own edition, and shows the difference.
    try {
      window.addEventListener('storage', (event) => {
        if (event.key === EDITION_STORAGE_KEY || event.key === null) {
          this._dernierChoix.set(lastBrowserChoice());
        }
      });
    } catch {
      // No window (a test without a DOM): the difference shows on the next load.
    }
  }

  async reload(): Promise<void> {
    const [editions, courant] = await Promise.all([
      this.editionsApi.list(),
      this.editionsApi.current(),
    ]);
    this._editions.set(editions);
    this._courant.set(courant);
    // A reminder, never a blocker: a failure leaves the banner off. The route is
    // the administrators' (it speaks of every edition): an organiser is not asked.
    await this.session.ready();
    this._situations.set(
      this.session.isAdmin() ? await this.editionsApi.situations().catch(() => []) : [],
    );
  }

  /** Switches edition; every screen is swapped at once by the page reload this triggers. */
  basculer(edition: Edition): void {
    setStoredEditionIdAndReload(edition.id);
  }

  /**
   * Switches this browser to `editionId` and opens `url` there: what a link
   * to a fiche of another edition does. Every tab of this browser follows on
   * its next load, as with {@link basculer}.
   */
  openIn(editionId: string, url: string): void {
    setStoredEditionIdAndOpen(editionId, url);
  }
}
