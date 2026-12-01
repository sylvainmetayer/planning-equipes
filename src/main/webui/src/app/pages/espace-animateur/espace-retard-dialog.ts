import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatRadioModule } from '@angular/material/radio';
import { NouveauSignalement } from '../../core/models';
import { DELAYS, delayLabel } from '../../core/signalement-wording';
import { PosteSignalable } from './espace-signalement-dialog';

export interface RetardDialogData {
  /** ISO date of the day. */
  date: string;
  poste: PosteSignalable;
}

/**
 * « J'arriverai en retard » — one seat, one approximate duration from a closed
 * list. A declaration of the person themselves: it clocks nobody in, and the
 * organisation decides what to do with it.
 */
@Component({
  selector: 'app-espace-retard-dialog',
  imports: [MatButtonModule, MatDialogModule, MatRadioModule],
  template: `
    <h2 mat-dialog-title i18n="@@espace.signalement.retard.titre">J'arriverai en retard</h2>
    <mat-dialog-content>
      <p>{{ data.poste.libelle }}</p>
      <p class="espace-signalement-question" i18n="@@espace.signalement.retard.question">De combien environ ?</p>
      <mat-radio-group
        class="espace-signalement-choix"
        [value]="minutes()"
        (change)="minutes.set($event.value)"
        aria-label="Durée du retard"
        i18n-aria-label="@@espace.signalement.retard.label"
      >
        @for (candidat of delays; track candidat) {
          <mat-radio-button [value]="candidat">{{ libelle(candidat) }}</mat-radio-button>
        }
      </mat-radio-group>
      <p class="espace-signalement-aide" i18n="@@espace.signalement.retard.aide">
        L'organisation est prévenue et décide : votre planning ne change pas.
      </p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton mat-dialog-close i18n="@@espace.signalement.renoncer">Renoncer</button>
      <button matButton="filled" (click)="send()" i18n="@@espace.signalement.envoyer">Prévenir l'organisation</button>
    </mat-dialog-actions>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EspaceRetardDialog {
  protected readonly data = inject<RetardDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<EspaceRetardDialog, NouveauSignalement>);

  protected readonly delays = DELAYS;
  protected readonly minutes = signal(30);

  protected libelle(minutes: number): string {
    return delayLabel(minutes);
  }

  protected send(): void {
    this.ref.close({
      portee: 'POSTE',
      date: this.data.date,
      creneauId: this.data.poste.creneauId,
      standId: this.data.poste.standId,
      motif: null,
      delayMinutes: this.minutes(),
    });
  }
}
