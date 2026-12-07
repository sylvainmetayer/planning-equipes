import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { ConsignesApi } from '../../core/api/consignes-api';
import {
  ApercuConsigneJour,
  ConsigneEdition,
  LotConsignes,
  PrereglageConsigne,
} from '../../core/models';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { SolverJobService } from '../../core/solver-job.service';
import { libelleDate } from '../../core/consigne-wording';

export interface ConsigneLotData {
  /** The consignes ticked in the table: days to come only. */
  consignes: ConsigneEdition[];
  prereglages: PrereglageConsigne[];
}

/**
 * « Modifier la sélection » on the Consignes table: the band, the motif or
 * the preset of several days in one gesture. A field left empty keeps what
 * each day carries. Previewed first, like laying and lifting.
 */
@Component({
  selector: 'app-consigne-lot-dialog',
  imports: [
    FormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
  ],
  templateUrl: './consigne-lot-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConsigneLotDialog {
  protected readonly editingLocked = inject(SolverJobService).editingLocked;
  protected readonly dialogRef = inject<MatDialogRef<ConsigneLotDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<ConsigneLotData>(MAT_DIALOG_DATA);
  private readonly api = inject(ConsignesApi);
  private readonly crud = inject(ReferenceCrudService);

  protected readonly fermetureDebut = signal('');
  protected readonly fermetureFin = signal('');
  protected readonly motif = signal('');
  protected readonly prereglage = signal<string | null>(null);
  protected readonly apercu = signal<ApercuConsigneJour[] | null>(null);
  protected readonly busy = signal(false);

  protected readonly jours = this.data.consignes.map((each) => libelleDate(each.date)).join(', ');
  protected readonly empty = computed(
    () => !this.fermetureDebut() && !this.motif().trim() && !this.prereglage(),
  );
  /** An end without a start would be dropped by the server: say so instead. */
  protected readonly endAlone = computed(() => !!this.fermetureFin() && !this.fermetureDebut());

  /** Any change voids the preview: its figures are what « Enregistrer » confirms. */
  protected changed(): void {
    this.apercu.set(null);
  }

  protected preview(): Promise<void> {
    return this.run(async () => this.apercu.set(await this.api.apercuLot(this.lot())));
  }

  protected save(): Promise<void> {
    return this.run(async () => {
      await this.api.modifierLot(this.lot());
      this.dialogRef.close(true);
    });
  }

  protected libelleDate(date: string): string {
    return libelleDate(date);
  }

  private lot(): LotConsignes {
    return {
      dates: this.data.consignes.map((each) => each.date),
      fermetureDebut: this.fermetureDebut() || null,
      fermetureFin: this.fermetureDebut() ? this.fermetureFin() || null : null,
      motif: this.motif().trim() || null,
      prereglage: this.prereglage(),
      modifieLe: Object.fromEntries(
        this.data.consignes
          .filter((each) => each.modifieLe)
          .map((each) => [each.date, each.modifieLe!]),
      ),
    };
  }

  private async run(action: () => Promise<void>): Promise<void> {
    if (this.busy() || this.empty()) {
      return;
    }
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.crud.reportError(error);
    } finally {
      this.busy.set(false);
    }
  }
}
