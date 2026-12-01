import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TeamMessageApi } from '../../core/api/team-message-api';
import { EditionStore } from '../../core/edition.store';
import { errorMessage } from '../../core/error-message';
import { intlLocale } from '../../core/locale';
import {
  TeamMessageLogEntry,
  TeamMessagePreview,
  TeamMessageReport,
  TeamMessageScope,
} from '../../core/models';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { SolverJobService } from '../../core/solver-job.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import { EditionInactiveNote } from '../../shared/edition-inactive-note';
import { StatusMessage } from '../../shared/status-message';
import {
  DEFAULT_DISPLAY_DAYS,
  dayAfter,
  needsValue,
  newSendKey,
  scopeLabel,
  TEAM_MESSAGE_SCOPES,
} from './team-message';

/**
 * « Message à l'équipe »: the organisation's own words to everybody or to a
 * part of the team — a subject, a text, a scope — with the exact count and the
 * list before anything leaves, a confirmation that repeats the count, a report,
 * and the journal of what was sent (the state of each send, never the text).
 *
 * <p>The text is free and goes as typed; the screen says so. The words can stay
 * on top of every espace until a date, 7 days ahead unless the organiser changes
 * or empties it.</p>
 */
@Component({
  selector: 'app-message-panel',
  imports: [
    EditionInactiveNote,
    MatButtonModule,
    MatButtonToggleModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    StatusMessage,
  ],
  templateUrl: './message-panel.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MessagePanel implements OnInit {
  protected readonly editionInactive = inject(EditionStore).inactive;
  protected readonly editingLocked = inject(SolverJobService).editingLocked;
  private readonly api = inject(TeamMessageApi);
  private readonly confirm = inject(ConfirmService);
  private readonly store = inject(ReferenceDataStore);

  /** The line the page shows in its output panel. */
  readonly reported = output<string>();

  protected readonly scopes = TEAM_MESSAGE_SCOPES;
  protected readonly scopeLabel = scopeLabel;

  protected readonly scope = signal<TeamMessageScope>('TOUS');
  protected readonly value = signal<string | null>(null);
  protected readonly subject = signal('');
  protected readonly text = signal('');
  /** The last day the words stay on top of the espace; empty means « ne pas l'afficher dans l'espace ». */
  protected readonly displayUntil = signal(dayAfter(new Date(), DEFAULT_DISPLAY_DAYS));

  protected readonly preview = signal<TeamMessagePreview | null>(null);
  protected readonly report = signal<TeamMessageReport | null>(null);
  protected readonly history = signal<TeamMessageLogEntry[]>([]);
  protected readonly error = signal('');
  protected readonly busy = signal(false);
  private key = newSendKey();

  /** Days the plan runs on, for the « un jour » scope. */
  protected readonly days = computed(() =>
    [...new Set(this.store.creneaux().map((slot) => slot.date))].sort((a, b) => a.localeCompare(b)),
  );
  protected readonly stands = computed(() =>
    [...this.store.stands()].sort((a, b) => a.nom.localeCompare(b.nom, intlLocale())),
  );
  protected readonly categories = computed(() =>
    [...this.store.typologies()].sort((a, b) => a.label.localeCompare(b.label, intlLocale())),
  );

  protected readonly readyToPreview = computed(
    () => !needsValue(this.scope()) || (this.value() ?? '') !== '',
  );
  protected readonly readyToSend = computed(
    () =>
      !!this.preview() &&
      this.preview()!.nombre > 0 &&
      this.subject().trim() !== '' &&
      this.text().trim() !== '',
  );

  ngOnInit(): void {
    void this.store.reload(['stands', 'typologies', 'creneaux']).catch(() => undefined);
    void this.reloadHistory();
  }

  protected chooseScope(scope: TeamMessageScope): void {
    this.scope.set(scope);
    this.value.set(null);
    this.preview.set(null);
  }

  protected chooseValue(value: string | null): void {
    this.value.set(value);
    this.preview.set(null);
  }

  /** Counts who the scope reaches. Reading only: nothing leaves. */
  protected async showRecipients(): Promise<void> {
    this.error.set('');
    this.report.set(null);
    try {
      this.preview.set(await this.api.preview(this.scope(), this.value()));
    } catch (error) {
      this.preview.set(null);
      this.error.set(errorMessage(error));
    }
  }

  /** Sends — after a confirmation that says the count — to exactly the people shown. */
  protected async send(): Promise<void> {
    const preview = this.preview();
    if (this.busy() || !preview || !this.readyToSend()) {
      return;
    }
    this.busy.set(true);
    try {
      const count = preview.nombre;
      // Those without an address are in the selection but receive nothing: say both numbers.
      const withoutEmail = preview.sansEmail;
      const reached = count - withoutEmail;
      const confirmed = await this.confirm.ask({
        title: $localize`:@@message.confirmTitre:Envoyer ce message ?`,
        message:
          withoutEmail > 0
            ? $localize`:@@message.confirmMessageSansEmail:Le message part par e-mail à ${reached}:count: personne(s), tel que vous l'avez écrit. Les personnes sans adresse e-mail (${withoutEmail}:withoutEmail:) ne recevront rien. Il ne peut pas être repris.`
            : $localize`:@@message.confirmMessage:Le message part par e-mail à ${count}:count: personne(s), tel que vous l'avez écrit. Il ne peut pas être repris.`,
        confirmLabel: $localize`:@@message.confirmAction:Envoyer à ${reached}:count: personne(s)`,
      });
      if (!confirmed) {
        return;
      }
      this.error.set('');
      try {
        this.report.set(
          await this.api.send({
            cle: this.key,
            perimetre: this.scope(),
            valeur: this.value(),
            objet: this.subject().trim(),
            texte: this.text().trim(),
            nombreAttendu: count,
            afficherJusquau: this.displayUntil() || null,
          }),
        );
        this.reported.emit($localize`:@@message.envoye:Message envoyé à l'équipe.`);
        // A new message gets a new key; the one that was sent stays refused.
        this.key = newSendKey();
        this.subject.set('');
        this.text.set('');
        this.preview.set(null);
        await this.reloadHistory();
      } catch (error) {
        // The selection may have moved under the preview: show the people it counts now,
        // then say why nothing left (the read clears the message).
        await this.showRecipients();
        this.error.set(errorMessage(error));
      }
    } finally {
      this.busy.set(false);
    }
  }

  private async reloadHistory(): Promise<void> {
    this.history.set(await this.api.history().catch(() => []));
  }

  /** What a line of the journal was addressed to, in words. */
  protected addressee(entry: TeamMessageLogEntry): string {
    const label = scopeLabel(entry.perimetre);
    return entry.valeur ? `${label} · ${this.valueName(entry)}` : label;
  }

  private valueName(entry: TeamMessageLogEntry): string {
    switch (entry.perimetre) {
      case 'STAND':
        return this.store.stands().find((stand) => stand.id === entry.valeur)?.nom ?? entry.valeur!;
      case 'CATEGORIE':
        return (
          this.store.typologies().find((item) => item.id === entry.valeur)?.label ?? entry.valeur!
        );
      default:
        return entry.valeur!;
    }
  }

  protected when(instant: string): string {
    return new Date(instant).toLocaleString(intlLocale(), {
      dateStyle: 'medium',
      timeStyle: 'short',
    });
  }
}
