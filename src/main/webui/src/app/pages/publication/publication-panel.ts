import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  OnInit,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { PlanningApi } from '../../core/api/planning-api';
import { errorPrefix } from '../../core/error-message';
import { intlLocale } from '../../core/locale';
import {
  ApercuPublication,
  DestinatairePublication,
  PlannedPublicationView,
  ProgressionPublication,
  RapportPublication,
} from '../../core/models';
import {
  libelleDernierePublication,
  libellePublier,
  plannedSentence,
  raisonIndisponible,
  resumePublication,
} from '../../core/publication';
import { SolverJobService } from '../../core/solver-job.service';
import {
  consumeQueryParam,
  currentViewParams,
  keepViewInQueryParams,
  optionalParam,
} from '../../core/view-query-params';
import { PALETTE_ACTION_PARAM } from '../../core/keyboard-shortcuts';
import { ConfirmService } from '../../shared/confirm-dialog';
import {
  changeSummary,
  confirmationLabel,
  withoutMinorChanges,
  readRecipientSort,
  sortRecipients,
  RecipientSort,
} from './publication-diff';
import { EditionInactiveNote } from '../../shared/edition-inactive-note';
import { PhaseEditionActions } from '../../shared/phase-edition-actions';
import { EditionStore } from '../../core/edition.store';
import { SessionStore } from '../../core/session.store';
import { EtatEditionStore } from '../../core/etat-edition.store';
import { isEditionInactive } from '../../core/edition-inactive';

/**
 * « Publier — N personnes concernées »: the publication (issue #245) that mails
 * every animateur whose schedule changed and moves what their espace shows —
 * both effects said in one sentence next to the button, not in a tooltip —
 * with the review table of what each of them will read.
 *
 * <p>The panel owns the publication preview and re-reads it after every
 * publication; it tells the page what to put in its output panel
 * ({@link reported}) and that a publication left ({@link published}), so the
 * permanent table under it reads the new states.</p>
 */
@Component({
  selector: 'app-publication-panel',
  imports: [
    EditionInactiveNote,
    MatButtonModule,
    MatButtonToggleModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatTooltipModule,
    RouterLink,
  ],
  templateUrl: './publication-panel.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PublicationPanel implements OnInit {
  /** The edition worked in is not the active one: what reaches outside is refused (ADR 0072). */
  protected readonly editionInactive = inject(EditionStore).inactive;
  /** A lecteur receives no address (the server masks it): « sans adresse e-mail » would name everybody. */
  protected readonly lectureSeule = inject(SessionStore).lectureSeule;
  private readonly planningApi = inject(PlanningApi);
  private readonly etatEdition = inject(EtatEditionStore);
  private readonly phaseActions = inject(PhaseEditionActions);
  private readonly confirm = inject(ConfirmService);
  private readonly params = currentViewParams();

  /** The line the page shows in its output panel: a sentence, a summary, or an error. */
  readonly reported = output<string>();
  /** A publication left: the states under the panel have moved. */
  readonly published = output<void>();

  /**
   * The narrower, per-edition lock — what the diffusion actions wait on. They
   * read the planning persisted for the edition on screen, so only a solve
   * writing to THAT edition can hand out a half-rewritten planning; a run on
   * another edition leaves this one exactly as it was saved. Same rule as the
   * data-entry screens (see `docs/decisions/0001-cloisonnement-par-edition.md`, §5).
   */
  protected readonly editingLocked = inject(SolverJobService).editingLocked;

  /**
   * Publication state, read on demand — when the panel appears, when the list
   * is expanded and after each publication. Nothing polls: the count is
   * pending work to look at, not an alarm to be pushed.
   */
  readonly preview = signal<ApercuPublication | null>(null);
  /** The gesture is under way — confirmation included: a second click must open nothing. */
  protected readonly busy = signal(false);
  /** This screen sent the request, so the bar is shown: raised after the confirmation only. */
  private readonly sending = signal(false);
  /** How far the server's publication got, read every two seconds while one is under way. */
  protected readonly progress = signal<ProgressionPublication | null>(null);
  private readonly destroyed = inject(DestroyRef);
  private gone = false;
  /** The server answered « envoi lancé »: the mails leave in the background, so the end is read here too. */
  private launchedInBackground: RapportPublication | null = null;
  /**
   * How many people the send under way concerns, frozen when it starts: the
   * preview reloads at the end and would otherwise drop to zero mid-sentence.
   */
  protected readonly recipientsInFlight = signal(0);
  /** A publication is sending, started here or found under way on arrival. */
  protected readonly inFlight = computed(() => this.sending() || this.progress() !== null);
  /** « 63 / 150 envoyés » once the server knows who it writes to. */
  protected readonly progressLabel = computed(() => {
    const progress = this.progress();
    if (!progress || progress.total === 0) {
      return $localize`:@@publication.preparation:Préparation de l'envoi…`;
    }
    const done = progress.envoyes;
    const total = progress.total;
    return $localize`:@@publication.progression:${done}:done: / ${total}:total: envoyés`;
  });
  protected readonly progressPercent = computed(() => {
    const progress = this.progress();
    return progress && progress.total > 0 ? (100 * progress.envoyes) / progress.total : 0;
  });
  protected readonly listOpen = signal(false);

  /** The latest planned send and the zone of the instance (« Prévenir plus tard »). */
  protected readonly planned = signal<PlannedPublicationView | null>(null);
  protected readonly plannedSentence = computed(() =>
    plannedSentence(this.planned(), intlLocale()),
  );
  /** A send is waiting: the screen shows it, and offers to withdraw it or to bring it forward. */
  protected readonly plannedPending = computed(
    () => this.planned()?.planifiee?.etat === 'EN_ATTENTE',
  );
  /** The « Prévenir plus tard » box and the wall-clock time typed in the instance's zone, `YYYY-MM-DDTHH:mm`. */
  protected readonly later = signal(false);
  protected readonly laterAt = signal('');
  protected readonly zoneName = computed(() => this.planned()?.fuseau ?? '');
  /** What the time typed is read as, said beside the field so that nobody guesses the zone. */
  protected readonly laterHint = computed(() => {
    const zone = this.zoneName();
    return $localize`:@@publication.plusTard.indice:Heure locale de l'instance (${zone}:zone:), dans les 7 prochains jours ; envoi au premier passage horaire qui suit.`;
  });
  protected readonly publishLabelNow = computed(() =>
    this.later() && this.laterAt()
      ? $localize`:@@publication.plusTard.bouton:Publier et prévenir plus tard`
      : this.publishLabel(),
  );

  /**
   * The order and the filter of the review table live in the URL (ADR 0012):
   * « regarde cette liste, triée par ampleur » is a link, and a refresh in the
   * middle of a review restores the screen it interrupted.
   */
  protected readonly sortOrder = signal<RecipientSort>(readRecipientSort(this.params.get('tri')));
  protected readonly minorHidden = signal(this.params.get('mineurs') === 'masques');

  protected readonly rows = computed(() => {
    const destinataires = this.preview()?.destinataires ?? [];
    return sortRecipients(
      this.minorHidden() ? withoutMinorChanges(destinataires) : [...destinataires],
      this.sortOrder(),
    );
  });

  /** How many rows the filter is currently folding away — said, so nothing hides silently. */
  protected readonly minorCount = computed(
    () => (this.preview()?.destinataires ?? []).filter((each) => each.mineur).length,
  );

  protected readonly notifiedCount = computed(() => this.preview()?.nombreConcernes ?? 0);
  protected readonly publishLabel = computed(() => libellePublier(this.preview()));
  /** What the button does, both effects in one sentence rather than in a tooltip. */
  protected readonly publishSentence = computed(() => {
    const count = this.notifiedCount();
    if (count <= 0) {
      return '';
    }
    if (count === 1) {
      return $localize`:@@diffuser.publier.phrase.une:Envoie son nouveau planning à la personne dont il a changé et met à jour son espace. Les autres ne reçoivent rien.`;
    }
    return $localize`:@@diffuser.publier.phrase:Envoie leur nouveau planning aux ${count}:count: personne(s) dont il a changé et met à jour leur espace. Les autres ne reçoivent rien.`;
  });
  protected readonly unavailableReason = computed(() => raisonIndisponible(this.preview()));
  protected readonly lastPublication = computed(() =>
    libelleDernierePublication(this.preview(), intlLocale()),
  );
  /**
   * How many days would go out unread. Said, never enforced: publishing a day
   * nobody reviewed is an ordinary thing to do, doing it without knowing is
   * not. Silent when everything has been read — and before the first solve,
   * when there is nothing to read.
   */
  protected readonly relectureLabel = computed(() => {
    const nonValidees = this.preview()?.journeesNonValidees ?? 0;
    if (nonValidees === 0) {
      return '';
    }
    return $localize`:@@publication.journeesNonValidees:${nonValidees}:count: journée(s) que personne n'a relue ni figée partiraient avec cette publication.`;
  });

  /**
   * The last look before sending: counts read on the saved plan, each line only
   * when it is not zero. Information, never a refusal — the button above stays
   * as it was.
   */
  protected readonly emptySeatsLabel = computed(() => {
    const count = this.preview()?.siegesVides ?? 0;
    return count === 0
      ? ''
      : $localize`:@@publication.regard.sieges:${count}:count: siège(s) vide(s) dans le planning enregistré.`;
  });
  protected readonly breachesLabel = computed(() => {
    const count = this.preview()?.ecartsObligatoires ?? 0;
    return count === 0
      ? ''
      : $localize`:@@publication.regard.ecarts:${count}:count: écart(s) aux règles obligatoires restent dans le planning enregistré.`;
  });
  protected readonly missingContactLabel = computed(() =>
    this.preview()?.contactAbsent
      ? $localize`:@@publication.regard.contact:Aucun numéro de contact de l'organisation n'est renseigné : les animateurs n'auront personne à appeler.`
      : '',
  );

  protected readonly publishable = computed(() => {
    const preview = this.preview();
    return (
      !!preview &&
      this.notifiedCount() > 0 &&
      !preview.solveEnCours &&
      !preview.planVide &&
      this.progress() === null
    );
  });

  constructor() {
    // « Publier le planning » of the palette: this button's own gesture, under
    // its own guards and confirmation, once the people concerned are counted.
    consumeQueryParam(PALETTE_ACTION_PARAM, async (action) => {
      if (action !== 'publier') {
        return;
      }
      await this.reloadPreview();
      if (!this.editingLocked() && !this.editionInactive()) {
        await this.publish();
      }
    });
    keepViewInQueryParams(() => ({
      tri: optionalParam(this.sortOrder() === 'nom' ? null : this.sortOrder()),
      mineurs: this.minorHidden() ? 'masques' : null,
    }));
  }

  ngOnInit(): void {
    this.destroyed.onDestroy(() => (this.gone = true));
    void this.reloadPreview();
    void this.reloadPlanned();
    // Back on the screen while a publication is still sending: show where it is.
    void this.follow();
  }

  /**
   * Reads the server's progress every two seconds while a publication of this
   * edition is sending — the one this screen started or one found under way
   * after leaving and coming back. Found under way, it reads the states again
   * when it ends; the one this screen started does it itself.
   */
  private async follow(): Promise<void> {
    const resumed = !this.sending();
    let seen = false;
    let lastSent = 0;
    while (!this.gone) {
      const progress = await this.planningApi.publicationProgress().catch(() => null);
      if (this.gone || (!progress?.enCours && !this.sending())) {
        break;
      }
      seen ||= !!progress?.enCours;
      lastSent = progress?.enCours ? progress.envoyes : lastSent;
      this.progress.set(progress?.enCours ? progress : null);
      await new Promise((resolve) => setTimeout(resolve, 2000));
    }
    this.progress.set(null);
    if ((resumed || this.launchedInBackground) && seen && !this.gone) {
      if (this.launchedInBackground) {
        // The send ended: say it as an ordinary send does, with the people it went through.
        const end = resumePublication({
          ...this.launchedInBackground,
          envoyes: lastSent,
          envoiLance: false,
        });
        this.reported.emit(end.details ? `${end.titre} — ${end.details}` : end.titre);
        this.launchedInBackground = null;
      }
      await this.reloadPreview();
      // The menu's Diffuser mark counts the people still to warn.
      void this.etatEdition.reload();
      this.published.emit();
    }
  }

  protected changeSummaryOf(destinataire: DestinatairePublication): string {
    return changeSummary(destinataire);
  }

  protected confirmationOf(destinataire: DestinatairePublication): string {
    return confirmationLabel(destinataire, intlLocale());
  }

  protected chooseSort(sort: RecipientSort): void {
    this.sortOrder.set(sort);
  }

  protected toggleMinorFilter(masquer: boolean): void {
    this.minorHidden.set(masquer);
  }

  /**
   * Mails every animateur holding at least one poste their individual
   * planning (PDF + espace link), built server-side from the persisted
   * planning — same read-only source as the global PDF. Confirmed first: it
   * reaches everyone at once.
   */
  protected async publish(): Promise<void> {
    if (this.busy() || !this.publishable()) {
      return;
    }
    const count = this.notifiedCount();
    if (count <= 0) {
      return;
    }
    // Raised BEFORE the confirmation, not after it: the button drives it, and
    // leaving it live while the dialog is open lets a second click open a
    // second dialog — two confirmations, two POSTs, two waves of mail. On this
    // action the double click is the failure mode, so the guard has to cover
    // the whole gesture and not only the request.
    this.busy.set(true);
    this.recipientsInFlight.set(count);
    try {
      const planifie = this.later() && this.laterAt() !== '';
      const confirmed = await this.confirm.ask(
        planifie
          ? {
              title: $localize`:@@publication.plusTard.confirmTitre:Publier maintenant et prévenir plus tard ?`,
              message: $localize`:@@publication.plusTard.confirmMessage:Le plan est publié tout de suite. Les ${count}:count: personne(s) concernée(s) sont prévenues par e-mail à l'heure choisie, avec le plan en vigueur alors.`,
              confirmLabel: $localize`:@@publication.plusTard.confirmAction:Publier`,
            }
          : {
              title: $localize`:@@publication.confirmTitre:Publier le planning ?`,
              message: $localize`:@@publication.confirmMessage:${count}:count: personne(s) recevront leur planning à jour et le détail de ce qui change pour elles. Personne d'autre ne sera sollicité.`,
              confirmLabel: $localize`:@@publication.confirmAction:Publier`,
            },
      );
      if (!confirmed) {
        return;
      }
      if (planifie) {
        await this.schedule();
        return;
      }
      this.reported.emit($localize`:@@publication.enCours:Publication du planning...`);
      this.sending.set(true);
      void this.follow();
      try {
        const report = await this.planningApi.publish();
        this.launchedInBackground = report.envoiLance ? report : null;
        const summary = resumePublication(report);
        this.reported.emit(
          summary.details ? `${summary.titre} — ${summary.details}` : summary.titre,
        );
        this.listOpen.set(false);
        // The menu's Diffuser mark counts the people still to warn.
        void this.etatEdition.reload();
        void this.reloadPlanned();
        this.published.emit();
        // Publishing moved the edition to Publiée, which freezes its structure (ADR 0115).
        void this.phaseActions.refresh().catch(() => undefined);
      } catch (error) {
        // An inactive edition is told by the interceptor; '' clears « en cours ».
        this.reported.emit(isEditionInactive(error) ? '' : errorPrefix(error));
      } finally {
        this.sending.set(false);
        await this.reloadPreview();
      }
    } finally {
      this.busy.set(false);
    }
  }

  /** Publishes now and plans the messages for the time typed: the plan is captured, nobody is written to yet. */
  private async schedule(): Promise<void> {
    this.reported.emit($localize`:@@publication.plusTard.enCours:Publication du planning...`);
    try {
      this.planned.set(await this.planningApi.schedulePublication({ quand: this.laterAt() }));
      this.reported.emit(
        $localize`:@@publication.plusTard.fait:Planning publié ; les messages partent à l'heure choisie.`,
      );
      this.later.set(false);
      this.listOpen.set(false);
      void this.etatEdition.reload();
      this.published.emit();
      void this.phaseActions.refresh().catch(() => undefined);
    } catch (error) {
      this.reported.emit(isEditionInactive(error) ? '' : errorPrefix(error));
    } finally {
      await this.reloadPreview();
    }
  }

  /** Reads the planned send; silent when it cannot, like the preview. */
  async reloadPlanned(): Promise<void> {
    this.planned.set(await this.planningApi.plannedPublication().catch(() => null));
  }

  /** Withdraws the pending send. The plan stays published; nobody is written to. */
  protected async cancelPlanned(): Promise<void> {
    await this.runPlanned(() => this.planningApi.cancelPlannedPublication());
  }

  /** « Envoyer maintenant »: the pending send leaves at once. */
  protected async sendPlannedNow(): Promise<void> {
    const confirmed = await this.confirm.ask({
      title: $localize`:@@publication.plusTard.maintenant.titre:Envoyer maintenant ?`,
      message: $localize`:@@publication.plusTard.maintenant.message:Les messages partent tout de suite, sans attendre l'heure choisie.`,
      confirmLabel: $localize`:@@publication.plusTard.maintenant.action:Envoyer`,
    });
    if (confirmed) {
      await this.runPlanned(() => this.planningApi.sendPlannedPublicationNow());
    }
  }

  private async runPlanned(action: () => Promise<PlannedPublicationView>): Promise<void> {
    this.busy.set(true);
    try {
      this.planned.set(await action());
      void this.etatEdition.reload();
      this.published.emit();
    } catch (error) {
      this.reported.emit(isEditionInactive(error) ? '' : errorPrefix(error));
    } finally {
      this.busy.set(false);
      await this.reloadPreview();
    }
  }

  /**
   * Reads who is concerned. Called when the panel appears, when the list is
   * expanded, after a publication and after a solve — never on a timer: a
   * count that refreshes behind the user's back is a count they stop reading.
   */
  async reloadPreview(): Promise<void> {
    try {
      const apercu = await this.planningApi.publicationPreview(true);
      this.preview.set(apercu);
    } catch {
      // The block stays silent rather than announcing a count it did not read.
      this.preview.set(null);
    }
  }

  protected async toggleList(): Promise<void> {
    const open = !this.listOpen();
    this.listOpen.set(open);
    if (open) {
      await this.reloadPreview();
    }
  }
}
