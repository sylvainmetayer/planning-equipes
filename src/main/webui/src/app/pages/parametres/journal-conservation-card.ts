import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { AdminApi } from '../../core/api/admin-api';
import { errorPrefix } from '../../core/error-message';
import { intlLocale } from '../../core/locale';
import { ConservationLineView } from '../../core/models';
import { StatusMessage } from '../../shared/status-message';

/**
 * « Journal de conservation » on Paramètres › Instance (administrator only): what the instance
 * purged or pseudonymised on its own — an edition deleted past its retention, accounts
 * pseudonymised — one line per operation, read-only, for the register of processing. The server
 * sends a nature, a moment, counts and an id: never a name, never an address.
 */
@Component({
  selector: 'app-journal-conservation-card',
  imports: [MatButtonModule, MatCardModule, MatIconModule, StatusMessage],
  template: `
    <mat-card appearance="outlined" class="page-card" id="journal-conservation">
      <mat-card-header>
        <h2 mat-card-title i18n="@@parametres.conservation.title">Journal de conservation</h2>
        <mat-card-subtitle i18n="@@parametres.conservation.subtitle">
          Ce que l'instance a purgé ou pseudonymisé, et les demandes d'une personne traitées, pour le registre. Ni nom ni
          adresse : la nature, la date, le nombre d'objets et l'identifiant concerné.
        </mat-card-subtitle>
      </mat-card-header>
      <mat-card-content>
        <app-status-message [text]="erreur()" tone="error" />
        @if (!chargement() && lignes().length === 0) {
          <p class="empty-hint" i18n="@@parametres.conservation.vide">Aucune purge ni pseudonymisation enregistrée.</p>
        }
        @if (lignes().length > 0) {
          <div class="table-wrapper">
          <table class="simple-table">
            <thead>
              <tr>
                <th scope="col" i18n="@@parametres.conservation.quand">Quand</th>
                <th scope="col" i18n="@@parametres.conservation.nature">Opération</th>
                <th scope="col" i18n="@@parametres.conservation.objet">Identifiant</th>
                <th scope="col" i18n="@@parametres.conservation.nombre">Objets</th>
              </tr>
            </thead>
            <tbody>
              @for (ligne of lignes(); track ligne.id) {
                <tr>
                  <td>{{ quand(ligne.survenuLe) }}</td>
                  <td>{{ nature(ligne) }}</td>
                  <td>{{ ligne.objetId ?? '' }}</td>
                  <td>{{ ligne.nombreObjets }}</td>
                </tr>
              }
            </tbody>
          </table>
          </div>
        }
      </mat-card-content>
      <mat-card-actions class="card-actions">
        <button matButton="outlined" type="button" [disabled]="chargement()" (click)="recharger()">
          <mat-icon>refresh</mat-icon>
          <ng-container i18n="@@common.refresh">Actualiser</ng-container>
        </button>
      </mat-card-actions>
    </mat-card>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class JournalConservationCard implements OnInit {
  private readonly adminApi = inject(AdminApi);

  protected readonly lignes = signal<ConservationLineView[]>([]);
  protected readonly chargement = signal(false);
  protected readonly erreur = signal('');

  ngOnInit(): void {
    void this.recharger();
  }

  protected async recharger(): Promise<void> {
    this.chargement.set(true);
    this.erreur.set('');
    try {
      this.lignes.set(await this.adminApi.conservationJournal());
    } catch (error) {
      this.lignes.set([]);
      this.erreur.set(errorPrefix(error));
    } finally {
      this.chargement.set(false);
    }
  }

  protected nature(ligne: ConservationLineView): string {
    switch (ligne.nature) {
      case 'EDITION_PURGEE':
        return $localize`:@@parametres.conservation.nature.edition:Édition purgée`;
      case 'COMPTE_PSEUDONYMISE':
        return $localize`:@@parametres.conservation.nature.compte:Comptes pseudonymisés`;
      case 'EXPORT_PERSONNE':
        return $localize`:@@parametres.conservation.nature.export:Données d'une personne exportées`;
      case 'ANONYMISATION_PERSONNE':
        return $localize`:@@parametres.conservation.nature.anonymisation:Personne anonymisée`;
      case 'SUPPRESSION_PERSONNE':
        return $localize`:@@parametres.conservation.nature.suppression:Personne effacée`;
      default:
        return ligne.nature;
    }
  }

  protected quand(iso: string): string {
    return new Date(iso).toLocaleString(intlLocale(), {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
  }
}
