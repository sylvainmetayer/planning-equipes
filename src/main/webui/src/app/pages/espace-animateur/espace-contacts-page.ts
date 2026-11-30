import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { EspaceAnimateurService } from '../../core/espace-animateur.service';
import { errorMessage } from '../../core/error-message';
import { StatusMessage } from '../../shared/status-message';
import {
  BrouillonContacts,
  ChampContact,
  contactsOf,
  draftOf,
  hasRepresentative,
  staleStamp,
} from '../rh/contacts';

/**
 * « En cas d'urgence »: the animateur's own emergency contact and, for a minor, their legal
 * representative. Optional, and read by the organisation's administrators and RH right only —
 * never by a colleague.
 */
@Component({
  selector: 'app-espace-contacts-page',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    StatusMessage,
  ],
  templateUrl: './espace-contacts-page.html',
  styleUrl: '../../../styles/espace-disponibilites.css',
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EspaceContactsPage implements OnInit {
  private readonly espace = inject(EspaceAnimateurService);

  protected readonly loading = signal(true);
  protected readonly sending = signal(false);
  protected readonly error = signal('');
  protected readonly warning = signal('');
  protected readonly saved = signal(false);
  protected readonly brouillon = signal<BrouillonContacts>(draftOf(null));

  /** « Mon numéro »: the number of the fiche, saved apart from the contacts (it is not theirs, it is mine). */
  protected readonly telephone = signal('');
  protected readonly telephoneSending = signal(false);
  protected readonly telephoneError = signal('');
  protected readonly telephoneSaved = signal(false);
  private telephoneStamp: string | null = null;

  /**
   * The legal representative's two fields: asked of a minor, and kept for
   * whoever already holds one — an adult must be able to clear it.
   */
  protected readonly representantOffert = computed(
    () => (this.espace.view()?.representantLegalAttendu ?? false) || this.representantEnregistre(),
  );
  /** Read once on loading, so clearing the fields does not make them vanish mid-edit. */
  private readonly representantEnregistre = signal(false);

  ngOnInit(): void {
    void this.load();
    void this.loadTelephone();
  }

  private async loadTelephone(): Promise<void> {
    try {
      const numero = await this.espace.telephone();
      this.telephone.set(numero.telephone ?? '');
      this.telephoneStamp = numero.modifieLe;
    } catch (error) {
      this.telephoneError.set(errorMessage(error));
    }
  }

  private async load(): Promise<void> {
    try {
      const contacts = await this.espace.contacts();
      this.representantEnregistre.set(hasRepresentative(contacts));
      this.brouillon.set(draftOf(contacts));
    } catch (error) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected set(champ: ChampContact, valeur: string): void {
    this.saved.set(false);
    this.brouillon.update((b) => ({ ...b, [champ]: valeur }));
  }

  protected async save(): Promise<void> {
    this.sending.set(true);
    this.error.set('');
    this.warning.set('');
    try {
      const answer = await this.espace.saveContacts(contactsOf(this.brouillon()));
      this.brouillon.set(draftOf(answer.contacts));
      this.warning.set(answer.avertissements.map((a) => a.message).join(' '));
      this.saved.set(true);
    } catch (error) {
      const stamp = staleStamp(error);
      if (stamp) {
        this.brouillon.update((b) => ({ ...b, modifieLe: stamp }));
      }
      this.error.set(errorMessage(error));
    } finally {
      this.sending.set(false);
    }
  }

  protected async saveTelephone(): Promise<void> {
    this.telephoneSending.set(true);
    this.telephoneError.set('');
    try {
      const stored = await this.espace.saveTelephone({
        telephone: this.telephone(),
        modifieLe: this.telephoneStamp,
      });
      this.telephone.set(stored.telephone ?? '');
      this.telephoneStamp = stored.modifieLe;
      this.telephoneSaved.set(true);
    } catch (error) {
      // A refusal for an old read hands back the current stamp: the next save then overwrites knowingly.
      this.telephoneStamp = staleStamp(error) ?? this.telephoneStamp;
      this.telephoneError.set(errorMessage(error));
    } finally {
      this.telephoneSending.set(false);
    }
  }
}
