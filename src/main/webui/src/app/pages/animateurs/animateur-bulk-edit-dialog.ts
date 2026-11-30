import { COMPETENCE_LEVELS, libelleNiveau } from '../../core/niveau-competence';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatChipsModule } from '@angular/material/chips';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { ModeBooleen, ModeListe } from '../../core/bulk-edit';
import { labelAnimateursPluriel } from '../../core/entity-labels';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { SolverJobService } from '../../core/solver-job.service';
import { injectGelReferentiel } from '../../core/gel-referentiel.store';
import { GelNotice } from '../../shared/gel-notice';
import { Animateur } from '../../core/models';
import {
  AnimateurBulkPatch,
  ModeEntree,
  appliquerPatchAnimateur,
  patchAnimateurEstVide,
  patchAnimateurVide,
} from './animateur-bulk-edit';

export interface AnimateurBulkEditData {
  animateurs: Animateur[];
}

/**
 * Bulk edit of the selected animateurs: appreciation, souhaits, manager flag and
 * unavailable days. Every field defaults to "ne pas modifier", so only what the
 * user explicitly changes is written — the rest keeps each animateur's own
 * value. Identity and birth date are deliberately absent: they are per-person
 * data, and the minor/adult status derives from the birth date.
 */
@Component({
  selector: 'app-animateur-bulk-edit-dialog',
  imports: [
    DatePipe,
    FormsModule,
    MatChipsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatIconModule,
    GelNotice,
  ],
  templateUrl: './animateur-bulk-edit-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AnimateurBulkEditDialog {
  protected readonly libelleNiveau = libelleNiveau;

  protected readonly niveaux = COMPETENCE_LEVELS;
  protected readonly store = inject(ReferenceDataStore);
  protected readonly jobs = inject(SolverJobService);
  /** Editing is disabled while a solve/analysis runs, to avoid corrupting the data it reads. */
  protected readonly editingLocked = this.jobs.editingLocked;
  private readonly gel = injectGelReferentiel();
  /**
   * A COMPETENCES freeze (ADR 0052) covers the appreciation of the animateurs
   * already in the roster — every row of a bulk edit: that section is closed,
   * the manager flag, the souhaits and the days off stay open.
   */
  protected readonly competencesFrozen = computed(() => this.gel.isFrozen('COMPETENCES'));

  protected readonly dialogRef =
    inject<MatDialogRef<AnimateurBulkEditDialog, boolean>>(MatDialogRef);
  private readonly data = inject<AnimateurBulkEditData>(MAT_DIALOG_DATA);
  private readonly crud = inject(ReferenceCrudService);

  protected readonly patch = signal<AnimateurBulkPatch>(patchAnimateurVide());
  /**
   * The days that can be marked off: those carrying a timeslot. A day typed
   * freely could fall on a gap of the event, and the next applied declaration
   * would erase it (AGENTS.md, « An edition's dates are derived »).
   */
  protected readonly eventDays = computed(() =>
    [...new Set(this.store.creneaux().map((creneau) => creneau.date))].sort((a, b) =>
      a.localeCompare(b),
    ),
  );
  protected readonly rienAModifier = computed(() => patchAnimateurEstVide(this.patch()));
  protected readonly enCours = signal(false);

  protected readonly modesBooleen: { value: ModeBooleen; label: string }[] = [
    { value: 'INCHANGE', label: $localize`:@@bulk.mode.inchange:Ne pas modifier` },
    { value: 'OUI', label: $localize`:@@common.oui:Oui` },
    { value: 'NON', label: $localize`:@@common.non:Non` },
  ];
  protected readonly modesEntree: { value: ModeEntree; label: string }[] = [
    { value: 'AUCUN', label: $localize`:@@bulk.mode.inchange:Ne pas modifier` },
    { value: 'AJOUTER', label: $localize`:@@bulk.mode.ajouter:Ajouter` },
    { value: 'RETIRER', label: $localize`:@@bulk.mode.retirer:Retirer` },
  ];
  protected readonly modesListe: { value: ModeListe; label: string }[] = [
    ...this.modesEntree,
    { value: 'REMPLACER', label: $localize`:@@bulk.mode.remplacer:Remplacer` },
  ];

  protected readonly formTitle = $localize`:@@animateurs.bulk.title:Modifier ${this.data.animateurs.length}:count: animateurs`;

  protected update(patch: Partial<AnimateurBulkPatch>): void {
    this.patch.update((courant) => ({ ...courant, ...patch }));
  }

  protected toggleDay(jour: string, selected: boolean): void {
    const { mode, jours } = this.patch().indisponibilite;
    const next = jours.filter((day) => day !== jour);
    this.update({ indisponibilite: { mode, jours: selected ? [...next, jour] : next } });
  }

  protected async save(): Promise<void> {
    if (this.rienAModifier() || this.enCours()) {
      return;
    }
    const patch = this.competencesFrozen()
      ? { ...this.patch(), competence: patchAnimateurVide().competence }
      : this.patch();
    const payloads = this.data.animateurs.map((animateur) =>
      appliquerPatchAnimateur(animateur, patch),
    );
    this.enCours.set(true);
    try {
      if ((await this.crud.saveMany('animateurs', payloads, labelAnimateursPluriel())) > 0) {
        this.dialogRef.close(true);
      }
    } finally {
      this.enCours.set(false);
    }
  }
}
