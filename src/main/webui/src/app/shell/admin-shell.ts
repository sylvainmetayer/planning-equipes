import { LiveAnnouncer } from '@angular/cdk/a11y';
import { Location } from '@angular/common';
import {
  DOCUMENT,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatBadgeModule } from '@angular/material/badge';
import { MatButtonModule } from '@angular/material/button';
import { MatDividerModule } from '@angular/material/divider';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatToolbarModule } from '@angular/material/toolbar';
import { MatDialog } from '@angular/material/dialog';
import {
  ActivatedRouteSnapshot,
  NavigationEnd,
  Router,
  RouterLink,
  RouterLinkActive,
  RouterOutlet,
} from '@angular/router';
import { filter } from 'rxjs';
import { AdminApi } from '../core/api/admin-api';
import {
  LOCAL_DRAFT_STORAGE,
  SESSION_DRAFT_STORAGE,
  purgeExpiredDrafts,
  purgeAllDrafts,
} from '../core/brouillon-formulaire';
import { EditionStore } from '../core/edition.store';
import { FilEditionStore } from '../core/fil-edition.store';
import { ROLE_RESPONSABLE } from '../core/session';
import { Etape } from '../core/fil-edition';
import { SessionStore } from '../core/session.store';
import { SESSION_END_BUS, announceLogout, onLogoutElsewhere } from '../core/session-end';
import { AppLocale, getStoredLocale, setStoredLocaleAndReload } from '../core/locale';
import { KeyboardShortcutsService } from '../core/keyboard-shortcuts.service';
import { NotificationService } from '../core/notification.service';
import { PlanningResolutionStore } from '../core/planning-resolution.store';
import { ThemeService } from '../core/theme.service';
import { NewsSeenService } from '../core/news-seen';
import { ThemePreference } from '../core/theme-preference';
import { SolverJobService } from '../core/solver-job.service';
import { BrandLogo } from '../shared/brand-logo';
import { DataStaleIndicator } from '../shared/data-stale-indicator';
import { DateMockIndicator } from '../shared/date-mock-indicator';
import { ScrollHint } from '../shared/scroll-hint';
import { SolverRunningIndicator } from '../shared/solver-running-indicator';
import { UpdateAvailableIndicator } from '../shared/update-available-indicator';
import { EditionActuelleBar } from '../shared/edition-actuelle-bar';
import { VersionFooter } from '../shared/version-footer';
import { BRANDING } from '../core/branding';
import { MascotDialog } from './mascot-dialog';
import { buildLegalLinks } from './nav-groups';
import { ColonneGauche, ModeColonne } from './colonne-gauche';
import { OngletEtape, buildEtapesDefs, emplacementDe, estAtterrissage } from './etapes';
import { LigneEtat } from './ligne-etat';
import { PageFocusService } from '../core/page-focus.service';
import { GelInvitation } from '../core/gel-invitation';

/**
 * Admin shell: the band (search, « À traiter », the quiet menu), the six steps
 * of the edition's cycle with the tabs of the one on screen, the column on the
 * left (« À traiter » on a landing, the days inside « Relire »), the status
 * line, and the solver monitor fed by the server-side job state. Everything under it
 * sits behind the admin session (issue #165) — the routes outside this shell
 * (/login, /animateur/:jeton) render without any of this chrome, so its
 * polling and preloading only ever run for a logged-in admin.
 */
@Component({
  selector: 'app-admin-shell',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatToolbarModule,
    MatMenuModule,
    MatIconModule,
    MatButtonModule,
    MatBadgeModule,
    MatDividerModule,
    BrandLogo,
    DataStaleIndicator,
    DateMockIndicator,
    ScrollHint,
    SolverRunningIndicator,
    UpdateAvailableIndicator,
    EditionActuelleBar,
    VersionFooter,
    ColonneGauche,
    LigneEtat,
  ],
  templateUrl: './admin-shell.html',
  styleUrl: './admin-shell.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.lecture-seule]': 'lectureSeule()' },
})
export class AdminShell {
  private readonly destroyRef = inject(DestroyRef);
  /** The six steps and their tabs, in the order of the cycle (see `etapes.ts`). */
  protected readonly etapesDefs = buildEtapesDefs();
  /** The foot of the page: the legal pages, in text. */
  protected readonly legalLinks = buildLegalLinks();
  protected readonly fil = inject(FilEditionStore);
  protected readonly jobs = inject(SolverJobService);
  private readonly branding = inject(BRANDING);
  protected readonly resolution = inject(PlanningResolutionStore);
  private readonly gelInvitation = inject(GelInvitation);
  protected readonly editions = inject(EditionStore);
  protected readonly session = inject(SessionStore);
  protected readonly notifications = inject(NotificationService);
  protected readonly theme = inject(ThemeService);
  protected readonly news = inject(NewsSeenService);
  protected readonly locale: AppLocale = getStoredLocale();

  private readonly router = inject(Router);
  private readonly location = inject(Location);
  private readonly _aideSection = signal<string | undefined>(undefined);
  /** The guide's section for the screen on display (`data.aide` of its route), if it names one. */
  protected readonly aideSection = this._aideSection.asReadonly();
  private readonly document = inject(DOCUMENT);
  private readonly dialog = inject(MatDialog);
  private readonly shortcuts = inject(KeyboardShortcutsService);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly pageFocus = inject(PageFocusService);
  /** Where the long forms keep their drafts: purged of the expired ones here, of all of them at logout. */
  private readonly draftStorages = [inject(LOCAL_DRAFT_STORAGE), inject(SESSION_DRAFT_STORAGE)];
  private readonly sessionEnd = inject(SESSION_END_BUS);

  /** A lecteur: the actions that change something are hidden (global rule of `styles/pages.css`). */
  protected readonly lectureSeule = this.session.lectureSeule;

  /** Whether this account also holds a responsable de stand's right: « Mon stand » is one click away. */
  protected readonly hasStandRight = computed(
    () => this.session.statut()?.roles.includes(ROLE_RESPONSABLE) ?? false,
  );

  /** True while at least one unread notification is severity 'alert': overrides the badge count with a warning glyph. */
  protected readonly hasUnreadAlert = computed(() =>
    this.notifications
      .notifications()
      .some((notification) => notification.severity === 'alert' && !notification.read),
  );
  protected readonly notificationBadgeContent = computed(() =>
    this.hasUnreadAlert() ? '⚠' : String(this.notifications.unreadCount()),
  );
  protected readonly notificationBadgeDescription = computed(() =>
    this.hasUnreadAlert()
      ? $localize`:@@nav.notificationsBadge.alert:Alerte non lue`
      : $localize`:@@nav.notificationsBadge.count:${this.notifications.unreadCount()}:count: notification(s) non lue(s)`,
  );
  /**
   * The bell while the address names « À traiter » already — `/etat-edition#a-traiter`,
   * or the feed's `/etat-edition?type=…#a-traiter`: the fragment does not change, so the
   * home screen never hears of the click — the shell scrolls the section back
   * into view itself.
   */
  protected toATraiter(): void {
    if (/^\/etat-edition(\?[^#]*)?#a-traiter$/.test(this.router.url)) {
      this.document.getElementById('a-traiter')?.scrollIntoView?.({ block: 'start' });
    }
  }

  /** The link's name: « Notifications », and what the badge shows when it shows anything. */
  protected readonly notificationsLabel = computed(() => {
    const nom = $localize`:@@shell.notifications:Notifications`;
    return this.notifications.unreadCount() === 0
      ? nom
      : `${nom} — ${this.notificationBadgeDescription()}`;
  });

  /** The address on screen, followed through navigations and the in-page tabs that only rewrite it. */
  private readonly url = signal(this.location.path());
  /** Where the address sits in the cycle: its step and tab, `null` for the quiet menu's pages. */
  private readonly emplacement = computed(() => emplacementDe(this.url()));
  protected readonly etapeCourante = computed(() => this.emplacement()?.etape ?? null);
  protected readonly ongletCourant = computed(() => this.emplacement()?.onglet ?? null);
  /** The steps as drawn: each with its definition, its status and where it opens. */
  protected readonly etapes = computed(() =>
    this.etapesDefs.map((def) => ({
      def,
      etape: this.fil.etapes().find((candidate) => candidate.id === def.id) ?? null,
      courante: def.id === this.etapeCourante(),
    })),
  );
  /** The tabs of the step on screen, Préparer's two groups (the place, the people) drawn apart. */
  protected readonly groupesOnglets = computed(() => {
    const def = this.etapesDefs.find((candidate) => candidate.id === this.etapeCourante());
    const groupes: { id: string; label: string | null; onglets: OngletEtape[] }[] = [];
    for (const onglet of def?.onglets ?? []) {
      const id = onglet.groupe ?? '';
      let groupe = groupes.find((candidat) => candidat.id === id);
      if (!groupe) {
        const label =
          id === 'lieu'
            ? $localize`:@@fil.groupe.lieu:Le lieu`
            : id === 'personnes'
              ? $localize`:@@fil.groupe.personnes:Les personnes`
              : null;
        groupe = { id, label, onglets: [] };
        groupes.push(groupe);
      }
      groupe.onglets.push(onglet);
    }
    return groupes;
  });
  /** Where the counter of the band leads: the landing of the step in progress. */
  private readonly atterrissage = computed(() => {
    const etape = this.fil.etapeEnCours();
    return this.etapesDefs.find((def) => def.id === etape)?.onglets[0] ?? null;
  });
  protected readonly landing = computed(() => this.atterrissage()?.route ?? '/');
  protected readonly landingQuery = computed(() => this.atterrissage()?.queryParams ?? null);

  /** The column on the left: « À traiter » on a step's landing, the days inside « Relire »; none elsewhere. */
  protected readonly colonne = computed<ModeColonne | null>(() => {
    const url = this.url();
    if (estAtterrissage(this.etapesDefs, url) !== null) {
      return 'atraiter';
    }
    const chemin = url.split(/[?#]/)[0];
    return this.etapeCourante() === 'relire' && chemin !== '/journee' ? 'jours' : null;
  });

  protected statutEtape(etape: Etape | null): string {
    switch (etape?.statut) {
      case 'complete':
        return $localize`:@@fil.statut.complete:terminée`;
      case 'encours':
        return $localize`:@@fil.statut.encours:en cours`;
      case 'ferme':
        return $localize`:@@fil.statut.ferme:pas encore ouverte`;
      default:
        return '';
    }
  }

  /** The search of the band: the command palette, opened from the band as Ctrl+K opens it. */
  protected openSearch(): void {
    this.shortcuts.openPalette();
  }

  constructor() {
    const destroyRef = this.destroyRef;
    // A draft is a net against an accident, not a workspace: past a day it
    // goes, whichever edition and form it belongs to (site/src/docs/installer/rgpd.md §7).
    this.draftStorages.forEach((storage) => purgeExpiredDrafts(storage));
    // A logout in another tab reaches this one's sessionStorage only through
    // this tab: its fiche animateur draft goes too (site/src/docs/installer/rgpd.md §7).
    const sessionDrafts = this.draftStorages[1];
    destroyRef.onDestroy(onLogoutElsewhere(() => purgeAllDrafts(sessionDrafts), this.sessionEnd));
    // Starts polling the server-side solver lock for the whole session, and
    // stops it with this shell: the service is `providedIn: 'root'`, so a
    // session expiring (401 -> /login destroys this shell) would otherwise
    // leave the loop polling forever, each tick redirecting again.
    this.jobs.start();
    destroyRef.onDestroy(() => this.jobs.stop());
    // Loaded once here (not per-page) so the mismatch banner is correct on
    // every screen, including ones that never touch ReferenceDataStore (e.g.
    // the calendars). Refreshed after every solve, wherever it was started.
    void this.resolution.reload();
    // Same reasoning for the "Édition actuelle" strip: it sits in the shell, so
    // the list of editions is loaded here rather than by any single page.
    void this.editions.reload();
    void this.fil.reload();
    void this.session.ready();
    // Both kinds of solve, not just the full one: an incremental replan rewrites
    // `planning_resolution` exactly the same way, so it clears the "reference
    // data changed since the last solve" banner just the same. Listening for
    // `SOLVE` alone left that banner up after a targeted replan until the next
    // referential write or a page reload — telling the operator their fresh
    // plan was stale.
    // A landed solve is also the milestone at which the Calcul phase, which
    // freezes the stands and the timeslots, is offered (ADR 0115), once per edition.
    for (const type of ['SOLVE', 'SOLVE_INCREMENTAL'] as const) {
      destroyRef.onDestroy(
        this.jobs.onResult(type, () => {
          void this.resolution.reload();
          void this.fil.reload();
          this.gelInvitation.offer('resolution');
        }),
      );
    }
    // Router `title` is applied on NavigationEnd too; subscribing after it in
    // the same microtask order means `Title.getTitle()` already holds the new
    // page's title when the announcement is built.
    this.router.events
      .pipe(
        filter((event) => event instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe(() => {
        this._aideSection.set(this.sectionAide());
        this.url.set(this.location.path());
        queueMicrotask(() => this.annoncerNavigation());
        // The state behind the steps moves with what the reader does: a day read,
        // a plan published, a solve landed — read again on every new screen.
        void this.fil.reload();
      });
    // A tab switched inside a page writes the address bar without navigating
    // (`keepViewInQueryParams`, ADR 0018): the « ? » must follow it too.
    const stopUrlWatch = this.location.onUrlChange(() => {
      this._aideSection.set(this.sectionAide());
      this.url.set(this.location.path());
    });
    destroyRef.onDestroy(stopUrlWatch);
    // Global keyboard shortcuts (issue #314), armed for the admin session only:
    // /login and the espace animateur render outside this shell and have
    // neither a palette nor any of these destinations.
    this.shortcuts.start();
    destroyRef.onDestroy(() => this.shortcuts.stop());
    this.ecouterKonami();
  }

  /** The guide's section of the screen on display: its tab's own when `aideOnglets` names it, else the route's. */
  private sectionAide(): string | undefined {
    let snapshot: ActivatedRouteSnapshot | null = this.router.routerState.snapshot.root;
    let section: string | undefined;
    // The address bar, not the snapshot: an in-page tab switch only replaces the URL.
    const onglet =
      new URLSearchParams(this.location.path().split('?')[1] ?? '').get('onglet') ?? undefined;
    while (snapshot) {
      const byTab = (snapshot.data['aideOnglets'] as Record<string, string> | undefined)?.[
        onglet ?? ''
      ];
      section = byTab ?? (snapshot.data['aide'] as string | undefined) ?? section;
      snapshot = snapshot.firstChild;
    }
    return section;
  }

  /**
   * ↑↑↓↓←→←→BA summons the deployment's mascot. Pure easter egg: the
   * listener only tracks the sequence position (no buffering of anything
   * typed) and ignores keystrokes aimed at form fields.
   *
   * <p>An instance that configured no mascot registers no listener at all:
   * there is nothing to show, and an empty dialog is worse than none.</p>
   */
  private ecouterKonami(): void {
    if (!this.branding.mascotUrl) {
      return;
    }
    const sequence = [
      'ArrowUp',
      'ArrowUp',
      'ArrowDown',
      'ArrowDown',
      'ArrowLeft',
      'ArrowRight',
      'ArrowLeft',
      'ArrowRight',
      'b',
      'a',
    ];
    let position = 0;
    const onKey = (event: KeyboardEvent): void => {
      const target = event.target as HTMLElement | null;
      if (target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName)) {
        return;
      }
      const touche = event.key.length === 1 ? event.key.toLowerCase() : event.key;
      if (touche === sequence[position]) {
        position++;
      } else {
        position = touche === sequence[0] ? 1 : 0;
      }
      if (position === sequence.length) {
        position = 0;
        this.dialog.open(MascotDialog, { autoFocus: false });
      }
    };
    document.addEventListener('keydown', onKey);
    // Held as a field: `inject()` only works in the constructor, and this
    // listener is registered from a method that happens to be called there.
    this.destroyRef.onDestroy(() => document.removeEventListener('keydown', onKey));
  }

  /**
   * Moves the focus into the page content, and announces which page it is.
   *
   * A router navigation swaps the content but leaves the focus on the link
   * that was clicked: a keyboard user tabs back through the whole drawer, and
   * a screen reader announces nothing at all. Focusing the `<main>` (which is
   * `tabindex="-1"`, so focusable by script but not by tab) puts the caret at
   * the top of the new page, and the announcer speaks its title — the same
   * title the browser puts in the tab.
   */
  private readonly contenu = viewChild<ElementRef<HTMLElement>>('contenu');

  private annoncerNavigation(): void {
    this.pageFocus.arriveOn(this.contenu()?.nativeElement);
  }

  /** Skip link: `href="#contenu"` alone would move the caret but not the focus. */
  protected focusContenu(event: Event): void {
    this.pageFocus.skipTo(event, this.contenu()?.nativeElement);
  }

  /** Language messages resolve once at bootstrap, so switching reloads the page. */
  protected toggleLocale(): void {
    setStoredLocaleAndReload(this.locale === 'fr' ? 'en' : 'fr');
  }

  /* ------------------------- Colour scheme (issue #317) ------------------------- */

  /**
   * The button shows what is *painted*, never what was chosen: a user staring
   * at a dark screen expects a moon there, including under `system`. That is
   * the whole reason `ThemeService` listens to the media query — at sunset the
   * machine flips, `color-scheme: light dark` repaints natively, and this icon
   * follows instead of freezing on the scheme of an hour ago.
   *
   * <p>What `system` adds is a marker, not another icon: `.theme-auto-dot` in
   * `admin-shell.css` pins a dot on the corner, so "dark because I asked" and
   * "dark because it is 9 pm" do not look identical. The accessible name
   * spells the difference out.</p>
   */
  protected readonly themeIcon = computed(() =>
    this.theme.scheme() === 'dark' ? 'dark_mode' : 'light_mode',
  );

  /**
   * The accessible name carries the current state *and* what activating will
   * do: the control cycles through three values, so "switch theme" alone would
   * leave a screen-reader user unable to tell where they are.
   */
  protected readonly themeLabel = computed(() => this.themeLabelFor(this.theme.preference()));

  private themeLabelFor(preference: ThemePreference): string {
    switch (preference) {
      case 'system':
        return $localize`:@@shell.theme.system:Thème automatique, suit le système. Activer le thème clair.`;
      case 'light':
        return $localize`:@@shell.theme.light:Thème clair. Activer le thème sombre.`;
      case 'dark':
        return $localize`:@@shell.theme.dark:Thème sombre. Revenir au thème automatique.`;
    }
  }

  /**
   * Cycles system → light → dark. The new state is also announced: the
   * button's own name changes, and a name that changes under the focus is not
   * re-read by assistive technology.
   */
  protected toggleTheme(): void {
    this.announcer.announce(this.themeAnnouncementFor(this.theme.cycle()), 'polite');
  }

  private themeAnnouncementFor(preference: ThemePreference): string {
    switch (preference) {
      case 'system':
        return $localize`:@@shell.theme.announce.system:Thème automatique, suit le système.`;
      case 'light':
        return $localize`:@@shell.theme.announce.light:Thème clair.`;
      case 'dark':
        return $localize`:@@shell.theme.announce.dark:Thème sombre.`;
    }
  }

  private readonly adminApi = inject(AdminApi);

  /**
   * Drops the admin session cookie, then hard-navigates to /login: a reload
   * (rather than a router navigation) also resets every store this shell
   * preloaded, so nothing keeps polling behind the login page.
   */
  protected async logout(): Promise<void> {
    // Before anything that could fail: on a shared régie computer, the next
    // person must not be offered the previous one's unsaved entries.
    this.draftStorages.forEach((storage) => purgeAllDrafts(storage));
    announceLogout(this.sessionEnd);
    // Under an OIDC provider the server names the route ending its session
    // too: dropping our cookie alone would let the next click sign back in.
    let destination = '/login';
    try {
      destination = (await this.adminApi.logout()).urlDeconnexion ?? destination;
    } finally {
      window.location.assign(destination);
    }
  }
}
