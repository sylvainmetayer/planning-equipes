import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { ComptesApi } from '../../core/api/comptes-api';
import { errorMessage } from '../../core/error-message';
import { ResultatResponsables } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { RequiredFields } from '../../core/required-fields';

/**
 * « Inviter des responsables de stand en lot » of the Comptes card: a pasted list
 * « address ; stands » is read first (nothing written), then confirmed. Each line is
 * done by the gestures the card already has — the account, its right, its invitation.
 */
@Component({
  selector: 'app-responsables-batch',
  imports: [MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="comptes-lot" aria-labelledby="comptes-lot-titre">
      <h3 id="comptes-lot-titre" i18n="@@comptes.lot.titre">Inviter des responsables de stand en lot</h3>
      <p class="calendar-meta" i18n="@@comptes.lot.aide">
        Une personne par ligne : l'adresse, un point-virgule (ou une tabulation), puis les stands de l'édition en
        cours, par leur nom, séparés par des virgules. Rien ne part avant votre confirmation.
      </p>
      <form class="comptes-ajout" (submit)="$event.preventDefault(); preview()">
        <mat-form-field>
          <mat-label i18n="@@comptes.lot.liste">Adresse ; stands</mat-label>
          <textarea matInput name="text" rows="6" autocomplete="off" [value]="text()" (input)="edit($any($event.target).value)"></textarea>
        </mat-form-field>
        @if (required.message(); as manque) {
          <p class="status-paragraph" role="alert">{{ manque }}</p>
        }
        <button class="write-action" matButton="filled" type="submit" [disabled]="busy()">
          <mat-icon>fact_check</mat-icon>
          <ng-container i18n="@@comptes.lot.apercu">Aperçu</ng-container>
        </button>
      </form>
      @if (resultat(); as r) {
        <p class="status-paragraph" role="status">
          @if (r.applique) {
            <ng-container i18n="@@comptes.lot.fait">Fait : {{ comptes() }} compte(s) créé(s), {{ droits() }} droit(s) accordé(s), {{ invitations() }} invitation(s) envoyée(s), {{ refus() }} ligne(s) refusée(s).</ng-container>
          } @else {
            <ng-container i18n="@@comptes.lot.prevu">À faire : {{ comptes() }} compte(s) à créer, {{ droits() }} droit(s) à accorder, {{ invitations() }} invitation(s) à envoyer. {{ refus() }} ligne(s) refusée(s).</ng-container>
          }
        </p>
        <ul class="comptes-liste">
          @for (ligne of r.lignes; track ligne.numero) {
            <li>
              <strong i18n="@@comptes.lot.ligne">Ligne {{ ligne.numero }}</strong>
              @if (ligne.email) {
                · {{ ligne.email }}
              }
              @if (ligne.stands.length > 0) {
                · {{ ligne.stands.join(', ') }}
              }
              <div class="calendar-meta">
                @if (ligne.refus) {
                  {{ ligne.refus }}
                } @else {
                  @if (ligne.compteACreer && r.applique) {
                    <ng-container i18n="@@comptes.lot.cree">compte créé</ng-container>
                  } @else if (ligne.compteACreer) {
                    <ng-container i18n="@@comptes.lot.creer">compte à créer</ng-container>
                  } @else {
                    <ng-container i18n="@@comptes.lot.existant">compte existant</ng-container>
                  }
                  @if (!ligne.droitAAccorder) {
                    · <ng-container i18n="@@comptes.lot.rien">rien à faire : stands déjà accordés</ng-container>
                  } @else if (ligne.droitExistant) {
                    · <ng-container i18n="@@comptes.lot.ajoutes">stands ajoutés : {{ ligne.standsAjoutes.join(', ') }}</ng-container>
                  } @else if (r.applique) {
                    · <ng-container i18n="@@comptes.lot.droitAccorde">droit accordé</ng-container>
                  } @else {
                    · <ng-container i18n="@@comptes.lot.droit">droit de responsable de stand</ng-container>
                  }
                  @if (ligne.invitationAEnvoyer && r.applique) {
                    · <ng-container i18n="@@comptes.lot.invitationEnvoyee">invitation envoyée</ng-container>
                  } @else if (ligne.invitationAEnvoyer) {
                    · <ng-container i18n="@@comptes.lot.invitation">invitation par e-mail</ng-container>
                  }
                }
              </div>
            </li>
          }
        </ul>
        @if (!r.applique && accepted() > 0) {
          <button class="write-action" matButton="filled" type="button" [disabled]="busy()" (click)="apply()">
            <mat-icon>forward_to_inbox</mat-icon>
            <ng-container i18n="@@comptes.lot.confirmer">Confirmer et envoyer</ng-container>
          </button>
        }
      }
    </section>
  `,
})
export class ResponsablesBatch {
  private readonly api = inject(ComptesApi);
  private readonly notifications = inject(NotificationService);

  /** Raised after the lot was applied, for the card to read its list again. */
  readonly applied = output<void>();

  protected readonly text = signal('');
  protected readonly busy = signal(false);
  protected readonly resultat = signal<ResultatResponsables | null>(null);

  protected readonly required = new RequiredFields(() => [
    {
      libelle: $localize`:@@comptes.lot.liste:Adresse ; stands`,
      manquant: this.text().trim() === '',
      nom: 'text',
    },
  ]);

  private readonly lignes = computed(() => this.resultat()?.lignes ?? []);
  protected readonly accepted = computed(
    () => this.lignes().filter((l) => !l.refus && l.droitAAccorder).length,
  );
  protected readonly comptes = computed(() => this.lignes().filter((l) => l.compteACreer).length);
  protected readonly droits = computed(() => this.lignes().filter((l) => l.droitAAccorder).length);
  protected readonly invitations = computed(
    () => this.lignes().filter((l) => l.invitationAEnvoyer).length,
  );
  protected readonly refus = computed(() => this.lignes().filter((l) => l.refus).length);

  /** An edited list is no longer the one that was read: the confirmation goes with the preview. */
  protected edit(text: string): void {
    this.text.set(text);
    this.resultat.set(null);
  }

  protected async preview(): Promise<void> {
    if (!this.required.check()) {
      return;
    }
    await this.run(async () => this.resultat.set(await this.api.previewResponsables(this.text())));
  }

  protected async apply(): Promise<void> {
    await this.run(async () => {
      this.resultat.set(await this.api.inviteResponsables(this.text()));
      // The pasted list is done: leaving it would invite a second, duplicate run.
      this.text.set('');
      this.applied.emit();
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@crud.error:Erreur`,
        message: errorMessage(error),
        variant: 'error',
      });
    } finally {
      this.busy.set(false);
    }
  }
}
