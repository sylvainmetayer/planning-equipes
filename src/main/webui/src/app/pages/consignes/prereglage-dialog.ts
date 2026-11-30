import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { ConsignesApi, PrereglageConsigneSaisi } from '../../core/api/consignes-api';
import { ConsignesStore } from '../../core/consignes.store';
import { NotificationService } from '../../core/notification.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import { askStaleChoice, isStaleWrite, notifyStaleReloaded } from '../../shared/stale-write';
import { normaliseHour } from '../../core/horaire-stand';
import { formatHeure } from '../../core/time-of-day';
import { PrereglageConsigne } from '../../core/models';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { SolverJobService } from '../../core/solver-job.service';
import { ConsigneRepasFields } from './consigne-repas-fields';
import {
  erreursRepas,
  fenetresDemandees,
  fenetresSaisies,
  formatFenetresSaisie,
  parseFenetresSaisie,
  repasDemande,
  repasSaisie,
} from './consignes';
import { RequiredFields } from '../../core/required-fields';

export interface PrereglageDialogData {
  prereglage: PrereglageConsigne | null;
}

/**
 * One preset — « Plan canicule » — its band, its motif, its default windows
 * on one line, the way the series dialog reads a day, and the meal windows a
 * consigne made from it restates. Nothing is laid on a date here: a preset
 * changes nothing until a consigne is made from it.
 */
@Component({
  selector: 'app-prereglage-dialog',
  imports: [
    FormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    ConsigneRepasFields,
  ],
  templateUrl: './prereglage-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PrereglageDialog {
  protected readonly editingLocked = inject(SolverJobService).editingLocked;
  protected readonly dialogRef =
    inject<MatDialogRef<PrereglageDialog, PrereglageConsigne | null>>(MatDialogRef);
  private readonly data = inject<PrereglageDialogData>(MAT_DIALOG_DATA);
  private readonly api = inject(ConsignesApi);
  private readonly crud = inject(ReferenceCrudService);
  private readonly confirm = inject(ConfirmService);
  private readonly store = inject(ConsignesStore);
  private readonly notifications = inject(NotificationService);

  protected readonly editingId = this.data.prereglage?.id ?? null;
  protected readonly nom = signal(this.data.prereglage?.nom ?? '');
  protected readonly fermetureDebut = signal(
    formatHeure(this.data.prereglage?.fermetureDebut ?? '12:00'),
  );
  protected readonly fermetureFin = signal(
    this.data.prereglage ? formatHeure(this.data.prereglage.fermetureFin) : '18:00',
  );
  protected readonly motif = signal(this.data.prereglage?.motif ?? '');
  protected readonly ligne = signal(
    this.data.prereglage
      ? formatFenetresSaisie(fenetresSaisies(this.data.prereglage.fenetres))
      : '',
  );
  protected readonly repas = signal(repasSaisie(this.data.prereglage?.repas ?? null));
  protected readonly enregistrement = signal(false);

  protected readonly formTitle = this.editingId
    ? $localize`:@@consignes.prereglage.form.editTitle:Modifier le préréglage`
    : $localize`:@@consignes.prereglage.form.newTitle:Nouveau préréglage`;

  /** The windows line read back, `null` while it cannot be read. */
  protected readonly fenetres = computed(() =>
    this.ligne().trim() === '' ? [] : parseFenetresSaisie(this.ligne()),
  );
  protected readonly invalide = computed(
    () =>
      this.nom().trim() === '' ||
      this.motif().trim() === '' ||
      normaliseHour(this.fermetureDebut()) === null ||
      (this.fermetureFin() !== '' && normaliseHour(this.fermetureFin()) === null) ||
      this.fenetres() === null ||
      erreursRepas(this.repas()).length > 0,
  );

  /** A name, the start of the band and a reason: the submit names what is missing, never a greyed button. */
  protected readonly requiredFields = new RequiredFields(
    () => [
      {
        libelle: $localize`:@@consignes.prereglage.field.nom:Nom`,
        manquant: this.nom().trim() === '',
        nom: 'nom',
      },
      {
        libelle: $localize`:@@consignes.form.fermetureDebut:Fermé à partir de`,
        manquant: this.fermetureDebut().trim() === '',
        nom: 'fermetureDebut',
      },
      {
        libelle: $localize`:@@consignes.form.motif:Motif`,
        manquant: this.motif().trim() === '',
        nom: 'motif',
      },
    ],
    () => this.invalide(),
  );

  protected async save(): Promise<void> {
    const fenetres = this.fenetres();
    if (this.enregistrement() || !this.requiredFields.check() || fenetres === null) {
      return;
    }
    const prereglage = {
      nom: this.nom().trim(),
      fermetureDebut: this.fermetureDebut(),
      fermetureFin: this.fermetureFin() === '' ? null : this.fermetureFin(),
      motif: this.motif().trim(),
      fenetres: fenetresDemandees(fenetres),
      repas: repasDemande(this.repas()),
    };
    this.enregistrement.set(true);
    try {
      await this.write({ ...prereglage, modifieLe: this.data.prereglage?.modifieLe ?? null });
    } catch (error) {
      await this.answerError(prereglage, error);
    } finally {
      this.enregistrement.set(false);
    }
  }

  private async write(prereglage: PrereglageConsigneSaisi): Promise<void> {
    const written =
      this.editingId !== null
        ? await this.api.updatePrereglage(this.editingId, prereglage)
        : await this.api.createPrereglage(prereglage);
    this.dialogRef.close(written);
  }

  /** A preset written since the form opened is answered with a choice (issue #362), any other refusal with its message. */
  private async answerError(prereglage: PrereglageConsigneSaisi, error: unknown): Promise<void> {
    if (!isStaleWrite(error)) {
      this.crud.reportError(error);
      return;
    }
    const choix = await askStaleChoice(this.confirm, error);
    if (choix === 'overwrite') {
      try {
        await this.write({ ...prereglage, modifieLe: null });
      } catch (again) {
        this.crud.reportError(again);
      }
    } else if (choix === 'reload') {
      await this.store.reload();
      notifyStaleReloaded(this.notifications);
      this.dialogRef.close(null);
    } else {
      this.crud.reportError(error);
    }
  }
}
