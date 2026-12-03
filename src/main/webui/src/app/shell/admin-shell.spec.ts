// The shell glue, which had no test at all: the polling lifecycle it owns, the
// navigation announcement, the drawer's `linkedSignal`, the folded-group glue
// on top of `nav-collapse`, the notification badge and the easter egg.
//
// `nav-collapse.ts` (5 tests) covers the pure set arithmetic; what is pinned
// here is the shell that calls it. The component is created — the template
// renders, since a `viewChild` and a `LiveAnnouncer` are involved — but nothing
// is asserted on the DOM.

import { LiveAnnouncer } from '@angular/cdk/a11y';
import { BreakpointObserver } from '@angular/cdk/layout';
import { Component, provideZonelessChangeDetection, signal } from '@angular/core';
import { BRANDING, BRANDING_NEUTRE } from '../core/branding';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Title } from '@angular/platform-browser';
import { NavigationEnd, Router, provideRouter } from '@angular/router';
import { Subject } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from '../core/api.service';
import { AdminApi } from '../core/api/admin-api';
import { EditionStore } from '../core/edition.store';
import { NotificationService } from '../core/notification.service';
import { PlanningResolutionStore } from '../core/planning-resolution.store';
import { SolverJobService } from '../core/solver-job.service';
import { UpdateCheckService } from '../core/update-check.service';
import {
  DRAFT_LIFETIME_MS,
  LOCAL_DRAFT_STORAGE,
  SESSION_DRAFT_STORAGE,
  writeDraft,
} from '../core/brouillon-formulaire';
import { memoryStorage } from '../core/testing/brouillon';
import { SESSION_END_BUS, SessionEndBus } from '../core/session-end';
import { AdminShell } from './admin-shell';
import { NavGroup } from './nav-groups';
import { GelInvitation } from '../core/gel-invitation';
import { KeyboardShortcutsService } from '../core/keyboard-shortcuts.service';
import { seedStore } from '../core/testing/seed-store';
import { DernieresAdresses } from '../core/dernieres-adresses';
import { EtatEditionStore } from '../core/etat-edition.store';
import { etatEditionVide } from '../core/testing/etat-edition';

const NAV_STORAGE_KEY = 'planning-equipes.nav.collapsedGroups';
const THEME_STORAGE_KEY = 'planning-equipes.theme';
const NEWS_STORAGE_KEY = 'planning-equipes.nouveautes.vues';

// A router navigation swaps the content but leaves the focus on the link
// that was clicked: without this a keyboard user tabs back through the
// whole drawer and a screen reader announces nothing at all.
async function navigate(): Promise<void> {
  const router = TestBed.inject(Router);
  (router.events as Subject<unknown>).next(new NavigationEnd(1, '/stands', '/stands'));
  // The announcement is queued in a microtask, so the router `title` is
  // already applied when it reads `Title.getTitle()`.
  await Promise.resolve();
  await Promise.resolve();
}

function pushAlert(read = false): void {
  const notifications = TestBed.inject(NotificationService);
  notifications.push('alert', 'Résolution impossible');
  if (read) {
    notifications.markAllRead();
  }
}

// `bubbles: true` matters: the listener sits on `document`, so an event
// dispatched on a field without bubbling would never reach it — and the
// "form fields are ignored" test below would pass without any guard.
function press(key: string, target?: HTMLElement): void {
  const event = new KeyboardEvent('keydown', { key, bubbles: true });
  (target ?? document).dispatchEvent(event);
}

/** The `auto` marker: the only thing separating "dark chosen" from "dark resolved". */
function autoMarker(fixture: ComponentFixture<AdminShell>): Element | null {
  return fixture.nativeElement.querySelector('.theme-auto-dot');
}

/** A `matchMedia` this test drives, standing in for the machine's setting. */
function stubMachineScheme(prefersDark: boolean) {
  const listeners = new Set<(event: MediaQueryListEvent) => void>();
  const media = {
    matches: prefersDark,
    addEventListener: (_type: string, listener: (event: MediaQueryListEvent) => void) =>
      listeners.add(listener),
    removeEventListener: (_type: string, listener: (event: MediaQueryListEvent) => void) =>
      listeners.delete(listener),
    emit(matches: boolean) {
      media.matches = matches;
      for (const listener of listeners) {
        listener({ matches } as MediaQueryListEvent);
      }
    },
  };
  vi.stubGlobal('matchMedia', () => media);
  return media;
}

@Component({ template: '' })
class PageVide {}

describe('AdminShell', () => {
  const handset = new Subject<{ matches: boolean }>();
  const breakpoints = { observe: vi.fn(() => handset.asObservable()) };
  const jobs = {
    start: vi.fn(),
    stop: vi.fn(),
    onResult: vi.fn(),
    file: () => [],
    activeJob: () => null,
    verification: () => null,
  };
  const announcer = { announce: vi.fn() };
  // `openDialogs` too: the global shortcuts (issue #314) ask MatDialog whether
  // something is already open before reacting to a single key press.
  const dialog = { open: vi.fn(), openDialogs: [] as unknown[] };
  const snackBar = { dismiss: vi.fn() };
  const api = { get: vi.fn() };
  const adminApi = { logout: vi.fn(), session: vi.fn() };
  /** The drafts' storages, the spec's own: the shell purges them. */
  let draftLocal: ReturnType<typeof memoryStorage>;
  let draftSession: ReturnType<typeof memoryStorage>;
  /** The logout bus between tabs, the spec's own: `elsewhere` plays another tab. */
  let busTarget: EventTarget;
  let announced: unknown[];
  const updates = { available: signal(null), check: vi.fn() };
  /**
   * Handlers the shell registers, by job type. Keyed rather than collapsed into
   * one: the shell used to subscribe to `SOLVE` alone, and a type-blind double
   * could not see it — the banner then stayed up for good after an incremental
   * solve, which is what shipped.
   */
  const onResultByType = new Map<string, () => void>();
  const gelOffer = vi.fn().mockResolvedValue(undefined);
  const unregisterResult = vi.fn();

  let fixture: ComponentFixture<AdminShell>;
  // The two stores the shell preloads are the real ones behind a mocked
  // `ApiService`: the shell renders `EditionActuelleBar` and
  // `DataStaleIndicator`, which read them, and a hand-written double would have
  // to be kept in step with both templates.
  let resolutionReload: ReturnType<typeof vi.spyOn>;
  let editionsReload: ReturnType<typeof vi.spyOn>;
  let etatReload: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    // jsdom implements no ResizeObserver, and the shell renders `ScrollHint`,
    // which uses one. Same stub as `scroll-hint.spec.ts`.
    vi.stubGlobal(
      'ResizeObserver',
      class {
        observe = vi.fn();
        // `unobserve` too: Angular Material calls it when a `mat-form-field`
        // is destroyed. A stub missing it does not fail here — it fails in
        // whichever spec runs next in the same worker, because `stubGlobal`
        // outlives the file that called it.
        unobserve = vi.fn();
        disconnect = vi.fn();
      },
    );
    localStorage.removeItem(NAV_STORAGE_KEY);
    localStorage.removeItem(THEME_STORAGE_KEY);
    localStorage.removeItem(NEWS_STORAGE_KEY);
    document.documentElement.style.colorScheme = '';
    for (const stub of [
      breakpoints.observe,
      jobs.start,
      jobs.stop,
      jobs.onResult,
      announcer.announce,
      dialog.open,
      snackBar.dismiss,
      adminApi.logout,
      adminApi.session,
      api.get,
      unregisterResult,
    ]) {
      stub.mockClear();
    }
    onResultByType.clear();
    jobs.onResult.mockImplementation((type: string, handler: () => void) => {
      onResultByType.set(type, handler);
      return unregisterResult;
    });
    adminApi.logout.mockResolvedValue({ urlDeconnexion: null });
    // No session read by default: nobody is an admin until a test says so.
    adminApi.session.mockRejectedValue(new Error('no session'));
    api.get.mockResolvedValue({});
    draftLocal = memoryStorage({ 'planning-equipes.editionId': 'ed-1' });
    draftSession = memoryStorage();
    busTarget = new EventTarget();
    announced = [];
    const bus: SessionEndBus = {
      channel: () =>
        Object.assign(busTarget, {
          postMessage: (data: unknown) => {
            announced.push(data);
          },
          close: () => undefined,
        }),
      storage: null,
      window: null,
    };
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: LOCAL_DRAFT_STORAGE, useValue: draftLocal },
        { provide: SESSION_DRAFT_STORAGE, useValue: draftSession },
        { provide: SESSION_END_BUS, useValue: bus },
        provideRouter([]),
        { provide: BreakpointObserver, useValue: breakpoints },
        { provide: SolverJobService, useValue: jobs },
        { provide: LiveAnnouncer, useValue: announcer },
        { provide: MatDialog, useValue: dialog },
        { provide: MatSnackBar, useValue: snackBar },
        { provide: ApiService, useValue: api },
        { provide: AdminApi, useValue: adminApi },
        // The shell renders `UpdateAvailableIndicator`, which would otherwise
        // ask GitHub whether a newer release exists on a tagged build.
        { provide: UpdateCheckService, useValue: updates },
        // A mascot is configured by default here: the Konami easter egg only
        // exists on a deployment that has one, and most of these tests are
        // about the sequence, not about the brand.
        { provide: BRANDING, useValue: { ...BRANDING_NEUTRE, mascotUrl: 'mascotte.png' } },
        // The freeze invitation writes to localStorage and opens a snack bar:
        // neither belongs to these tests, which only check that it is offered.
        { provide: GelInvitation, useValue: { offer: gelOffer } },
      ],
    });
    // Spied before the shell is built: it preloads them in its constructor.
    resolutionReload = vi
      .spyOn(TestBed.inject(PlanningResolutionStore), 'reload')
      .mockResolvedValue(undefined);
    editionsReload = vi.spyOn(TestBed.inject(EditionStore), 'reload').mockResolvedValue(undefined);
    etatReload = vi.spyOn(TestBed.inject(EtatEditionStore), 'reload').mockResolvedValue(undefined);
  });

  // The global stub outlives this file otherwise, and the next spec in the
  // same worker inherits a ResizeObserver that is not one.
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  afterEach(() => {
    localStorage.removeItem(NAV_STORAGE_KEY);
    localStorage.removeItem(THEME_STORAGE_KEY);
    localStorage.removeItem(NEWS_STORAGE_KEY);
    document.documentElement.style.colorScheme = '';
  });

  function createShell(): AdminShell {
    return createFixture().componentInstance;
  }

  function createFixture(): ComponentFixture<AdminShell> {
    fixture = TestBed.createComponent(AdminShell);
    TestBed.tick();
    fixture.detectChanges();
    return fixture;
  }

  describe('the polling lifecycle it owns', () => {
    // The job service is `providedIn: 'root'`, so it outlives this shell: a
    // session expiring (401 → /login destroys the shell) would otherwise leave
    // the loop polling forever, each tick redirecting again.
    it('starts the solver polling for the session', () => {
      createShell();

      expect(jobs.start).toHaveBeenCalledOnce();
      expect(jobs.stop).not.toHaveBeenCalled();
    });

    it('stops it with the shell, not with the page', () => {
      createShell();

      fixture.destroy();

      expect(jobs.stop).toHaveBeenCalledOnce();
    });

    // Loaded here rather than per-page so the mismatch banner and the
    // "Édition actuelle" strip are correct on every screen, including the ones
    // that never touch the reference stores.
    it('preloads the resolution state and the editions once, in the shell', () => {
      createShell();

      expect(resolutionReload).toHaveBeenCalledOnce();
      expect(editionsReload).toHaveBeenCalledOnce();
    });

    it('says which edition a deletion took from this tab, and where it now is', async () => {
      sessionStorage.setItem('planning-equipes.editionDisparue', 'Année 2026');
      const notify = vi
        .spyOn(TestBed.inject(NotificationService), 'notify')
        .mockImplementation(() => undefined);

      createShell();
      await Promise.resolve();

      expect(notify).toHaveBeenCalledOnce();
      expect(notify.mock.calls[0][0].message).toContain('Année 2026');
      expect(notify.mock.calls[0][0].lien?.route).toBe('/editions');
      expect(sessionStorage.getItem('planning-equipes.editionDisparue')).toBeNull();
    });

    it('points each menu entry at the last address of its screen in this tab', () => {
      const shell = createShell();
      TestBed.inject(DernieresAdresses).noter('/journee?date=2026-07-15&vue=stand', 'Planning');

      const router = TestBed.inject(Router);
      expect(router.serializeUrl(shell['ciblesMenu']()['/journee'])).toBe(
        '/journee?date=2026-07-15&vue=stand',
      );
      expect(router.serializeUrl(shell['ciblesMenu']()['/stands'])).toBe('/stands');
    });

    it('forgets the addresses of the tab with the session', () => {
      createShell();
      const adresses = TestBed.inject(DernieresAdresses);
      adresses.noter('/animateurs?q=martin', 'Animateurs');

      fixture.destroy();

      expect(adresses.recentes()).toEqual([]);
    });

    it('re-reads the resolution state after a full solve, wherever it was started', () => {
      createShell();
      resolutionReload.mockClear();

      onResultByType.get('SOLVE')?.();

      expect(resolutionReload).toHaveBeenCalledOnce();
    });

    it('offers the Calcul phase once a solve has landed', () => {
      createShell();
      gelOffer.mockClear();

      onResultByType.get('SOLVE')?.();

      expect(gelOffer).toHaveBeenCalledWith('resolution');
    });

    /**
     * An incremental replan writes `planning_resolution` exactly like a full
     * solve, so it clears the "reference data changed since the last solve"
     * banner just the same. The shell only listened for `SOLVE`, so a targeted
     * replan left that banner up until the next referential write or a page
     * reload — telling the operator their fresh plan was stale.
     */
    it('re-reads it after an incremental replan too, which also rewrites the resolution', () => {
      createShell();
      resolutionReload.mockClear();

      onResultByType.get('SOLVE_INCREMENTAL')?.();

      expect(resolutionReload).toHaveBeenCalledOnce();
    });

    it('unregisters both solve handlers with the shell', () => {
      createShell();

      fixture.destroy();

      expect(unregisterResult).toHaveBeenCalledTimes(2);
    });
  });

  describe('read-only follows the edition (#853)', () => {
    const annee2026 = { id: 'A', nom: 'Année 2026', active: true, creeLe: null };
    const bandeau = () =>
      (fixture.nativeElement as HTMLElement).querySelector('.lecture-seule-bandeau');
    const compte = () =>
      (fixture.nativeElement as HTMLElement)
        .querySelector('[aria-label^="Compte"]')
        ?.getAttribute('aria-label');

    async function signedIn(lectureSeule: boolean): Promise<void> {
      adminApi.session.mockResolvedValue({
        authentifie: true,
        nom: 'mixte@example.org',
        roles: ['lecteur', 'organisateur'],
        compteId: 'c1',
        lectureSeule,
      });
      createFixture();
      seedStore(TestBed.inject(EditionStore), 'courant', annee2026);
      await fixture.whenStable();
    }

    it('names the edition a lecteur reads, and the role in the account menu', async () => {
      await signedIn(true);
      expect(bandeau()?.textContent?.trim()).toBe(
        "Vous consultez « Année 2026 » en lecture seule : rien ne s'y modifie ni ne s'y calcule, et les commandes qui le feraient sont masquées.",
      );
      expect(compte()).toBe('Compte : mixte@example.org, Lecteur');
    });

    it('shows nothing of it in the edition the same account organises', async () => {
      await signedIn(false);
      expect(bandeau()).toBeNull();
      expect(compte()).toBe('Compte : mixte@example.org, Organisateur');
    });

    it('offers « Mon compte » on a wide screen too, not only in the phone menu', async () => {
      await signedIn(false);
      (fixture.nativeElement as HTMLElement)
        .querySelector<HTMLButtonElement>('[aria-label^="Compte"]')!
        .click();
      await fixture.whenStable();

      const lien = document.querySelector('a[href="/compte"]');
      expect(lien?.textContent).toContain('Mon compte');
      // `app-menu-narrow` hides an item from 600 px up.
      expect(lien?.classList.contains('app-menu-narrow')).toBe(false);
    });
  });

  describe('the search button', () => {
    it('opens the Ctrl+K palette, and says its shortcut', () => {
      const palette = vi
        .spyOn(TestBed.inject(KeyboardShortcutsService), 'togglePalette')
        .mockImplementation(() => undefined);
      createFixture();
      const bouton = (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
        'button.app-recherche',
      )!;
      // The name holds the visible text word for word, keycap included (WCAG 2.5.3).
      expect(bouton.getAttribute('aria-label')).toBe('Rechercher, Ctrl K');
      expect(bouton.textContent).toContain('Rechercher Ctrl K');
      expect(bouton.getAttribute('aria-keyshortcuts')).toContain('Control+K');
      bouton.click();
      expect(palette).toHaveBeenCalledOnce();
    });
  });

  describe('the band above the content', () => {
    const publiee = {
      id: 'A',
      nom: 'Année 2025',
      active: true,
      creeLe: null,
      phase: 'PUBLIEE' as const,
    };
    const bandeau = () =>
      (fixture.nativeElement as HTMLElement).querySelector('[data-bandeau="structure-debloquee"]');

    it('says an unblocked structure with its Refiger, and nothing outside Publiée', async () => {
      const store = TestBed.inject(EditionStore);
      createFixture();
      seedStore(store, 'courant', publiee);
      await fixture.whenStable();
      expect(bandeau()).toBeNull();

      seedStore(store, 'courant', { ...publiee, structureDebloquee: true });
      await fixture.whenStable();
      expect(bandeau()?.textContent).toContain('Structure débloquée');
      expect(bandeau()?.textContent).toContain('Refiger');

      seedStore(store, 'courant', { ...publiee, phase: 'CALCUL', structureDebloquee: true });
      await fixture.whenStable();
      expect(bandeau()).toBeNull();
    });

    // One landmark a screen reader jumps to: the bar, and the band with it.
    it('is part of the page banner, with the bar', async () => {
      const store = TestBed.inject(EditionStore);
      createFixture();
      seedStore(store, 'courant', { ...publiee, structureDebloquee: true });
      await fixture.whenStable();

      const header = bandeau()!.closest('header')!;
      expect(header).not.toBeNull();
      expect(header.querySelector('mat-toolbar')).not.toBeNull();
      expect(header.closest('main, nav, mat-sidenav-container')).toBeNull();
    });
  });

  describe('the help button', () => {
    /** Where the toolbar's « ? » leads once `url` is on screen. */
    async function helpHref(url: string): Promise<string | null> {
      const router = TestBed.inject(Router);
      router.resetConfig([
        { path: 'stands', component: PageVide, data: { aide: 'donnees' } },
        {
          path: 'parametres',
          component: PageVide,
          data: { aide: 'configuration-solveur', aideOnglets: { mcp: 'assistant-mcp' } },
        },
        { path: 'sans-cle', component: PageVide },
      ]);
      const shell = createFixture();
      await router.navigateByUrl(url);
      shell.detectChanges();
      return (
        (shell.nativeElement as HTMLElement)
          .querySelector('mat-toolbar a[aria-label="Aide"]')
          ?.getAttribute('href') ?? null
      );
    }

    it('opens the guide at the section of the screen on display', async () => {
      expect(await helpHref('/stands')).toBe('/aide#donnees');
    });

    it('prefers the section of the tab on display when the route names one', async () => {
      expect(await helpHref('/parametres?onglet=mcp')).toBe('/aide#assistant-mcp');
      expect(await helpHref('/parametres?onglet=edition')).toBe('/aide#configuration-solveur');
    });

    it('opens the whole guide on a screen that names no section', async () => {
      expect(await helpHref('/sans-cle')).toBe('/aide');
    });
  });

  describe('announcing a navigation', () => {
    it('announces the page name, stripped of the application suffix', async () => {
      TestBed.inject(Title).setTitle('Stands — Planning Équipes');
      createShell();

      await navigate();

      expect(announcer.announce).toHaveBeenCalledExactlyOnceWith('Stands', 'polite');
    });

    it('announces nothing when the page carries no title', async () => {
      TestBed.inject(Title).setTitle('— Planning Équipes');
      createShell();

      await navigate();

      expect(announcer.announce).not.toHaveBeenCalled();
    });

    it('announces nothing before any navigation has happened', () => {
      TestBed.inject(Title).setTitle('Stands — Planning Équipes');
      createShell();

      expect(announcer.announce).not.toHaveBeenCalled();
    });

    it('stops announcing once the shell is destroyed', async () => {
      TestBed.inject(Title).setTitle('Stands — Planning Équipes');
      createShell();

      fixture.destroy();
      await navigate();

      expect(announcer.announce).not.toHaveBeenCalled();
    });
  });

  describe('the drawer', () => {
    // Read right after the change: the sidenav's own transition end, which
    // jsdom fires whenever it likes, is not what is under test.
    it('says on its button whether it is open, and which panel it opens', () => {
      const shell = createShell();
      const bouton = (fixture.nativeElement as HTMLElement).querySelector(
        'button[aria-controls="app-drawer"]',
      )!;
      expect(bouton.getAttribute('aria-expanded')).toBe('true');
      expect((fixture.nativeElement as HTMLElement).querySelector('#app-drawer')).not.toBeNull();

      shell['toggleDrawer']();
      fixture.detectChanges();

      expect(bouton.getAttribute('aria-expanded')).toBe('false');
    });

    it('docks on a large screen and overlays on a small one', () => {
      const shell = createShell();

      expect(shell['drawerMode']()).toBe('side');
      expect(shell['drawerOpen']()).toBe(true);

      handset.next({ matches: true });
      TestBed.tick();

      expect(shell['drawerMode']()).toBe('over');
      expect(shell['drawerOpen']()).toBe(false);
    });

    // `linkedSignal`, not an `effect` writing a signal: derived until written,
    // and reset by the next breakpoint change.
    it('stays user-controllable, and is reset by the next breakpoint change', () => {
      const shell = createShell();

      shell['toggleDrawer']();
      expect(shell['drawerOpen']()).toBe(false);

      handset.next({ matches: true });
      TestBed.tick();
      expect(shell['drawerOpen']()).toBe(false);

      handset.next({ matches: false });
      TestBed.tick();
      expect(shell['drawerOpen']()).toBe(true);
    });

    /*
     * Material lays a snackbar out full width on a handset and renders it in
     * the CDK overlay, a top-layer popover: it then sits over the last links of
     * the open drawer and eats the taps meant for them — the menu opens, the
     * link does nothing, the page stays put. Opening the menu clears it; the
     * message itself is kept on the Notifications page.
     */
    it('clears the notification snackbar when it opens over the page', () => {
      const shell = createShell();
      handset.next({ matches: true });
      TestBed.tick();
      expect(snackBar.dismiss).not.toHaveBeenCalled();

      shell['toggleDrawer']();
      TestBed.tick();

      expect(shell['drawerOpen']()).toBe(true);
      expect(snackBar.dismiss).toHaveBeenCalled();
    });

    // A docked drawer takes its own room instead of overlaying the page: the
    // snackbar covers nothing, and dismissing it would drop a message the user
    // never had the chance to read.
    it('leaves the snackbar alone while the drawer is docked', () => {
      const shell = createShell();

      expect(shell['drawerOpen']()).toBe(true);
      expect(snackBar.dismiss).not.toHaveBeenCalled();
    });

    it('closes itself after navigating on a small screen', () => {
      const shell = createShell();
      handset.next({ matches: true });
      TestBed.tick();
      shell['drawerOpen'].set(true);

      shell['onNavigate']();

      expect(shell['drawerOpen']()).toBe(false);
    });

    it('stays open after navigating on a large screen', () => {
      const shell = createShell();

      shell['onNavigate']();

      expect(shell['drawerOpen']()).toBe(true);
    });
  });

  describe('the folded navigation groups', () => {
    // Préparer, Diffuser, Administrer: an entry that is one page has nothing to fold.
    it('folds only the entries gathering several pages', () => {
      const shell = createShell();

      expect(shell['foldableGroups'].map((group: NavGroup) => group.id)).toEqual([
        'preparer',
        'diffuser',
        'administrer',
      ]);
    });

    it('starts with every group open', () => {
      const shell = createShell();

      expect(shell['collapsedGroups']().size).toBe(0);
      expect(shell['allCollapsed']()).toBe(false);
      expect(shell['isCollapsed'](shell['foldableGroups'][0])).toBe(false);
    });

    it('folds and unfolds one group, and remembers it across visits', () => {
      const shell = createShell();
      const group = shell['foldableGroups'][0];

      shell['toggleGroup'](group);
      expect(shell['isCollapsed'](group)).toBe(true);
      expect(JSON.parse(localStorage.getItem(NAV_STORAGE_KEY) ?? '[]')).toEqual([group.id]);

      shell['toggleGroup'](group);
      expect(shell['isCollapsed'](group)).toBe(false);
      expect(JSON.parse(localStorage.getItem(NAV_STORAGE_KEY) ?? '[]')).toEqual([]);
    });

    // Stored by stable group id, not by title: the titles are translated, and
    // a language switch must not silently unfold everything.
    it('reads back the folded groups written by a previous visit', () => {
      localStorage.setItem(NAV_STORAGE_KEY, JSON.stringify(['preparer']));

      const shell = createShell();

      expect(shell['collapsedGroups']()).toEqual(new Set(['preparer']));
    });

    it('folds every group at once, and unfolds them all on the second press', () => {
      const shell = createShell();

      shell['toggleAllGroups']();
      expect(shell['allCollapsed']()).toBe(true);
      expect(shell['collapsedGroups']().size).toBe(shell['foldableGroups'].length);

      shell['toggleAllGroups']();
      expect(shell['allCollapsed']()).toBe(false);
      expect(shell['collapsedGroups']().size).toBe(0);
    });

    // One group still open means the control must still read "fold them all",
    // however many of the others are already folded.
    it('is not "all folded" while a single group is still open', () => {
      const shell = createShell();
      for (const group of shell['foldableGroups'].slice(0, -1)) {
        shell['toggleGroup'](group);
      }

      expect(shell['allCollapsed']()).toBe(false);

      shell['toggleAllGroups']();

      expect(shell['allCollapsed']()).toBe(true);
      expect(shell['collapsedGroups']().size).toBe(shell['foldableGroups'].length);
    });

    it('persists the fold-all as well', () => {
      const shell = createShell();

      shell['toggleAllGroups']();

      expect(JSON.parse(localStorage.getItem(NAV_STORAGE_KEY) ?? '[]')).toHaveLength(
        shell['foldableGroups'].length,
      );
    });
  });

  describe('the step marks (#813)', () => {
    const etatPlanning = etatEditionVide({
      referentiels: {
        stands: 3,
        animateurs: 12,
        creneaux: 8,
        typologiesOrphelines: 0,
        statut: 'FAIT',
      },
      resolution: { ...etatEditionVide().resolution, resolue: true },
      relecture: { journees: 14, journeesValidees: 3, statut: 'INFO' },
    });
    const racine = () => fixture.nativeElement as HTMLElement;
    const lienPlanning = () =>
      Array.from(racine().querySelectorAll<HTMLElement>('.app-drawer a')).find((lien) =>
        lien.textContent!.includes('Planning'),
      )!;

    it('reads the checklist state on arrival, and again once a solve lands', () => {
      createShell();
      expect(etatReload).toHaveBeenCalledOnce();

      onResultByType.get('SOLVE_INCREMENTAL')?.();

      expect(etatReload).toHaveBeenCalledTimes(2);
    });

    it('marks the five entries, the name of each saying its state whole', async () => {
      createFixture();
      seedStore(TestBed.inject(EtatEditionStore), 'etat', etatPlanning);
      await fixture.whenStable();

      expect(racine().querySelectorAll('.nav-pastille')).toHaveLength(5);
      expect(lienPlanning().textContent).toContain('3/14 relues');
      // What a screen reader names the link: its text, the hidden parts left out.
      const lu = lienPlanning().cloneNode(true) as HTMLElement;
      lu.querySelectorAll('[aria-hidden="true"]').forEach((cache) => cache.remove());
      expect(lu.textContent!.replace(/\s+/g, ' ').trim()).toBe(
        'Planning, en cours, 3 journée(s) relue(s) sur 14',
      );
      // Préparer folded keeps its mark: it sits on the heading, not in the sub-pages.
      const preparer = racine().querySelector('button[aria-controls="nav-group-preparer"]')!;
      expect(preparer.querySelector('[data-pastille="fait"]')).not.toBeNull();
    });

    it('moves without a reload when the state is read again', async () => {
      createFixture();
      const store = TestBed.inject(EtatEditionStore);
      seedStore(store, 'etat', etatPlanning);
      await fixture.whenStable();

      seedStore(store, 'etat', {
        ...etatPlanning,
        relecture: { journees: 14, journeesValidees: 14, statut: 'FAIT' },
      });
      await fixture.whenStable();

      expect(lienPlanning().querySelector('[data-pastille="fait"]')).not.toBeNull();
    });

    it('shows a lecteur the same marks', async () => {
      adminApi.session.mockResolvedValue({
        authentifie: true,
        nom: 'lecteur@example.org',
        roles: ['lecteur'],
        compteId: 'c1',
        lectureSeule: true,
      });
      createFixture();
      seedStore(TestBed.inject(EtatEditionStore), 'etat', etatPlanning);
      await fixture.whenStable();

      expect(racine().querySelectorAll('.nav-pastille')).toHaveLength(5);
    });
  });

  describe('the one menu', () => {
    const paths = (groups: NavGroup[]): string[] =>
      groups.flatMap((group) => group.links.map((link) => link.path));

    const rendered = (fixture: ComponentFixture<AdminShell>): (string | null)[] =>
      Array.from(
        (fixture.nativeElement as HTMLElement).querySelectorAll('nav a[mat-list-item]'),
      ).map((anchor) => anchor.getAttribute('href'));

    // #709: no mode hides a step of the cycle any more; the drawer is the
    // same for everybody, and a screen that is rare goes down its entry.
    it('renders every page of every entry, with no mode toggle', () => {
      const fixture = createFixture();
      const shell = fixture.componentInstance;

      expect(rendered(fixture)).toEqual(paths(shell['visibleGroups']()));
      expect(fixture.nativeElement.textContent).not.toContain('Menu simple');
      expect(fixture.nativeElement.textContent).not.toContain('Menu avancé');
    });

    // Q48: nine entries, each a link of its own or a heading over its pages.
    it('draws nine entries: a link for a page of its own, a fold button over several', () => {
      const fixture = createFixture();
      const nav = (fixture.nativeElement as HTMLElement).querySelector('nav');
      const headers = Array.from(nav?.querySelectorAll('button.nav-group-header') ?? []);
      const topLinks = Array.from(
        nav?.querySelectorAll('.nav-entries > .nav-entry a[mat-list-item]') ?? [],
      );

      expect(headers.length + topLinks.length).toBe(9);
      // One landmark: the list inside the <nav> must not announce a second one.
      expect(nav?.querySelectorAll('[role="navigation"]').length).toBe(0);
      expect(headers.map((header) => header.textContent?.trim())).toEqual([
        expect.stringContaining('Préparer'),
        expect.stringContaining('Diffuser'),
        expect.stringContaining('Administrer'),
      ]);
      for (const header of headers) {
        const controlled = nav?.querySelector(`#${header.getAttribute('aria-controls')}`);
        expect(controlled?.getAttribute('role')).toBe('group');
        expect(header.getAttribute('aria-expanded')).toBe('true');
      }
    });

    // The server refuses Débogage to anyone but an admin: neither the drawer
    // nor the palette offers it to them.
    it('hides Débogage and the requests of a person from anyone but an admin', () => {
      expect(rendered(createFixture())).not.toContain('/debug');
      expect(rendered(createFixture())).not.toContain('/demande-personne');
    });

    it('lists Débogage under Administrer for an admin', async () => {
      adminApi.session.mockResolvedValue({ authentifie: true, roles: ['admin'] });
      const fixture = createFixture();
      await fixture.whenStable();
      fixture.detectChanges();

      const administrer = (fixture.nativeElement as HTMLElement).querySelector(
        '#nav-group-administrer',
      );
      expect(
        Array.from(administrer?.querySelectorAll('a') ?? []).map((a) => a.getAttribute('href')),
      ).toEqual(['/parametres', '/editions', '/mesures', '/demande-personne', '/debug']);
    });

    it('lists the legal pages and the news at the foot of the menu, not in a group', () => {
      const fixture = createFixture();
      const pied = (fixture.nativeElement as HTMLElement).querySelector('.nav-footer');
      const liens = Array.from(pied?.querySelectorAll('a') ?? []).map((a) =>
        a.getAttribute('href'),
      );

      expect(liens).toEqual([
        '/nouveautes',
        '/mentions-legales',
        '/politique-confidentialite',
        '/conditions-utilisation',
        '/declaration-accessibilite',
      ]);
    });

    it('marks the foot link of the page on screen, as the group entries do', async () => {
      const router = TestBed.inject(Router);
      router.resetConfig([{ path: '**', children: [] }]);
      const fixture = createFixture();

      await router.navigateByUrl('/declaration-accessibilite');
      fixture.detectChanges();

      const pied = (fixture.nativeElement as HTMLElement).querySelector('.nav-footer');
      const courants = Array.from(pied?.querySelectorAll('a[aria-current="page"]') ?? []).map((a) =>
        a.getAttribute('href'),
      );
      expect(courants).toEqual(['/declaration-accessibilite']);
    });
  });

  describe('the news marker (#706)', () => {
    const marker = (fixture: ComponentFixture<AdminShell>): Element | null =>
      (fixture.nativeElement as HTMLElement).querySelector('.nav-news-marker');
    const dot = (fixture: ComponentFixture<AdminShell>): Element | null =>
      (fixture.nativeElement as HTMLElement).querySelector('.nav-footer .nav-news-dot');

    it('stays off on a first visit, and records the running version', () => {
      const fixture = createFixture();

      expect(marker(fixture)).toBeNull();
      expect(dot(fixture)).toBeNull();
      expect(localStorage.getItem(NEWS_STORAGE_KEY)).not.toBeNull();
    });

    // The foot of the menu, always in sight, says it.
    it('marks the news link at the foot of the menu', () => {
      localStorage.setItem(NEWS_STORAGE_KEY, 'une-version-precedente');

      const fixture = createFixture();

      expect(dot(fixture)?.closest('a')?.getAttribute('href')).toBe('/nouveautes');
      expect(dot(fixture)?.closest('a')?.textContent).toContain('(non lues)');
    });

    it('marks the foot news link as the page on screen once the news are open', async () => {
      const router = TestBed.inject(Router);
      router.resetConfig([{ path: '**', children: [] }]);
      const fixture = createFixture();

      await router.navigateByUrl('/nouveautes');
      fixture.detectChanges();

      const pied = (fixture.nativeElement as HTMLElement).querySelector('.nav-footer');
      expect(pied?.querySelector('a[aria-current="page"]')?.getAttribute('href')).toBe(
        '/nouveautes',
      );
    });
  });

  describe('the notification badge', () => {
    it('shows the unread count when nothing is an alert', () => {
      const shell = createShell();
      TestBed.inject(NotificationService).push('info', 'Résolution terminée');

      expect(shell['hasUnreadAlert']()).toBe(false);
      expect(shell['notificationBadgeContent']()).toBe('1');
      expect(shell['notificationBadgeDescription']()).toContain('1');
    });

    // The count is replaced, not merely coloured: a warning glyph is what makes
    // an alert readable at a glance in the drawer.
    it('replaces the count with a warning glyph on an unread alert', () => {
      const shell = createShell();
      pushAlert();

      expect(shell['hasUnreadAlert']()).toBe(true);
      expect(shell['notificationBadgeContent']()).toBe('⚠');
      expect(shell['notificationBadgeDescription']()).toContain('Alerte');
    });

    /** Already on `/#a-traiter`, the router goes nowhere: the shell scrolls the section back itself. */
    it('scrolls back to « À traiter » when the bell is pressed from there', async () => {
      const fixture = createFixture();
      const section = document.createElement('section');
      section.id = 'a-traiter';
      section.scrollIntoView = vi.fn();
      document.body.appendChild(section);
      try {
        const bell = (fixture.nativeElement as HTMLElement).querySelector<HTMLAnchorElement>(
          'a.notifications-toggle',
        )!;
        bell.click();
        await fixture.whenStable();
        expect(TestBed.inject(Router).url).toBe('/#a-traiter');
        expect(section.scrollIntoView).not.toHaveBeenCalled();

        bell.click();

        expect(section.scrollIntoView).toHaveBeenCalledOnce();
      } finally {
        section.remove();
        await TestBed.inject(Router).navigateByUrl('/');
      }
    });

    /** The feed's filters keep the fragment: the bell from `/?type=…#a-traiter` must scroll too. */
    it('scrolls back to « À traiter » when the bell is pressed from a filtered feed', async () => {
      const fixture = createFixture();
      const section = document.createElement('section');
      section.id = 'a-traiter';
      section.scrollIntoView = vi.fn();
      document.body.appendChild(section);
      try {
        await TestBed.inject(Router).navigateByUrl('/?type=alertes#a-traiter');
        const bell = (fixture.nativeElement as HTMLElement).querySelector<HTMLAnchorElement>(
          'a.notifications-toggle',
        )!;
        bell.click();

        expect(section.scrollIntoView).toHaveBeenCalledOnce();
      } finally {
        section.remove();
        await TestBed.inject(Router).navigateByUrl('/');
      }
    });

    it('goes back to the count once the alert has been read', () => {
      const shell = createShell();
      pushAlert(true);

      expect(shell['hasUnreadAlert']()).toBe(false);
      expect(shell['notificationBadgeContent']()).toBe('0');
    });
  });

  describe('the Konami easter egg', () => {
    const SEQUENCE = [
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

    it('summons the mascot on the full sequence', () => {
      createShell();

      SEQUENCE.forEach((key) => press(key));

      expect(dialog.open).toHaveBeenCalledOnce();
    });

    // A deployment with no mascot has nothing to show, and an empty dialog is
    // worse than none: the listener is never even registered.
    it('summons nothing when the deployment configured no mascot', () => {
      TestBed.resetTestingModule();
      TestBed.configureTestingModule({
        providers: [
          provideZonelessChangeDetection(),
          provideRouter([]),
          { provide: BreakpointObserver, useValue: breakpoints },
          { provide: SolverJobService, useValue: jobs },
          { provide: LiveAnnouncer, useValue: announcer },
          { provide: MatDialog, useValue: dialog },
          { provide: MatSnackBar, useValue: snackBar },
          { provide: ApiService, useValue: api },
          { provide: AdminApi, useValue: adminApi },
          { provide: UpdateCheckService, useValue: updates },
          { provide: BRANDING, useValue: BRANDING_NEUTRE },
        ],
      });
      vi.spyOn(TestBed.inject(PlanningResolutionStore), 'reload').mockResolvedValue(undefined);
      vi.spyOn(TestBed.inject(EditionStore), 'reload').mockResolvedValue(undefined);
      createShell();

      SEQUENCE.forEach((key) => press(key));

      expect(dialog.open).not.toHaveBeenCalled();
    });

    it('summons nothing on a partial sequence', () => {
      createShell();

      SEQUENCE.slice(0, -1).forEach((key) => press(key));

      expect(dialog.open).not.toHaveBeenCalled();
    });

    it('restarts from the first key rather than giving up on a wrong one', () => {
      createShell();

      press('ArrowDown');
      SEQUENCE.forEach((key) => press(key));

      expect(dialog.open).toHaveBeenCalledOnce();
    });

    // The subtle case, and the one a naive `position = 0` gets wrong: the key
    // that breaks the sequence is itself its first key, so it must count as a
    // restart rather than be thrown away.
    it('counts a wrong key that opens the sequence as the new first key', () => {
      createShell();

      press('ArrowUp');
      press('ArrowUp');
      SEQUENCE.forEach((key) => press(key));

      expect(dialog.open).toHaveBeenCalledOnce();
    });

    it('accepts the final keys whatever their case', () => {
      createShell();

      SEQUENCE.slice(0, -2).forEach((key) => press(key));
      press('B');
      press('A');

      expect(dialog.open).toHaveBeenCalledOnce();
    });

    // Nothing is buffered and form fields are ignored: typing "…ba" in a text
    // input must not pop a mascot over the form.
    it('ignores keystrokes aimed at a form field', () => {
      createShell();
      const input = document.createElement('input');
      document.body.appendChild(input);

      SEQUENCE.forEach((key) => press(key, input));

      expect(dialog.open).not.toHaveBeenCalled();
      input.remove();
    });

    it('stops listening once the shell is destroyed', () => {
      createShell();
      fixture.destroy();

      SEQUENCE.forEach((key) => press(key));

      expect(dialog.open).not.toHaveBeenCalled();
    });
  });

  describe('the navigation itself', () => {
    it('lists every group with a stable id and at least one link', () => {
      const shell = createShell();

      expect(shell['navGroups'].length).toBeGreaterThan(0);
      for (const group of shell['navGroups']) {
        expect(group.id).not.toBe('');
        expect(group.links.length).toBeGreaterThan(0);
      }
    });

    it('gives every group a distinct id, or folding one would fold another', () => {
      const shell = createShell();

      const ids = shell['navGroups'].map((group) => group.id);
      expect(new Set(ids).size).toBe(ids.length);
    });

    it('routes every internal link to a distinct path', () => {
      const shell = createShell();

      const paths = shell['navGroups'].flatMap((group) => group.links.map((link) => link.path));
      expect(new Set(paths).size).toBe(paths.length);
    });
  });

  // The resolution logic lives in `theme-preference.ts` and `theme.service.ts`;
  // what is pinned here is the toolbar button on top of them — a control with
  // three states, whose whole accessibility rests on saying which one it is in.
  describe('the colour-scheme button', () => {
    // The icon names the scheme actually painted, in all three states: jsdom
    // asks for no dark, so `système` resolves to light and shows the same moon
    // as an explicit light — the marker below is what separates them.
    it('cycles système → clair → sombre and says so', () => {
      const shell = createShell();

      expect(shell['themeIcon']()).toBe('light_mode');
      expect(shell['themeLabel']()).toContain('automatique');
      expect(autoMarker(fixture)).not.toBeNull();

      shell['toggleTheme']();
      TestBed.tick();
      expect(shell['themeIcon']()).toBe('light_mode');
      expect(shell['themeLabel']()).toContain('clair');
      expect(autoMarker(fixture)).toBeNull();

      shell['toggleTheme']();
      TestBed.tick();
      expect(shell['themeIcon']()).toBe('dark_mode');
      expect(shell['themeLabel']()).toContain('sombre');
      expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe('dark');
      expect(autoMarker(fixture)).toBeNull();

      shell['toggleTheme']();
      TestBed.tick();
      expect(shell['themeIcon']()).toBe('light_mode');
      expect(autoMarker(fixture)).not.toBeNull();
    });

    // Why `ThemeService` listens to the media query at all: under `système`,
    // sunset flips the machine and `color-scheme: light dark` repaints on its
    // own. An icon frozen on the scheme of an hour ago would then show a sun
    // over a dark screen.
    it('follows the machine turning dark while staying on système', () => {
      const media = stubMachineScheme(false);
      const shell = createShell();

      expect(shell['themeIcon']()).toBe('light_mode');

      media.emit(true);
      TestBed.tick();

      expect(shell['themeIcon']()).toBe('dark_mode');
      expect(shell['themeLabel']()).toContain('automatique');
      expect(autoMarker(fixture)).not.toBeNull();
    });

    // An explicit choice outranks the machine, so the icon must not move.
    it('ignores the machine once a scheme has been chosen', () => {
      const media = stubMachineScheme(false);
      const shell = createShell();
      shell['toggleTheme']();
      TestBed.tick();

      media.emit(true);
      TestBed.tick();

      expect(shell['themeIcon']()).toBe('light_mode');
      expect(autoMarker(fixture)).toBeNull();
    });

    // The button's own accessible name changes under the focus, and a name
    // that changes under the focus is not re-read: without the announcement a
    // screen-reader user presses the button and hears nothing at all.
    it('announces the new scheme', () => {
      const shell = createShell();

      shell['toggleTheme']();

      expect(announcer.announce).toHaveBeenCalledWith(expect.stringContaining('clair'), 'polite');
    });
  });

  describe('logging out', () => {
    // A reload rather than a router navigation: it also resets every store the
    // shell preloaded, so nothing keeps polling behind the login page.
    it('drops the session cookie, then leaves for /login', async () => {
      const assign = vi.fn();
      vi.spyOn(window, 'location', 'get').mockReturnValue({ ...window.location, assign });
      const shell = createShell();

      await shell['logout']();

      expect(adminApi.logout).toHaveBeenCalledOnce();
      expect(assign).toHaveBeenCalledExactlyOnceWith('/login');
      vi.restoreAllMocks();
    });

    // The régie's shared computer: the next person reads nothing of the
    // previous one — no draft, no message naming somebody, in any storage.
    it('leaves no name, first name nor birth date in the browser after the logout', async () => {
      vi.spyOn(window, 'location', 'get').mockReturnValue({ ...window.location, assign: vi.fn() });
      localStorage.setItem(
        'planning-equipes.notifications.ed-2025',
        JSON.stringify([{ title: 'Jeanne Martin est marquée absente' }]),
      );
      const shell = createShell();
      TestBed.inject(NotificationService).notify({
        title: 'Jeanne Martin est marquée absente',
        titreJournal: 'A7 est marqué absent',
        silent: true,
      });
      writeDraft(draftLocal, 'planning-equipes.brouillon.stand.ed-1#s1', { nom: 'Martin' }, null);
      writeDraft(
        draftSession,
        'planning-equipes.brouillon.animateur.ed-1#A7',
        { nom: 'Martin', prenom: 'Jeanne', dateNaissance: '2009-04-02' },
        null,
      );

      await shell['logout']();

      const kept = [
        JSON.stringify({ ...localStorage }),
        JSON.stringify({ ...sessionStorage }),
        JSON.stringify([...draftLocal.entries]),
        JSON.stringify([...draftSession.entries]),
      ].join();
      for (const personal of ['Martin', 'Jeanne', '2009-04-02']) {
        expect(kept).not.toContain(personal);
      }
      vi.restoreAllMocks();
    });

    it('empties the log when another tab logs out', () => {
      createShell();
      const notifications = TestBed.inject(NotificationService);
      notifications.push('info', 'A7 est marqué absent');

      busTarget.dispatchEvent(new MessageEvent('message', { data: 'logout' }));

      expect(notifications.notifications()).toEqual([]);
    });

    // Leaving the user stuck on a shell whose session is already gone would be
    // worse than leaving anyway.
    it('leaves even when the server refuses the logout', async () => {
      const assign = vi.fn();
      vi.spyOn(window, 'location', 'get').mockReturnValue({ ...window.location, assign });
      adminApi.logout.mockRejectedValue(new Error('Serveur indisponible.'));
      const shell = createShell();

      await expect(shell['logout']()).rejects.toThrow();

      expect(assign).toHaveBeenCalledExactlyOnceWith('/login');
      vi.restoreAllMocks();
    });
  });
  function storages() {
    return { local: draftLocal, session: draftSession };
  }

  describe('the drafts of the long forms', () => {
    it('drops the expired ones when the shell starts, and keeps the others', () => {
      const { local, session } = storages();
      const old = new Date(Date.now() - DRAFT_LIFETIME_MS - 60_000);
      writeDraft(local, 'planning-equipes.brouillon.stand.ed-1#s1', {}, null, old);
      writeDraft(local, 'planning-equipes.brouillon.stand.ed-1#s2', {}, null);
      writeDraft(session, 'planning-equipes.brouillon.animateur.ed-1#a1', {}, null, old);

      createShell();

      expect([...local.entries.keys()].sort((a, b) => a.localeCompare(b))).toEqual([
        'planning-equipes.brouillon.stand.ed-1#s2',
        'planning-equipes.editionId',
      ]);
      expect(session).toHaveLength(0);
    });

    // A shared régie computer: the next person must not be offered the
    // previous one's entries — nor, for a fiche animateur, read them.
    it('drops every one of them at logout, whatever the edition', async () => {
      const assign = vi.fn();
      vi.spyOn(window, 'location', 'get').mockReturnValue({ ...window.location, assign });
      const { local, session } = storages();
      const shell = createShell();
      writeDraft(local, 'planning-equipes.brouillon.consigne.ed-2#nouveau', {}, null);
      writeDraft(session, 'planning-equipes.brouillon.animateur.ed-1#a1', {}, null);

      await shell['logout']();

      expect([...local.entries.keys()]).toEqual(['planning-equipes.editionId']);
      expect(session).toHaveLength(0);
      expect(announced).toEqual(['logout']);
      vi.restoreAllMocks();
    });

    // The other tab's sessionStorage is out of the logging-out tab's reach:
    // the fiche animateur draft there goes when the announcement arrives.
    it('drops the session drafts of this tab when another tab logs out', () => {
      const { local, session } = storages();
      createShell();
      writeDraft(session, 'planning-equipes.brouillon.animateur.ed-1#a1', {}, null);
      writeDraft(local, 'planning-equipes.brouillon.stand.ed-1#s1', {}, null);

      busTarget.dispatchEvent(new MessageEvent('message', { data: 'logout' }));

      expect(session).toHaveLength(0);
      expect(local.entries.has('planning-equipes.brouillon.stand.ed-1#s1')).toBe(true);
    });
  });
});
