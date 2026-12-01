import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { AnimateursApi } from '../core/api/animateurs-api';
import { errorPrefix } from '../core/error-message';
import { ContactsAnimateur } from '../core/models';
import { SessionStore } from '../core/session.store';
import { telHref } from '../core/tel-href';
import { StatusMessage } from './status-message';

/**
 * « Contact d'urgence »: the person to warn about one animateur, and their legal representative when
 * they are a minor. Read only when asked for — a third party's data never travels in a list — and the
 * server writes a line to the history for each read. Not offered to a read-only account, which the
 * server refuses.
 */
@Component({
  selector: 'app-contact-urgence',
  imports: [MatButtonModule, MatIconModule, StatusMessage],
  template: `
    @if (!lectureSeule()) {
      @if (!contacts()) {
        <button matButton="tonal" type="button" [disabled]="chargement()" (click)="read()">
          <mat-icon>emergency</mat-icon>
          <ng-container i18n="@@contactUrgence.bouton">Contact d'urgence</ng-container>
        </button>
      } @else {
        <ul class="contact-urgence">
          @for (ligne of lignes(); track ligne.titre) {
            <li>
              <strong>{{ ligne.titre }}</strong>
              {{ ligne.nom }}
              @if (ligne.telephone; as tel) {
                @if (telHref(tel); as appel) {
                  <a [href]="appel"
                    ><mat-icon inline aria-hidden="true">call</mat-icon> {{ tel }}</a
                  >
                } @else {
                  <span>{{ tel }}</span>
                }
              }
            </li>
          } @empty {
            <li i18n="@@contactUrgence.aucun">Aucun contact d'urgence n'est renseigné.</li>
          }
        </ul>
        <button matButton type="button" (click)="contacts.set(null)">
          <mat-icon>visibility_off</mat-icon>
          <ng-container i18n="@@contactUrgence.masquer">Masquer</ng-container>
        </button>
      }
      <app-status-message [text]="erreur()" tone="error" />
    }
  `,
  styles: `
    .contact-urgence {
      list-style: none;
      margin: 0;
      padding: 0;
    }

    /* A phone number is read whole: never cut, its call icon on its line. */
    .contact-urgence a,
    .contact-urgence span {
      white-space: nowrap;
    }

    .contact-urgence .mat-icon {
      vertical-align: middle;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ContactUrgence {
  readonly animateurId = input.required<string>();

  protected readonly lectureSeule = inject(SessionStore).lectureSeule;
  protected readonly telHref = telHref;
  protected readonly contacts = signal<ContactsAnimateur | null>(null);
  protected readonly chargement = signal(false);
  protected readonly erreur = signal('');

  private readonly api = inject(AnimateursApi);

  protected lignes(): { titre: string; nom: string; telephone: string }[] {
    const c = this.contacts();
    if (!c) {
      return [];
    }
    const lignes = [
      {
        titre: $localize`:@@contactUrgence.urgence:À prévenir`,
        nom: c.urgenceNom ?? '',
        telephone: c.urgenceTelephone ?? '',
      },
      {
        titre: $localize`:@@contactUrgence.representant:Représentant légal`,
        nom: c.representantNom ?? '',
        telephone: c.representantTelephone ?? '',
      },
    ];
    return lignes.filter((l) => l.nom || l.telephone);
  }

  protected async read(): Promise<void> {
    this.chargement.set(true);
    this.erreur.set('');
    try {
      this.contacts.set(await this.api.contacts(this.animateurId()));
    } catch (error) {
      this.erreur.set(errorPrefix(error));
    } finally {
      this.chargement.set(false);
    }
  }
}
