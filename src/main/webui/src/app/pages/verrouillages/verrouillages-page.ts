import { LiveAnnouncer } from '@angular/cdk/a11y';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  OnInit,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { NotificationService } from '../../core/notification.service';
import { PlanningStateService } from '../../core/planning-state.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { placesOf } from '../../core/seat-places';
import { SolverJobService } from '../../core/solver-job.service';
import { VerrouillageStore } from '../../core/verrouillage.store';
import {
  currentViewParams,
  keepViewInQueryParams,
  optionalParam,
} from '../../core/view-query-params';
import {
  IMPORTED_IDS_PARAM,
  importedIdsParam,
  followImportedIds,
  keptByImportedIds,
  readImportedIds,
} from '../../core/imported-rows';
import { linkOptionsOf } from '../../core/warning-links';
import {
  Avertissement,
  PlanningEvenement,
  TypeVerrouillage,
  VerrouillagePlanning,
  estJournalisable,
} from '../../core/models';
import { ConfirmService } from '../../shared/confirm-dialog';
import { RouterLink } from '@angular/router';
import { errorMessage } from '../../core/error-message';
import { SessionExpireeError } from '../../core/api.service';
import { compareCodeUnits } from '../../core/string-order';
import { HhmmPipe } from '../../shared/hhmm-pipe';
import { BulkActionsBar } from '../../shared/bulk-actions-bar';
import { bulkNotifications } from '../../core/reference-crud.service';
import { locksPluralLabel } from '../../core/entity-labels';
import { TableSelection } from '../../core/table-selection';
import { TableNavigation, trackRowById } from '../../core/table-navigation';

/** The three types of lock (ADR 0109), all creatable by hand: an accepted échange also lays ANIMATEUR_CRENEAU ones. */
const TYPE_VALUES: TypeVerrouillage[] = ['ANIMATEUR_CRENEAU', 'STAND_JOUR', 'JOUR'];

/**
 * The vacation a lock names, read off the lock itself rather than looked up in
 * the grid (issue #577): the lock carries day and hours, so the row stays
 * readable while the vacation is missing — which is exactly when somebody
 * needs to see it.
 */
function vacationLabel(verrouillage: VerrouillagePlanning): string {
  if (!verrouillage.creneauDate) {
    return String(verrouillage.creneauId ?? '—');
  }
  return `${verrouillage.creneauDate} ${verrouillage.creneauHeureDebut}–${verrouillage.creneauHeureFin}`;
}

/** Called lazily (never at module scope, see `app.ts`'s `buildNavGroups`). */
function typeLabel(value: TypeVerrouillage): string {
  switch (value) {
    case 'STAND_JOUR':
      return $localize`:@@verrouillages.type.standJour:Stand sur une journée`;
    case 'JOUR':
      return $localize`:@@verrouillages.type.jour:Journée`;
    case 'ANIMATEUR_CRENEAU':
      return $localize`:@@verrouillages.type.animateurCreneau:Animateur sur un créneau`;
  }
}

interface VerrouillageRow extends VerrouillagePlanning {
  typeLabel: string;
  cibleLabel: string;
  /** Empty unless the lock waits for a vacation the grid no longer holds (issue #577). */
  attenteLabel: string;
  actif: boolean;
}

/** The sentences of a batch of warnings, as one paragraph. */
function phrases(avertissements: readonly Avertissement[]): string {
  return avertissements.map((avertissement) => avertissement.message).join(' ');
}

/**
 * Management of the partial planning locks (issue #87). Freezing a target
 * pins, on the next solve, every seat it covers that the last persisted solve
 * had staffed — empty seats are never frozen, so a lock can't make a hole
 * permanent.
 *
 * <p>The « Verrouillages » tab of « Consignes au solveur » (issue #719): the
 * page carries the title. The preview counts what the target would freeze and
 * links to Journée, where the reader sees who and when.</p>
 */
@Component({
  selector: 'app-verrouillages-page',
  imports: [
    BulkActionsBar,
    HhmmPipe,
    FormsModule,
    MatCardModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    MatTooltipModule,
    RouterLink,
  ],
  templateUrl: './verrouillages-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VerrouillagesPage implements OnInit {
  /** A lock was laid down or lifted: the next solve has something new to respect. */
  readonly changed = output<void>();

  protected readonly columns = ['select', 'type', 'cible', 'etat', 'raison', 'actions'];
  protected readonly types = TYPE_VALUES.map((value) => ({ value, label: typeLabel(value) }));
  protected readonly store = inject(ReferenceDataStore);
  protected readonly verrous = inject(VerrouillageStore);
  protected readonly jobs = inject(SolverJobService);
  /** Locking is disabled while a solve runs: it would not be taken into account by the run in progress. */
  protected readonly editingLocked = this.jobs.editingLocked;

  protected readonly type = signal<TypeVerrouillage>('ANIMATEUR_CRENEAU');
  protected readonly animateurId = signal('');
  protected readonly standId = signal('');
  protected readonly creneauId = signal<number | ''>('');
  protected readonly jour = signal('');
  protected readonly raison = signal('');

  /** Distinct event days, from the créneaux of the reference data. */
  protected readonly jours = computed(() =>
    Array.from(new Set(this.store.creneaux().map((creneau) => creneau.date))).sort(
      compareCodeUnits,
    ),
  );

  /**
   * `?animateur=a,b`: the locks standing in the way of a forced assignment on
   * those people, the others hidden until « Tout afficher ». Empty means no
   * narrowing.
   */
  protected readonly onlyAnimateurs = signal<string[]>(
    (currentViewParams().get('animateur') ?? '')
      .split(',')
      .map((id) => id.trim())
      .filter((id) => id !== ''),
  );

  /**
   * Those people by name, for the note — never a raw id on screen, the way
   * Ouvertures names its one stand. An id the referential no longer knows
   * stays shown as is: saying nothing would hide that the filter names it.
   */
  protected readonly onlyAnimateurNames = computed(() => {
    const byId = new Map(this.store.animateurs().map((animateur) => [animateur.id, animateur]));
    return this.onlyAnimateurs()
      .map((id) => {
        const animateur = byId.get(id);
        return animateur ? `${animateur.prenom} ${animateur.nom}`.trim() || id : id;
      })
      .join(', ');
  });

  /** `?ids=`: the locks a warning points at, the others hidden until « Tout afficher ». */
  private readonly onlyIds = signal(readImportedIds(currentViewParams().get(IMPORTED_IDS_PARAM)));

  protected readonly narrowed = computed(
    () => this.onlyAnimateurs().length > 0 || this.onlyIds() !== null,
  );

  /** Every lock of the edition, whatever the narrowing — the other half of « 2 sur 5 ». */
  protected readonly totalCount = computed(() => this.verrous.verrouillages().length);

  private readonly listTitle = viewChild<ElementRef<HTMLElement>>('listTitle');

  /**
   * The one-action reset of the narrowing. The button disappears with it, so
   * the focus goes to the list's heading rather than back to the page top.
   */
  protected showAll(): void {
    this.onlyAnimateurs.set([]);
    this.onlyIds.set(null);
    afterNextRender(() => this.listTitle()?.nativeElement.focus(), { injector: this.injector });
  }

  protected readonly rows = computed<VerrouillageRow[]>(() =>
    this.verrous
      .verrouillages()
      .filter((verrouillage) => keptByImportedIds(this.onlyIds(), verrouillage.id))
      .filter(
        (verrouillage) =>
          this.onlyAnimateurs().length === 0 ||
          (verrouillage.animateurId !== null &&
            this.onlyAnimateurs().includes(verrouillage.animateurId)),
      )
      .map((verrouillage) => ({
        ...verrouillage,
        typeLabel: typeLabel(verrouillage.type),
        cibleLabel: this.cibleLabel(verrouillage),
        attenteLabel: verrouillage.vacationMissing
          ? $localize`:@@verrouillages.attente:En attente : la grille ne porte plus cette vacation. Le verrouillage reprend dès qu'elle est recréée à l'identique.`
          : '',
        actif: true,
      })),
  );

  /** Keyed on the rows on screen, so « tout sélectionner » follows the narrowing. */
  protected readonly selection = new TableSelection<string>(
    computed(() => this.rows().map((row) => row.id)),
  );

  /**
   * Roving tabindex over the rows: the arrows move the focus, Espace ticks the
   * row — `core/table-navigation.ts`, as on the referential tables. A lock has
   * no form, so Entrée opens nothing.
   */
  protected readonly navigation = new TableNavigation<VerrouillageRow, string>({
    rows: this.rows,
    id: (row) => row.id,
    host: () => this.host.nativeElement,
    selection: this.selection,
    announcer: inject(LiveAnnouncer),
    label: (row) => `${row.typeLabel} ${row.cibleLabel}`,
    injector: inject(Injector),
  });
  /** Rows kept across a reload of the store, and the focus with them. */
  protected readonly trackById = trackRowById;

  private readonly injector = inject(Injector);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly notifications = inject(NotificationService);
  private readonly confirm = inject(ConfirmService);

  private readonly planningState = inject(PlanningStateService);

  constructor() {
    followImportedIds((ids) => this.onlyIds.set(ids));
    keepViewInQueryParams(() => ({
      animateur: optionalParam(this.onlyAnimateurs().join(',')),
      [IMPORTED_IDS_PARAM]: importedIdsParam(this.onlyIds()),
    }));
  }

  ngOnInit(): void {
    void this.reload();
    void this.chargerPlanning();
  }

  /** Persisted plan, loaded once so the impact preview has something to count. */
  protected readonly planning = signal<PlanningEvenement | null>(null);

  private async chargerPlanning(): Promise<void> {
    try {
      this.planning.set(await this.planningState.loadForDisplay());
    } catch {
      // No plan yet (nothing solved): the preview simply stays silent.
      this.planning.set(null);
    }
  }

  protected async reload(): Promise<void> {
    try {
      await Promise.all([this.store.reload(), this.verrous.reload()]);
    } catch (error) {
      this.report(error);
    }
  }

  /** True when the form holds a target matching the selected type. */
  protected readonly cibleRenseignee = computed(() => {
    switch (this.type()) {
      case 'ANIMATEUR_CRENEAU':
        return !!this.animateurId() && this.creneauId() !== '';
      case 'STAND_JOUR':
        return !!this.standId() && !!this.jour();
      case 'JOUR':
        return !!this.jour();
    }
  });

  /**
   * How many already-assigned seats the target currently covers.
   *
   * A lock is invisible until the next solve, which is exactly when it is too
   * late to notice it was aimed at the wrong stand. Counting against the
   * persisted plan turns "je verrouille" into "je fige 42 sièges".
   */
  protected readonly impact = computed(() => {
    const postes = this.planning()?.postes ?? [];
    if (postes.length === 0 || !this.cibleRenseignee()) {
      return null;
    }
    // A seat split on the day (ADR 0066) is one seat, counted on its continuation.
    const pourvus = placesOf(postes).filter((poste) => poste.animateur);
    switch (this.type()) {
      case 'ANIMATEUR_CRENEAU':
        return pourvus.filter(
          (poste) =>
            poste.animateur?.id === this.animateurId() &&
            poste.creneau?.id === Number(this.creneauId()),
        ).length;
      case 'STAND_JOUR':
        return pourvus.filter(
          (poste) => poste.stand?.id === this.standId() && poste.creneau?.date === this.jour(),
        ).length;
      case 'JOUR':
        return pourvus.filter((poste) => poste.creneau?.date === this.jour()).length;
    }
  });

  /**
   * Where the Journée page shows what the target covers: the person or the
   * stand on that day, the day itself, or the day of the vacation. The
   * preview counts; this is where the reader sees who and when.
   */
  protected readonly journeeParams = computed<Record<string, string> | null>(() => {
    if (!this.impact()) {
      return null;
    }
    const param = (key: string, value: string): Record<string, string> => ({ [key]: value });
    switch (this.type()) {
      case 'ANIMATEUR_CRENEAU': {
        const creneau = this.store.creneaux().find((c) => c.id === Number(this.creneauId()));
        return creneau ? { ...param('animateur', this.animateurId()), date: creneau.date } : null;
      }
      case 'STAND_JOUR':
        return { ...param('stand', this.standId()), date: this.jour() };
      case 'JOUR':
        return param('date', this.jour());
    }
  });

  protected readonly impactMessage = computed(() => {
    const sieges = this.impact();
    if (sieges === null) {
      return '';
    }
    return sieges === 0
      ? $localize`:@@verrouillages.impact.aucun:Aucune affectation enregistrée ne correspond à cette cible : le verrouillage ne figera rien tant qu'un calcul ne l'aura pas pourvue.`
      : $localize`:@@verrouillages.impact:${sieges}:count: affectation(s) déjà enregistrée(s) seront figées par ce verrouillage.`;
  });

  protected async verrouiller(): Promise<void> {
    if (!this.cibleRenseignee()) {
      return;
    }
    const type = this.type();
    try {
      const avertissements = await this.verrous.create({
        type,
        animateurId: type === 'ANIMATEUR_CRENEAU' ? this.animateurId() : null,
        standId: type === 'STAND_JOUR' ? this.standId() : null,
        creneauId: type === 'ANIMATEUR_CRENEAU' ? Number(this.creneauId()) : null,
        jour: type === 'STAND_JOUR' || type === 'JOUR' ? this.jour() : null,
        raison: this.raison() || null,
      });
      this.raison.set('');
      this.changed.emit();
      if (avertissements.length > 0) {
        // Stays until dismissed, like every write-time warning: the lock is
        // recorded, and what it froze is what the next solve will report as a
        // hard score nobody caused with this click.
        this.notifications.notify({
          title: $localize`:@@verrouillages.createdWithWarnings:Verrouillage enregistré — ${avertissements.length}:count: point(s) à vérifier.`,
          message: phrases(avertissements),
          // The journal outlives the logout: it only ever carries what is safe
          // to keep there (`site/src/docs/installer/rgpd.md` §7). Nothing this warning says names
          // anybody today — the filter is what keeps that true tomorrow.
          messageJournal: phrases(avertissements.filter(estJournalisable)),
          variant: 'warning',
          timeout: 0,
          ...linkOptionsOf(avertissements),
        });
        return;
      }
      this.notifications.notify({
        title: $localize`:@@verrouillages.created:Verrouillage enregistré.`,
        variant: 'success',
        timeout: 4000,
      });
    } catch (error) {
      this.report(error);
    }
  }

  protected async deverrouiller(row: VerrouillageRow): Promise<void> {
    const confirmed = await this.confirm.ask({
      title: $localize`:@@verrouillages.deleteTitle:Déverrouiller ${row.cibleLabel}:cible: ?`,
      message: $localize`:@@verrouillages.deleteMessage:Le prochain calcul pourra de nouveau modifier ces affectations.`,
      confirmLabel: $localize`:@@verrouillages.deleteConfirm:Déverrouiller`,
      danger: true,
    });
    if (!confirmed) {
      return;
    }
    try {
      await this.verrous.remove(row.id);
      this.changed.emit();
      this.notifications.notify({
        title: $localize`:@@verrouillages.deleted:Verrouillage supprimé.`,
        variant: 'success',
        timeout: 4000,
      });
    } catch (error) {
      this.report(error);
    }
  }

  /**
   * True from the click on « Déverrouiller la sélection » until its report:
   * the bar's button is greyed out meanwhile, and a second click returns at
   * once rather than starting a second loop over the same locks.
   */
  protected readonly bulkRunning = signal(false);

  /**
   * « Déverrouiller la sélection »: one confirmation with the count, then one
   * DELETE per lock — the API has no bulk route — and one report saying what
   * was lifted and what was refused, a running solve's 409 included.
   */
  protected async unlockSelection(): Promise<void> {
    const ids = this.selection.selectedIds();
    if (ids.length === 0 || this.bulkRunning()) {
      return;
    }
    this.bulkRunning.set(true);
    try {
      await this.unlock(ids);
    } catch (error) {
      // An expired session is not news: the interceptor is already sending
      // the user to the login page.
      if (!(error instanceof SessionExpireeError)) {
        this.report(error);
      }
    } finally {
      this.bulkRunning.set(false);
    }
  }

  private async unlock(ids: readonly string[]): Promise<void> {
    const count = ids.length;
    const confirmed = await this.confirm.ask({
      title: $localize`:@@verrouillages.bulk.confirmTitle:Déverrouiller ${count}:count: verrouillage(s) ?`,
      message: $localize`:@@verrouillages.deleteMessage:Le prochain calcul pourra de nouveau modifier ces affectations.`,
      confirmLabel: $localize`:@@verrouillages.deleteConfirm:Déverrouiller`,
      danger: true,
    });
    if (!confirmed) {
      return;
    }
    // Read before the batch: the locks it lifts leave the rows with the re-read.
    const rows = new Map(this.rows().map((row) => [row.id, row]));
    const result = await this.verrous.removeMany(ids);
    if (result.succes.length > 0) {
      this.changed.emit();
    }
    const label = locksPluralLabel();
    for (const notification of bulkNotifications(
      result,
      (done) =>
        $localize`:@@crud.deletedMany:Suppression de ${done}:count: ${label}:label: effectuée.`,
      (failed) =>
        $localize`:@@crud.deleteManyFailed:${failed}:count: ${label}:label: n'ont pas pu être supprimés.`,
      (id) => this.failureName(rows.get(String(id)), String(id)),
    )) {
      this.notifications.notify(notification);
    }
  }

  /**
   * What a refused lock is called in the report: its type and a target that
   * names nobody — an animateur by id, never by name, since the report is
   * copied into a log that outlives the logout (`site/src/docs/installer/rgpd.md` §7).
   */
  private failureName(row: VerrouillageRow | undefined, id: string): string {
    if (!row) {
      return id;
    }
    switch (row.type) {
      case 'ANIMATEUR_CRENEAU':
        return `${row.typeLabel} ${row.animateurId ?? id} · ${vacationLabel(row)}`;
      default:
        return `${row.typeLabel} ${row.cibleLabel}`;
    }
  }

  /** Human-readable target: names rather than the raw ids the backend stores. */
  private cibleLabel(verrouillage: VerrouillagePlanning): string {
    switch (verrouillage.type) {
      case 'STAND_JOUR': {
        const stand = this.store
          .stands()
          .find((candidate) => candidate.id === verrouillage.standId);
        return `${stand?.nom || (verrouillage.standId ?? '—')} · ${verrouillage.jour ?? '—'}`;
      }
      case 'JOUR':
        return verrouillage.jour ?? '—';
      case 'ANIMATEUR_CRENEAU': {
        const animateur = this.store
          .animateurs()
          .find((candidate) => candidate.id === verrouillage.animateurId);
        const nomAnimateur = animateur
          ? `${animateur.prenom} ${animateur.nom}`.trim()
          : (verrouillage.animateurId ?? '—');
        return `${nomAnimateur} · ${vacationLabel(verrouillage)}`;
      }
    }
  }

  private report(error: unknown): void {
    this.notifications.notify({
      title: $localize`:@@crud.error:Erreur`,
      message: errorMessage(error),
      variant: 'error',
    });
  }
}
