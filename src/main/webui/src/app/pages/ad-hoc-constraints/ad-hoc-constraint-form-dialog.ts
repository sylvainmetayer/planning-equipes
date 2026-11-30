import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { SolverJobService } from '../../core/solver-job.service';
import { Animateur, ContrainteAdHoc, TypeContrainteAdHoc } from '../../core/models';
import { animateurNames, labelsOf } from '../../core/reference-labels';
import { HhmmPipe } from '../../shared/hhmm-pipe';
import { DraftBanner, FormDraft } from '../../shared/brouillon-dialog';
import { StatusMessage } from '../../shared/status-message';

const CONTRAINTE_TYPE_VALUES: TypeContrainteAdHoc[] = [
  'INCOMPATIBILITE',
  'AFFINITE',
  'ARRIVEE_GROUPEE',
];

/** Called lazily (never at module scope, see `app.ts`'s `buildNavGroups`). */
function contrainteTypeLabel(value: TypeContrainteAdHoc): string {
  switch (value) {
    case 'INCOMPATIBILITE':
      return $localize`:@@adHoc.type.incompatibilite:Incompatibilité`;
    case 'AFFINITE':
      return $localize`:@@adHoc.type.affinite:Affinité (paire à privilégier)`;
    case 'ARRIVEE_GROUPEE':
      return $localize`:@@adHoc.type.arriveeGroupee:Arrivée groupée (covoiturage, 2 à 4 animateurs)`;
  }
}

function contrainteTypes(): { value: TypeContrainteAdHoc; label: string }[] {
  return CONTRAINTE_TYPE_VALUES.map((value) => ({ value, label: contrainteTypeLabel(value) }));
}

/**
 * What an adjustment is called on screen, for want of a name: its type and the
 * animateurs it concerns (« Incompatibilité — Jean Dupont, Marie Martin »).
 * Its id is drawn per edition and tells a reader nothing. The names are
 * personal data: this may be shown, never logged (site/src/docs/installer/rgpd.md §7).
 */
export function adHocDescription(
  contrainte: Pick<ContrainteAdHoc, 'type' | 'animateursConcernes'>,
  animateurs: readonly Animateur[],
): string {
  const ids = (contrainte.animateursConcernes ?? []).map((animateur) => animateur.id);
  const names = labelsOf(animateurNames(animateurs), ids);
  const type = contrainteTypeLabel(contrainte.type);
  return names.length ? `${type} — ${names.join(', ')}` : type;
}

export interface ContrainteDraft {
  id: string;
  type: TypeContrainteAdHoc;
  creneauId: number | '';
  standId: string;
  raison: string;
  animateurIds: string[];
  /** The store's `modifieLe` at opening, sent back as the write's precondition (issue #362). */
  modifieLe: string | null;
}

export interface AdHocConstraintFormData {
  contrainte: ContrainteAdHoc | null;
}

/**
 * Add/edit dialog for a manual adjustment (a {@code ContrainteAdHoc}). The backend only exposes POST
 * (create without an id — the server draws one — or overwrite by id) and
 * DELETE, so editing always re-saves under the same id — `editingId` here only
 * drives the dialog title and the read-only id field, never a PUT-vs-POST
 * branch.
 */
@Component({
  selector: 'app-ad-hoc-constraint-form-dialog',
  imports: [
    DraftBanner,
    HhmmPipe,
    StatusMessage,
    FormsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatIconModule,
  ],
  templateUrl: './ad-hoc-constraint-form-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdHocConstraintFormDialog {
  protected readonly types = contrainteTypes();
  protected readonly store = inject(ReferenceDataStore);
  protected readonly jobs = inject(SolverJobService);
  /** Editing is disabled while a solve/analysis runs, to avoid corrupting the data it reads. */
  protected readonly editingLocked = this.jobs.editingLocked;

  protected readonly dialogRef =
    inject<MatDialogRef<AdHocConstraintFormDialog, boolean>>(MatDialogRef);
  private readonly data = inject<AdHocConstraintFormData>(MAT_DIALOG_DATA);
  private readonly crud = inject(ReferenceCrudService);

  protected readonly editingId = signal<string | null>(this.data.contrainte?.id ?? null);
  private readonly initial = toDraft(this.data.contrainte);
  protected readonly draft = signal<ContrainteDraft>(this.initial);
  /**
   * The interrupted entry — a session expired over a long reason — in
   * sessionStorage: it names animateurs, like the fiche animateur's.
   */
  protected readonly formDraft = new FormDraft<ContrainteDraft>({
    type: 'ajustement',
    recordId: this.data.contrainte?.id ?? null,
    modifieLe: this.initial.modifieLe,
    state: () => this.draft(),
    modified: () => JSON.stringify(this.draft()) !== JSON.stringify(this.initial),
    read: (raw) => readContrainteDraft(raw, this.data.contrainte?.id ?? null),
    precondition: (draft) => draft.modifieLe,
    apply: (draft) => this.draft.set(draft),
    dialogRef: this.dialogRef,
    cancelResult: false,
  });
  /** Describes the adjustment as it was loaded, since it has no name to show. */
  protected readonly formTitle = computed(() => {
    const contrainte = this.data.contrainte;
    if (!this.editingId() || !contrainte) {
      return $localize`:@@adHoc.form.newTitle:Nouvel ajustement manuel`;
    }
    const description = adHocDescription(contrainte, this.store.animateurs());
    return $localize`:@@adHoc.form.editTitle:Modifier l'ajustement : ${description}:description:`;
  });

  protected patch(patch: Partial<ContrainteDraft>): void {
    this.draft.update((draft) => ({ ...draft, ...patch }));
  }

  /**
   * A grouped arrival reads whole days: no timeslot, no stand — the server
   * refuses one that names either, so choosing the type clears both.
   */
  protected changeType(type: TypeContrainteAdHoc): void {
    this.patch(type === 'ARRIVEE_GROUPEE' ? { type, creneauId: '', standId: '' } : { type });
  }

  protected async save(): Promise<void> {
    const draft = this.draft();
    const contrainte: ContrainteAdHoc = {
      // Empty on creation: the server draws the id; set, it names the one to edit.
      id: draft.id,
      type: draft.type,
      animateursConcernes: draft.animateurIds.map((id) => ({ id })),
      creneau: draft.creneauId !== '' ? { id: draft.creneauId } : null,
      stand: draft.standId ? { id: draft.standId } : null,
      raison: draft.raison.trim(),
      // No author: the server records the account that creates it, and keeps it.
      modifieLe: draft.modifieLe,
    };
    // Always POST (create-or-overwrite): the backend has no PUT for this resource.
    if (
      await this.crud.save(
        'contraintes-ad-hoc',
        contrainte,
        null,
        $localize`:@@adHoc.entityLabel:Ajustement`,
        // Names animateurs: shown in the snack bar, the id in the notifications log.
        { text: adHocDescription(contrainte, this.store.animateurs()), personal: true },
        // Reloaded over a concurrent write: what was typed waits as the draft.
        () => this.formDraft.keep(),
      )
    ) {
      this.formDraft.complete();
      this.dialogRef.close(true);
    }
  }
}

/**
 * What the storage hands back, checked on its shape: `null` for anything the
 * form could not hold, or for another adjustment than the one opened.
 */
export function readContrainteDraft(raw: unknown, recordId: string | null): ContrainteDraft | null {
  if (typeof raw !== 'object' || raw === null) {
    return null;
  }
  const draft = raw as Record<string, unknown>;
  const valid =
    typeof draft['id'] === 'string' &&
    CONTRAINTE_TYPE_VALUES.includes(draft['type'] as TypeContrainteAdHoc) &&
    (draft['creneauId'] === '' || typeof draft['creneauId'] === 'number') &&
    typeof draft['standId'] === 'string' &&
    typeof draft['raison'] === 'string' &&
    Array.isArray(draft['animateurIds']) &&
    draft['animateurIds'].every((id) => typeof id === 'string') &&
    (draft['modifieLe'] === null || typeof draft['modifieLe'] === 'string');
  if (!valid || (recordId !== null && draft['id'] !== recordId)) {
    return null;
  }
  return draft as unknown as ContrainteDraft;
}

function toDraft(contrainte: ContrainteAdHoc | null): ContrainteDraft {
  if (!contrainte) {
    return {
      id: '',
      type: CONTRAINTE_TYPE_VALUES[0],
      creneauId: '',
      standId: '',
      raison: '',
      animateurIds: [],
      modifieLe: null,
    };
  }
  return {
    id: contrainte.id,
    modifieLe: contrainte.modifieLe ?? null,
    type: contrainte.type,
    creneauId: contrainte.creneau?.id ?? '',
    standId: contrainte.stand?.id ?? '',
    raison: contrainte.raison ?? '',
    animateurIds: (contrainte.animateursConcernes ?? []).map((animateur) => animateur.id),
  };
}
