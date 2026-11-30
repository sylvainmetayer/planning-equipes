import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  DOCUMENT,
  Injector,
  ViewEncapsulation,
  afterNextRender,
  computed,
  effect,
  inject,
  resource,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { EditionsApi } from '../../core/api/editions-api';
import { EditionStore } from '../../core/edition.store';
import { ConsignesStore } from '../../core/consignes.store';
import { errorText, retainedValue } from '../../core/resource-state';
import { SessionStore } from '../../core/session.store';
import { SolverJobService } from '../../core/solver-job.service';
import {
  CompteAccueil,
  LienEtat,
  buildJour,
  buildLignes,
  buildToday,
  isEmptyEdition,
  statutIcon,
  statutLabel,
  summarizeLignes,
} from './accueil';
import { bandeLabel, libelleDate } from '../../core/consigne-wording';
import { ScoreReadingPanel } from '../../shared/lecture-score';
import { PhaseEditionControl } from '../../shared/phase-edition-control';
import { VoirPlanningButton } from '../../shared/voir-planning-button';
import { entryOrder } from '../../shared/empty-state';
import { editionScopedKey } from '../../core/edition-courante';
import {
  defaultPanelStorage,
  readPanelCollapsed,
  writePanelCollapsed,
} from '../../core/panel-collapse';
import { FilAccueil } from './fil-accueil';

/** Folded state of « À traiter aujourd'hui »: a per-edition flag, nothing nominative. */
export const A_TRAITER_FOLDED_STORAGE_KEY = 'planning-equipes.accueil.aTraiterReplie';

/** The place of this page the bell lands on. */
const ANCHOR = 'a-traiter';

/**
 * « État de l'édition », the home screen (issue #485): the cycle of the
 * guide as a checklist, each line with its state, its figures and the screen
 * that moves it. One call, `GET /api/editions/courant/etat`; the states are
 * decided server-side so an assistant reading `consulter_edition` sees the same
 * thing as the organiser.
 *
 * Its form follows the phase the server judges on its own today: while
 * preparing, « À traiter aujourd'hui » then the checklist; during the event,
 * the day under way first — the line opening the mode jour J — and the
 * checklist folded; after it, the archive first. An edition with nothing
 * entered gets three ways to start instead of a checklist of empty steps.
 * « À traiter » is always drawn: the toolbar's bell lands on it (`/#a-traiter`),
 * and it carries the single feed of alerts, anomalies and messages.
 *
 * The screen only orders and words what it receives. Nothing is computed
 * here, and nothing is written: every action lives on the page each line
 * links to.
 */
@Component({
  selector: 'app-accueil-page',
  imports: [
    VoirPlanningButton,
    ScoreReadingPanel,
    FilAccueil,
    PhaseEditionControl,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    MatProgressBarModule,
    RouterLink,
  ],
  templateUrl: './accueil-page.html',
  styleUrl: './accueil-page.css',
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partial it was.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AccueilPage {
  private readonly editionsApi = inject(EditionsApi);
  private readonly editions = inject(EditionStore);
  private readonly jobs = inject(SolverJobService);
  private readonly consignes = inject(ConsignesStore);
  private readonly session = inject(SessionStore);
  /** What the page offers follows who reads it: nothing the server would refuse them. */
  protected readonly compte = computed<CompteAccueil>(() => ({
    admin: this.session.isAdmin(),
    lecteur: this.session.lectureSeule(),
  }));

  /** The consignes still to come or in force today (issue #4), worded for the banner; empty when none. */
  protected readonly consignesAVenir = computed(() => {
    const aujourdhui = this.consignes.aujourdhui();
    return this.consignes
      .consignes()
      .filter((consigne) => aujourdhui !== null && consigne.date >= aujourdhui)
      .sort((gauche, droite) => gauche.date.localeCompare(droite.date))
      .map((consigne) => ({
        date: consigne.date,
        libelleDate: libelleDate(consigne.date),
        bande: bandeLabel(consigne.fermetureDebut, consigne.fermetureFin),
        motif: consigne.motif,
      }));
  });

  private readonly etat = resource({ loader: () => this.editionsApi.etat() });
  /** Kept across a failed refresh: the checklist stays on screen behind the failure sentence. */
  protected readonly etatEdition = retainedValue(this.etat);
  protected readonly chargement = this.etat.isLoading;
  protected readonly erreur = errorText(this.etat);

  protected readonly lignes = computed(() => {
    const etat = this.etatEdition();
    return etat
      ? buildLignes(etat, this.coherenceReport(), this.editions.phase(), this.compte())
      : [];
  });
  protected readonly phase = computed(() => this.etatEdition()?.evenement.phase ?? 'PREPARATION');
  /** « Aujourd'hui — J5 · … », during the event only. */
  protected readonly jour = computed(() => {
    const etat = this.etatEdition();
    return etat ? buildJour(etat) : null;
  });
  /** Nothing entered at all: three ways to start rather than twelve steps « à faire ». */
  protected readonly vide = computed(() => {
    const etat = this.etatEdition();
    return etat !== null && isEmptyEdition(etat);
  });
  /** « Repartir d'une édition » needs another one to start from. */
  protected readonly autresEditions = computed(() => this.editions.autres().length > 0);
  /** An empty edition, read by someone who can fill it: « Démarrer » comes first, and the feed waits. */
  protected readonly showGetStarted = computed(() => this.vide() && !this.compte().lecteur);
  /** Folded during the event, where the day comes first; open otherwise. */
  private readonly checklistToggled = signal<boolean | null>(null);
  protected readonly checklistOpen = computed(
    () => this.checklistToggled() ?? this.phase() !== 'EVENEMENT',
  );
  protected readonly bilan = computed(() => summarizeLignes(this.lignes()));
  /** « À traiter aujourd'hui »: the subjects with something to say; the box is not drawn when empty. */
  protected readonly today = computed(() => {
    const etat = this.etatEdition();
    return etat ? buildToday(etat, this.compte()) : [];
  });

  /**
   * The checklist of the referential, read with the page: the feed lists its
   * anomalies and the checklist line counts their subjects. Identical
   * anomalies are merged into one subject.
   */
  private readonly coherence = resource({ loader: () => this.editionsApi.coherence() });
  protected readonly coherenceReport = retainedValue(this.coherence);
  protected readonly coherenceError = errorText(this.coherence);

  /** The order of the preparation, word for word as every empty screen says it. */
  protected readonly entryOrder = entryOrder();

  protected readonly statutLabel = statutLabel;
  protected readonly statutIcon = statutIcon;

  private readonly fragment = toSignal(inject(ActivatedRoute).fragment, { initialValue: null });
  private readonly document = inject(DOCUMENT);
  private readonly injector = inject(Injector);
  protected readonly fil = viewChild(FilAccueil);

  constructor() {
    // `/#a-traiter` from the bell: the router does not scroll to a fragment
    // here, so the page does, once what it names is drawn.
    effect(() => {
      const anchor = this.fragment();
      if (anchor === ANCHOR) {
        // A folded block cannot be scrolled to: a link naming it opens it.
        this.aTraiterFolded.set(false);
        afterNextRender(() => this.scrollTo(anchor), { injector: this.injector });
      }
    });
    // A phase gesture moves the freeze the checklist reads (its state and the
    // families it names): read the checklist again, not on the first known
    // value — the edition store landing after the page is not a gesture.
    let phaseSeen: string | undefined;
    effect(() => {
      const phase = this.editions.phase();
      if (phase === null) {
        return;
      }
      const seen = `${phase}|${this.editions.structureDebloquee()}`;
      if (phaseSeen !== undefined && phaseSeen !== seen) {
        untracked(() => this.etat.reload());
      }
      phaseSeen = seen;
    });
    // A solve started from anywhere (this browser or another) moves three
    // lines at once: refresh once it lands. Unregistered with the page.
    //
    // Both kinds, as the shell and the two other screens already do: an
    // incremental replan rewrites the plan and its score just the same, and
    // listening for `SOLVE` alone left the checklist stale until an F5 —
    // « Corriger après un changement » is precisely what a reader watching this
    // page launches from another tab.
    const destroyRef = inject(DestroyRef);
    for (const type of ['SOLVE', 'SOLVE_INCREMENTAL'] as const) {
      destroyRef.onDestroy(
        this.jobs.onResult(type, () => {
          this.etat.reload();
          // The referential's checklist reads the plan's staffing too.
          this.coherence.reload();
          this.fil()?.reload();
        }),
      );
    }
    void this.consignes.reload();
  }

  protected recharger(): void {
    this.etat.reload();
    this.coherence.reload();
    this.fil()?.reload();
    void this.consignes.reload();
  }

  /**
   * A line pointing at this very page: when its fragment is already the
   * address's, the effect above never runs — the page scrolls itself.
   */
  protected followOnPage(lien: LienEtat): void {
    const anchor = lien.fragment;
    if (lien.route !== '/' || !anchor || anchor !== this.fragment()) {
      return;
    }
    afterNextRender(() => this.scrollTo(anchor), { injector: this.injector });
  }

  private scrollTo(anchor: string): void {
    this.document.getElementById(anchor)?.scrollIntoView?.({ block: 'start' });
  }

  protected readonly aTraiterFolded = signal(
    readPanelCollapsed(defaultPanelStorage(), editionScopedKey(A_TRAITER_FOLDED_STORAGE_KEY)),
  );

  protected toggleATraiter(): void {
    const folded = !this.aTraiterFolded();
    this.aTraiterFolded.set(folded);
    writePanelCollapsed(
      defaultPanelStorage(),
      editionScopedKey(A_TRAITER_FOLDED_STORAGE_KEY),
      folded,
    );
  }

  protected toggleChecklist(): void {
    this.checklistToggled.set(!this.checklistOpen());
  }
}
