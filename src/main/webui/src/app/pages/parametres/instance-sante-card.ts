import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { AdminApi } from '../../core/api/admin-api';
import { errorPrefix } from '../../core/error-message';
import { ReadinessLine } from '../../core/models';
import { NewWindowLink } from '../../shared/new-window-link';
import { StatusMessage } from '../../shared/status-message';

/**
 * « Prêt pour l'événement », on Paramètres › Instance (administrator only):
 * one line per check — mail, backup, legal notice, webhooks, active edition,
 * published plan… — with its state and, when it is not in order, the guide
 * that explains it. The server answers states, never a configuration value,
 * and makes no outgoing call to do so; the list is the one of the operations
 * guide's « Une semaine avant » table.
 *
 * <p>The words are the screen's own (`$localize` per code): the server's
 * French label is only the fallback for a check this build does not know.</p>
 */
@Component({
  selector: 'app-instance-sante-card',
  imports: [MatButtonModule, MatCardModule, MatIconModule, NewWindowLink, StatusMessage],
  template: `
    <mat-card appearance="outlined" class="page-card" id="instance-sante">
      <mat-card-header>
        <h2 mat-card-title i18n="@@parametres.sante.title">Prêt pour l'événement</h2>
        <mat-card-subtitle i18n="@@parametres.sante.subtitle">
          Ce que l'application sait vérifier d'elle-même, sans rien appeler à l'extérieur. Le reste de la liste est dans
          le guide d'exploitation.
        </mat-card-subtitle>
      </mat-card-header>
      <mat-card-content>
        <app-status-message [text]="erreur()" tone="error" />
        <ul class="sante-liste">
          @for (ligne of lignes(); track ligne.code) {
            <li>
              <mat-icon aria-hidden="true">{{ icone(ligne) }}</mat-icon>
              <span>{{ libelle(ligne) }}</span>
              <strong>{{ etat(ligne) }}</strong>
              @if (ligne.etat === 'ATTENTION' && ligne.code === 'MINORS_EMERGENCY_CONTACT' && ligne.compte !== null) {
                <span i18n="@@parametres.sante.mineursUrgence.compte">{ligne.compte, plural, =1 {1 mineur sans contact d'urgence} other {{{ ligne.compte }} mineurs sans contact d'urgence}}</span>
              }
              @if (ligne.detail !== null) {
                <span>{{ ligne.detail }}</span>
              }
              @if (ligne.etat === 'ATTENTION' && ligne.code === 'MINORS_AUTHORISATIONS' && ligne.compte !== null) {
                <span i18n="@@parametres.sante.mineursAutorisations.compte">{ligne.compte, plural, =1 {1 autorisation manquante} other {{{ ligne.compte }} autorisations manquantes}}</span>
              }
              @if (ligne.etat === 'ATTENTION') {
                <a [href]="guide(ligne)" target="_blank" rel="noopener" i18n="@@parametres.sante.guide">Voir le guide</a>
              }
            </li>
          }
        </ul>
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
export class InstanceSanteCard implements OnInit {
  private readonly adminApi = inject(AdminApi);

  protected readonly lignes = signal<ReadinessLine[]>([]);
  protected readonly chargement = signal(false);
  protected readonly erreur = signal('');

  ngOnInit(): void {
    void this.recharger();
  }

  protected async recharger(): Promise<void> {
    this.chargement.set(true);
    this.erreur.set('');
    try {
      this.lignes.set(await this.adminApi.instanceReadiness());
    } catch (error) {
      this.lignes.set([]);
      this.erreur.set(errorPrefix(error));
    } finally {
      this.chargement.set(false);
    }
  }

  protected icone(ligne: ReadinessLine): string {
    return { OK: 'check_circle', ATTENTION: 'error', NOT_APPLICABLE: 'remove_circle_outline' }[
      ligne.etat
    ];
  }

  protected etat(ligne: ReadinessLine): string {
    switch (ligne.etat) {
      case 'OK':
        return $localize`:@@parametres.sante.etat.ok:En ordre`;
      case 'ATTENTION':
        return $localize`:@@parametres.sante.etat.attention:À vérifier`;
      default:
        return $localize`:@@parametres.sante.etat.sansObjet:Sans objet`;
    }
  }

  protected libelle(ligne: ReadinessLine): string {
    switch (ligne.code) {
      case 'MAIL_CONFIGURED':
        return $localize`:@@parametres.sante.mail:Le serveur de courriel est configuré`;
      case 'MAIL_ADMIN':
        return $localize`:@@parametres.sante.mailAdmin:L'adresse d'administration (MAIL_ADMIN) est renseignée`;
      case 'PUBLIC_URL_HTTPS':
        return $localize`:@@parametres.sante.urlPublique:L'adresse publique (PUBLIC_URL) est en https`;
      case 'BACKUP_RECENT':
        return $localize`:@@parametres.sante.sauvegarde:Une sauvegarde de nuit récente existe`;
      case 'BACKUP_SPACE':
        return $localize`:@@parametres.sante.sauvegardeEspace:Le volume de sauvegarde a assez d'espace libre`;
      case 'LEGAL_NOTICE':
        return $localize`:@@parametres.sante.mentions:Les mentions légales sont complètes`;
      case 'WEBHOOKS':
        return $localize`:@@parametres.sante.webhooks:Aucun webhook n'est en échec`;
      case 'EDITION_ACTIVE':
        return $localize`:@@parametres.sante.edition:L'édition de l'événement est active`;
      case 'PLAN_PUBLISHED':
        return $localize`:@@parametres.sante.plan:Le plan est publié`;
      case 'MINORS_EMERGENCY_CONTACT':
        return $localize`:@@parametres.sante.mineursUrgence:Chaque mineur a un contact d'urgence`;
      case 'RETENTION_CONFIGURED':
        return $localize`:@@parametres.sante.conservation:Les durées de conservation (EDITION_RETENTION, ACCOUNT_RETENTION) sont renseignées`;
      case 'PURGE_ANNOUNCED':
        return $localize`:@@parametres.sante.purge:Aucune purge d'édition n'est annoncée`;
      case 'MINORS_AUTHORISATIONS':
        return $localize`:@@parametres.sante.mineursAutorisations:Aucune autorisation de mineur de moins de 16 ans ne manque`;
      case 'SECRET_KEY':
        return $localize`:@@parametres.sante.cle:La clé de chiffrement de l'instance est présente`;
      default:
        return ligne.libelle;
    }
  }

  /** The guide of the check, in the reader's language; the server names the page, the screen the address. */
  protected guide(ligne: ReadinessLine): string {
    switch (ligne.guide) {
      case 'courriels.md':
        return $localize`:@@parametres.sante.guide.courriels:https://planning.sylvain.dev/docs/installer/courriels/`;
      case 'sauvegarde-et-restauration.md':
        return $localize`:@@parametres.sante.guide.sauvegarde:https://planning.sylvain.dev/docs/installer/sauvegarde-et-restauration/`;
      case 'installation.md':
        return $localize`:@@parametres.sante.guide.installation:https://planning.sylvain.dev/docs/installer/installation/`;
      case 'mentions-legales.md':
        return $localize`:@@parametres.sante.guide.mentions:https://planning.sylvain.dev/docs/installer/mentions-legales/`;
      case 'rgpd.md':
        return $localize`:@@parametres.sante.guide.rgpd:https://planning.sylvain.dev/docs/installer/rgpd/`;
      case 'rgpd-limites-a-consigner.md':
        return $localize`:@@parametres.sante.guide.limitesRgpd:https://planning.sylvain.dev/docs/installer/rgpd-limites-a-consigner/`;
      case 'conservation-des-donnees.md':
        return $localize`:@@parametres.sante.guide.conservation:https://planning.sylvain.dev/docs/installer/conservation-des-donnees/`;
      case 'appels-sortants.md':
        return $localize`:@@parametres.sante.guide.appelsSortants:https://planning.sylvain.dev/docs/installer/appels-sortants/`;
      default:
        return $localize`:@@parametres.sante.guide.envois:https://planning.sylvain.dev/docs/installer/envois-automatiques/`;
    }
  }
}
