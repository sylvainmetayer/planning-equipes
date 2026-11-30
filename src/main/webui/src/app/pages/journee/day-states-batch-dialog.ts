import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ValidationsApi } from '../../core/api/validations-api';
import { parseDateKey } from '../../core/date-utils';
import { errorMessage } from '../../core/error-message';
import { intlLocale } from '../../core/locale';
import { BatchReport, DayPreview, DayState, PrerequisValidation } from '../../core/models';
import { ValidationsStore } from '../../core/validations.store';
import { ConfirmService } from '../../shared/confirm-dialog';
import { StatusMessage } from '../../shared/status-message';
import {
  daysConcerned,
  defaultPassed,
  issueLabel,
  needsConfirmation,
  reasonLabel,
  reportSentence,
} from './day-states-batch';
import { libellePrerequis } from './validation-prerequis';

export interface DayStatesBatchDialogData {
  /** First day of the range, `AAAA-MM-JJ`. */
  debut: string;
  /** Last day, `AAAA-MM-JJ`. */
  fin: string;
}

/**
 * Several days to one state in one gesture — « relire » or « figer » a week:
 * the preview first (each day, its state, what is still to check, and the
 * choice to pass it), then one write per day by the rules of a single day, then
 * what became of each. Not atomic, like an import: a refusal leaves the days
 * before it moved, and the report says so.
 */
@Component({
  selector: 'app-day-states-batch-dialog',
  imports: [
    StatusMessage,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
  ],
  template: `
    <h2 mat-dialog-title i18n="@@journee.lot.titre">Plusieurs journées d'un coup</h2>
    <mat-dialog-content>
      @if (chargement()) {
        <mat-progress-bar mode="indeterminate" />
      }
      <app-status-message [text]="erreur()" tone="error" />

      @if (bilan(); as rapport) {
        <p role="status">{{ phraseBilan() }}</p>
        <ul class="journee-lot-liste">
          @for (resultat of rapport.jours; track resultat.jour) {
            <li>
              <strong>{{ dateLabel(resultat.jour) }}</strong> : {{ issue(resultat.issue) }}
              @if (raison(resultat)) {
                <span> ({{ raison(resultat) }})</span>
              }
            </li>
          }
        </ul>
      } @else {
        <mat-button-toggle-group
          [value]="etat()"
          (change)="etat.set($event.value)"
          aria-label="État des journées"
          i18n-aria-label="@@journee.lot.etat"
        >
          <mat-button-toggle value="A_RELIRE" i18n="@@journee.relecture.aRelire">À relire</mat-button-toggle>
          <mat-button-toggle value="RELUE" i18n="@@journee.etat.relue">Relue</mat-button-toggle>
          <mat-button-toggle value="FIGEE" i18n="@@journee.etat.figee">Figée</mat-button-toggle>
        </mat-button-toggle-group>
        @if (etat() !== 'A_RELIRE') {
          <mat-form-field subscriptSizing="dynamic" appearance="outline" class="journee-lot-commentaire">
            <mat-label i18n="@@journee.validation.commentaire.label">Commentaire de relecture</mat-label>
            <input matInput [value]="commentaire()" (input)="commentaire.set($any($event.target).value)" maxlength="500" />
            <mat-hint i18n="@@journee.lot.commentaire.hint">Facultatif, pour chaque journée posée</mat-hint>
          </mat-form-field>
        }
        <ul class="journee-lot-liste">
          @for (jour of jours(); track jour.jour) {
            <li>
              @if (jour.sansCreneau) {
                <strong>{{ dateLabel(jour.jour) }}</strong>
                <span i18n="@@journee.lot.sansCreneau"> : aucun créneau, ignorée.</span>
              } @else {
                <mat-checkbox [checked]="passees().has(jour.jour)" (change)="basculer(jour.jour, $event.checked)">
                  <strong>{{ dateLabel(jour.jour) }}</strong>
                  <span> · {{ etatLabel(jour.etat) }}</span>
                </mat-checkbox>
                @for (item of manquants(jour); track item.code) {
                  <span class="journee-lot-manque"> · {{ libelle(item) }}</span>
                }
              }
            </li>
          }
        </ul>
        <p class="journee-validation-note" i18n="@@journee.lot.passer">
          Une case cochée passe la journée. Un prérequis manquant n'empêche rien : décochez pour l'inclure.
        </p>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      @if (bilan()) {
        <button matButton type="button" (click)="fermer()" i18n="@@common.close">Fermer</button>
      } @else {
        <button matButton type="button" (click)="fermer()" i18n="@@common.cancel">Annuler</button>
        <button class="write-action" matButton="filled" type="button" [disabled]="occupe() || chargement()" (click)="apply()">
          <mat-icon>fact_check</mat-icon>
          <ng-container i18n="@@journee.lot.appliquer">Appliquer aux journées</ng-container>
        </button>
      }
    </mat-dialog-actions>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DayStatesBatchDialog implements OnInit {
  protected readonly data = inject<DayStatesBatchDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject<MatDialogRef<DayStatesBatchDialog, string>>(MatDialogRef);
  private readonly api = inject(ValidationsApi);
  private readonly store = inject(ValidationsStore);
  private readonly confirm = inject(ConfirmService);

  protected readonly jours = signal<DayPreview[]>([]);
  protected readonly passees = signal<ReadonlySet<string>>(new Set());
  protected readonly etat = signal<DayState>('RELUE');
  protected readonly commentaire = signal('');
  protected readonly chargement = signal(true);
  protected readonly occupe = signal(false);
  protected readonly erreur = signal('');
  protected readonly bilan = signal<BatchReport | null>(null);
  protected readonly phraseBilan = computed(() => {
    const rapport = this.bilan();
    return rapport ? reportSentence(rapport) : '';
  });

  async ngOnInit(): Promise<void> {
    try {
      const jours = await this.api.previewRange(this.data.debut, this.data.fin);
      this.jours.set(jours);
      this.passees.set(new Set(defaultPassed(jours)));
    } catch (error) {
      this.erreur.set(errorMessage(error));
    } finally {
      this.chargement.set(false);
    }
  }

  protected basculer(jour: string, passee: boolean): void {
    const next = new Set(this.passees());
    if (passee) {
      next.add(jour);
    } else {
      next.delete(jour);
    }
    this.passees.set(next);
  }

  protected async apply(): Promise<void> {
    const etat = this.etat();
    const count = daysConcerned(this.jours(), this.passees());
    if (needsConfirmation(etat)) {
      const confirmed = await this.confirm.ask({
        title: $localize`:@@journee.lot.figer.titre:Figer ${count}:nombre: journée(s) ?`,
        message: $localize`:@@journee.lot.figer.message:« Figée » pose un verrou par journée, visible dans Règles du planning, onglet Verrouillages : aucun calcul ne touchera plus à leurs sièges. Vous pouvez les rendre à « Relue » à tout moment.`,
        confirmLabel: $localize`:@@journee.lot.figer.confirmer:Verrouiller les journées`,
      });
      if (!confirmed) {
        return;
      }
    }
    this.occupe.set(true);
    this.erreur.set('');
    try {
      this.bilan.set(
        await this.store.setRange(this.data.debut, {
          etat,
          jusqua: this.data.fin,
          commentaire: etat === 'A_RELIRE' ? null : this.commentaire() || null,
          passer: [...this.passees()],
        }),
      );
    } catch (error) {
      this.erreur.set(errorMessage(error));
    } finally {
      this.occupe.set(false);
    }
  }

  protected fermer(): void {
    const rapport = this.bilan();
    this.dialogRef.close(rapport ? reportSentence(rapport) : undefined);
  }

  protected manquants(jour: DayPreview): PrerequisValidation[] {
    return jour.prerequis.filter((item) => item.connu && !item.satisfait);
  }

  protected libelle(item: PrerequisValidation): string {
    return libellePrerequis(item);
  }

  protected issue = issueLabel;
  protected raison = reasonLabel;

  protected etatLabel(etat: DayState): string {
    return etat === 'FIGEE'
      ? $localize`:@@journee.relecture.figee:Figée`
      : etat === 'RELUE'
        ? $localize`:@@journee.etat.relue:Relue`
        : $localize`:@@journee.relecture.aRelire:À relire`;
  }

  protected dateLabel(jour: string): string {
    return parseDateKey(jour).toLocaleDateString(intlLocale(), {
      weekday: 'short',
      day: 'numeric',
      month: 'long',
    });
  }
}
