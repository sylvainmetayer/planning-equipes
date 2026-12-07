import {
  ChangeDetectionStrategy,
  Component,
  ViewEncapsulation,
  computed,
  inject,
  resource,
  signal,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatStepper, MatStepperModule } from '@angular/material/stepper';
import { StandsApi } from '../../core/api/stands-api';
import { injectGelReferentiel } from '../../core/gel-referentiel.store';
import { NotificationService } from '../../core/notification.service';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { SolverJobService } from '../../core/solver-job.service';
import { Stand } from '../../core/models';
import { DraftBanner, FormDraft } from '../../shared/brouillon-dialog';
import { StatusMessage } from '../../shared/status-message';
import { colonnes, saisie } from './grille-horaires';
import {
  CreationDraft,
  CreationWeekday,
  CreationWindow,
  creationBounds,
  creationCells,
  creationWeekdays,
  creationWindows,
  isCreationModified,
  isDefaultOpening,
  readCreationDraft,
  sameLayout,
} from './stand-creation';
import { toDraft, versStand } from './stand-draft';
import { NEW_LOCATION, createLocation } from './new-location';

/**
 * « Ajouter un stand », in four steps: identity, game categories, location,
 * hours. The last one lists the windows of the edition's timeslots, each open
 * at a headcount — untick what the stand does not open, type how many people
 * it holds — and the weekdays of the event, to untick a day it is closed on.
 * No rule and no syntax: the choices are saved as the stand's row of a
 * grid, through `PUT /api/ouvertures-stands/grille`, which writes them as plages.
 *
 * Closes with the new stand's id, for the page to open its fiche — cancelled
 * too, once the stand is written: only its hours failed then, and its fiche is
 * where they are typed again.
 *
 * Keeps a draft like the fiche stand (`shared/brouillon-dialog.ts`): a wizard
 * interrupted — tab closed, session expired — is offered back at the next opening.
 */
@Component({
  selector: 'app-stand-creation-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatChipsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatStepperModule,
    StatusMessage,
    DraftBanner,
  ],
  templateUrl: './stand-creation-dialog.html',
  styleUrl: './stand-creation-dialog.css',
  // Global by design (AGENTS.md): loaded with the dialog, unscoped like a partial.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StandCreationDialog {
  protected readonly store = inject(ReferenceDataStore);
  private readonly standsApi = inject(StandsApi);
  private readonly crud = inject(ReferenceCrudService);
  private readonly notifications = inject(NotificationService);
  private readonly dialog = inject(MatDialog);
  private readonly dialogRef =
    inject<MatDialogRef<StandCreationDialog, string | null>>(MatDialogRef);
  private readonly gel = injectGelReferentiel();

  protected readonly editingLocked = inject(SolverJobService).editingLocked;
  protected readonly locationsFrozen = computed(() => this.gel.isFrozen('TYPOLOGIES_EMPLACEMENTS'));
  protected readonly newLocation = NEW_LOCATION;
  private readonly stepper = viewChild(MatStepper);

  protected readonly nom = signal('');
  protected readonly code = signal('');
  protected readonly effectifMin = signal(1);
  protected readonly effectifMax = signal(2);
  protected readonly reserveMajeurs = signal(false);
  protected readonly typologies = signal<string[]>([]);
  protected readonly emplacementId = signal<string | null>(null);

  /** The edition's columns, the windows of the last step. */
  private readonly openings = resource({ loader: () => this.standsApi.openings() });
  private readonly colonnes = computed(() =>
    this.openings.hasValue() ? colonnes(this.openings.value()) : [],
  );
  protected readonly windows = signal<CreationWindow[]>([]);
  protected readonly weekdays = signal<CreationWeekday[]>([]);
  /** The last step's lines, laid once the columns are in, at the minimum typed in the first. */
  private windowsLaid = false;
  /** The headcount the windows were laid at: left as it is, it writes no grid. */
  private readonly laidEffectif = signal(1);
  /** Hours taken back from a draft, poured into the last step when it is laid. */
  private readonly restoredHours = signal<Pick<
    CreationDraft,
    'windows' | 'weekdays' | 'laidEffectif'
  > | null>(null);

  /** The four steps as they stand — the hours still waiting to be laid included. */
  private readonly draftState = computed<CreationDraft>(() => ({
    nom: this.nom(),
    code: this.code(),
    effectifMin: this.effectifMin(),
    effectifMax: this.effectifMax(),
    reserveMajeurs: this.reserveMajeurs(),
    typologies: this.typologies(),
    emplacementId: this.emplacementId(),
    ...(this.restoredHours() ?? {
      windows: this.windows(),
      weekdays: this.weekdays(),
      laidEffectif: this.laidEffectif(),
    }),
  }));

  /** The draft as « add another » left it: what it kept is not an entry of the next stand. */
  private readonly carriedOver = signal<CreationDraft | null>(null);

  /** The interrupted entry, in localStorage: a stand carries no personal data. */
  protected readonly formDraft = new FormDraft<CreationDraft>({
    type: 'creationStand',
    recordId: null,
    modifieLe: null,
    state: () => this.draftState(),
    modified: () => isCreationModified(this.draftState(), this.carriedOver()),
    read: readCreationDraft,
    apply: (draft) => this.applyDraft(draft),
    dialogRef: this.dialogRef,
    cancelResult: null,
  });

  protected readonly saving = signal(false);
  /**
   * The stand, once written: its hours are a second call, and a retry after
   * that one failed must send the hours alone, never a second stand.
   */
  protected readonly createdId = signal<string | null>(null);
  /** The stand was written and its hours were not: said in the dialog, next to « Réessayer ». */
  protected readonly hoursError = signal('');

  protected readonly identityValid = computed(
    () =>
      this.nom().trim() !== '' &&
      this.effectifMin() >= 1 &&
      this.effectifMax() >= this.effectifMin(),
  );
  protected readonly typologiesValid = computed(() => this.typologies().length > 0);

  /** The hours step, the fourth, is laid when it is reached. */
  protected onStep(index: number): void {
    if (index === 3) {
      this.layWindows();
    }
  }

  /** Entering the hours step lays its lines, at the minimum typed in the first step. */
  private layWindows(): void {
    if (this.windowsLaid || !this.openings.hasValue()) {
      return;
    }
    this.windowsLaid = true;
    const windows = creationWindows(this.colonnes(), this.effectifMin());
    const weekdays = creationWeekdays(this.openings.value().jours);
    const restored = this.restoredHours();
    const kept = restored !== null && sameLayout(restored, windows, weekdays);
    this.laidEffectif.set(kept ? restored.laidEffectif : this.effectifMin());
    this.windows.set(kept ? restored.windows : windows);
    this.weekdays.set(kept ? restored.weekdays : weekdays);
    this.restoredHours.set(null);
  }

  /** A draft taken back: the first steps at once, the hours when their step is laid. */
  private applyDraft(draft: CreationDraft): void {
    this.nom.set(draft.nom);
    this.code.set(draft.code);
    this.effectifMin.set(draft.effectifMin);
    this.effectifMax.set(draft.effectifMax);
    this.reserveMajeurs.set(draft.reserveMajeurs);
    this.typologies.set(draft.typologies);
    this.emplacementId.set(draft.emplacementId);
    if (draft.windows.length > 0) {
      this.restoredHours.set({
        windows: draft.windows,
        weekdays: draft.weekdays,
        laidEffectif: draft.laidEffectif,
      });
    }
  }

  protected toggleTypologie(id: string, selected: boolean): void {
    this.typologies.update((ids) =>
      selected ? [...new Set([...ids, id])] : ids.filter((each) => each !== id),
    );
  }

  protected setWindow(index: number, patch: Partial<CreationWindow>): void {
    this.windows.update((windows) =>
      windows.map((window, i) => (i === index ? { ...window, ...patch } : window)),
    );
  }

  /** A headcount typed: zero, or nothing, closes the window. */
  protected onEffectif(index: number, event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    const effectif = Math.max(0, Math.trunc(Number(value) || 0));
    this.setWindow(index, { effectif, open: effectif > 0 });
  }

  protected toggleWeekday(day: number, open: boolean): void {
    this.weekdays.update((days) =>
      days.map((weekday) => (weekday.day === day ? { ...weekday, open } : weekday)),
    );
  }

  protected weekdayLabel(day: number): string {
    switch (day) {
      case 1:
        return $localize`:@@common.weekday.monday:Lundi`;
      case 2:
        return $localize`:@@common.weekday.tuesday:Mardi`;
      case 3:
        return $localize`:@@common.weekday.wednesday:Mercredi`;
      case 4:
        return $localize`:@@common.weekday.thursday:Jeudi`;
      case 5:
        return $localize`:@@common.weekday.friday:Vendredi`;
      case 6:
        return $localize`:@@common.weekday.saturday:Samedi`;
      default:
        return $localize`:@@common.weekday.sunday:Dimanche`;
    }
  }

  /** « Nouveau lieu… » : the location form over this one, what it created then chosen. */
  protected async chooseLocation(value: string | null): Promise<void> {
    if (value !== NEW_LOCATION) {
      this.emplacementId.set(value);
      return;
    }
    const created = await createLocation(this.dialog, this.store);
    this.emplacementId.set(created ?? this.emplacementId());
  }

  /**
   * Writes the stand, then its row of the grid — unless the last step was left
   * as laid, which a new stand already is. Two calls: when the second fails,
   * the stand is kept and a retry sends its hours alone.
   *
   * `another`, « Créer et en ajouter un autre »: the wizard stays open on its
   * first step for the next stand, its location, categories, headcounts and
   * hours kept — ten similar stands are typed without laying them again.
   */
  protected async create(another = false): Promise<void> {
    if (!this.identityValid() || !this.typologiesValid() || this.saving()) {
      return;
    }
    this.saving.set(true);
    this.hoursError.set('');
    let id = this.createdId();
    try {
      const stand = this.standToWrite();
      if (id === null) {
        const written = await this.store.save('stands', stand, null);
        if (written.id === null || written.id === undefined) {
          return;
        }
        id = String(written.id);
        this.createdId.set(id);
      }
      if (
        this.windows().length > 0 &&
        !isDefaultOpening(this.windows(), this.weekdays(), this.laidEffectif())
      ) {
        await this.saveHours(id);
      }
      const nom = stand.nom;
      const label = $localize`:@@stands.entityLabel:Stand`;
      this.notifications.notify({
        title: $localize`:@@crud.created:Création de ${label}:label: « ${nom}:nom: » effectuée.`,
        variant: 'success',
        timeout: 4000,
      });
      if (another) {
        // The stand is saved; what stays in the wizard drafts the next one.
        this.formDraft.ignore();
        this.startAnother();
      } else {
        this.formDraft.complete();
        this.dialogRef.close(id);
      }
    } catch (error) {
      if (id !== null) {
        this.hoursError.set(
          $localize`:@@stands.creation.horairesEchec:Le stand est créé, mais ses horaires n'ont pas été enregistrés. « Réessayer » les envoie seuls ; « Annuler » ouvre sa fiche, où les saisir.`,
        );
      }
      this.crud.reportError(error);
    } finally {
      this.saving.set(false);
    }
  }

  /** Back to the first step, the name and the code emptied, everything else kept. */
  private startAnother(): void {
    this.nom.set('');
    this.code.set('');
    this.createdId.set(null);
    const stepper = this.stepper();
    if (stepper) {
      stepper.selectedIndex = 0;
    }
    this.carriedOver.set(this.draftState());
  }

  /** The stand of the first three steps, its bounds widened to what the windows ask. */
  private standToWrite(): Stand {
    const bounds = creationBounds(this.windows(), {
      min: this.effectifMin(),
      max: this.effectifMax(),
    });
    return versStand(
      {
        ...toDraft(null),
        nom: this.nom(),
        code: this.code(),
        effectifMin: Math.min(this.effectifMin(), bounds.min),
        effectifMax: Math.max(this.effectifMax(), bounds.max),
        reserveMajeurs: this.reserveMajeurs(),
        typologiesProposees: this.typologies(),
        emplacementId: this.emplacementId(),
      },
      this.store.emplacements(),
    );
  }

  /** The stand's row of a grid, saved through `PUT /api/ouvertures-stands/grille`. */
  private async saveHours(id: string): Promise<void> {
    const cells = creationCells(id, this.colonnes(), this.windows(), this.weekdays());
    const stamp = this.store.stands().find((each) => each.id === id)?.modifieLe ?? null;
    await this.standsApi.saveOpeningsGrid(
      saisie(cells, [id], this.colonnes(), { modifieLeParStand: new Map([[id, stamp]]) }),
    );
    await this.store.reload(['stands']);
  }

  /**
   * Once the stand is written, closing opens its fiche: it exists, whatever
   * became of its hours. Before, closing a modified wizard asks first.
   */
  protected cancel(): void {
    const id = this.createdId();
    if (id === null) {
      void this.formDraft.close();
      return;
    }
    this.formDraft.complete();
    this.dialogRef.close(id);
  }
}
