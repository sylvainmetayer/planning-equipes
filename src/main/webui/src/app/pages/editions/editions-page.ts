import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  LOCALE_ID,
  OnInit,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { EditionsApi } from '../../core/api/editions-api';
import { DateMockService } from '../../core/date-mock.service';
import { situationText } from '../../core/situation-wording';
import { EditionStore } from '../../core/edition.store';
import { SessionStore } from '../../core/session.store';
import { NotificationService } from '../../core/notification.service';
import { Edition, EditionSituation } from '../../core/models';
import { EditionActivationActions } from '../../shared/edition-activation-actions';
import { PromptDialog } from '../../shared/prompt-dialog';
import { errorMessage } from '../../core/error-message';
import { phaseLabel } from '../../core/phase-edition';
import { PhaseEditionControl } from '../../shared/phase-edition-control';
import { EmptyEditionCard } from './empty-edition-card';

/** The shape of an edition id (`E1`, `E2`…), which the server refuses as a name. */
const NOM_FORME_ID = /^[Ee][1-9]\d*$/;

/**
 * Manages the editions the whole referential is partitioned into: create an
 * empty "Année 2026", duplicate "Année 2025" into it, rename one, activate or
 * deactivate one, delete one — and empty the one this tab works in.
 *
 * Activating is the gesture that hands the outside world over (ADR 0072):
 * only the active edition publishes, mails and opens the espace, the ICS feed
 * and the wall display. It is previewed first, because what it closes in the
 * outgoing edition is visible nowhere else.
 *
 * Duplication is the action that makes several editions practical at all —
 * "2026 = 2025 minus the assignments" — so it is offered on every row rather
 * than buried behind the creation form. See `docs/decisions/0001-cloisonnement-par-edition.md` §6.
 */
@Component({
  selector: 'app-editions-page',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTableModule,
    MatTooltipModule,
    EmptyEditionCard,
    PhaseEditionControl,
  ],
  templateUrl: './editions-page.html',
  styleUrl: './editions-page.css',
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partial it was.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EditionsPage implements OnInit {
  protected readonly columns = ['nom', 'id', 'phase', 'etat', 'actions'];
  protected readonly store = inject(EditionStore);
  protected readonly session = inject(SessionStore);

  /** Name typed in the creation form; the server draws the id. */
  protected readonly nouveauNom = signal('');
  /** Id of the edition the new one should be a copy of, or `null` for an empty edition. */
  protected readonly sourceDuplication = signal<string | null>(null);
  /**
   * Whether a duplication brings the people along (issue #90). On by default.
   * Turned off, the copy is a year template: the structure, nobody.
   */
  protected readonly keepAnimateurs = signal(true);
  protected readonly enCours = signal(false);

  protected readonly courantId = computed(() => this.store.courant()?.id ?? null);

  private readonly editionsApi = inject(EditionsApi);
  private readonly notifications = inject(NotificationService);
  private readonly locale = inject(LOCALE_ID);
  private readonly clock = inject(DateMockService);
  private readonly activation = inject(EditionActivationActions);
  private readonly dialog = inject(MatDialog);

  ngOnInit(): void {
    void this.recharger();
  }

  protected phaseOf(edition: Edition): string {
    return edition.phase ? phaseLabel(edition.phase) : '';
  }

  protected async creer(): Promise<void> {
    const nom = this.nouveauNom().trim();
    if (!nom || this.enCours() || this.refuseIdShapedName(nom)) {
      return;
    }
    const sourceId = this.sourceDuplication();
    // Named by what the user picked in the list, not by its id.
    const source =
      this.store.editions().find((edition) => edition.id === sourceId)?.nom ?? sourceId;
    await this.executer(async () => {
      const keepAnimateurs = this.keepAnimateurs();
      await this.editionsApi.create(nom, sourceId, keepAnimateurs);
      this.nouveauNom.set('');
      this.sourceDuplication.set(null);
      this.keepAnimateurs.set(true);
      let title = $localize`:@@editions.created:Édition ${nom}:nom: créée.`;
      if (source) {
        title = keepAnimateurs
          ? $localize`:@@editions.duplicated:Édition ${nom}:nom: créée à partir de ${source}:source:.`
          : $localize`:@@editions.duplicatedSansAnimateurs:Édition ${nom}:nom: créée à partir de ${source}:source:, sans les animateurs.`;
      }
      this.notifications.notify({
        title,
        // The page stays on the current edition, and the new line may be off screen.
        message: $localize`:@@editions.created.suite:Pour la remplir, ouvrez-la dans la liste : « Travailler dans cette édition ».`,
        variant: 'success',
        timeout: 10000,
      });
    });
  }

  protected async renommer(edition: Edition, nom: string): Promise<void> {
    const nouveau = nom.trim();
    if (!nouveau || nouveau === edition.nom || this.refuseIdShapedName(nouveau)) {
      return;
    }
    await this.executer(() => this.editionsApi.rename(edition.id, nouveau));
  }

  /** Activation and deactivation, with their confirmation, are shared with the banner. */
  protected async activer(edition: Edition): Promise<void> {
    await this.activation.activate(edition);
  }

  /** One line of the « Mise en service » card. */
  protected situationLabel(situation: EditionSituation): string {
    const hint =
      situation.type === 'ACTIVE_TERMINEE'
        ? $localize`:@@editions.situation.actionTerminee:Désactivez-la, ou activez l'édition suivante.`
        : $localize`:@@editions.situation.actionActiver:Activez-la pour publier et ouvrir l'espace animateur.`;
    return `${situationText(situation, this.locale, this.clock.dateDuJour())} ${hint}`;
  }

  protected async desactiver(edition: Edition): Promise<void> {
    await this.activation.deactivate(edition);
  }

  protected basculer(edition: Edition): void {
    this.store.basculer(edition);
  }

  /**
   * Deleting an edition takes a whole event with it — referential, settings
   * and solved plan — and nothing restores it. So this is the one action in
   * the application that asks the user to type the name rather than to click
   * once: the friction is the point, exactly as when deleting a repository.
   */
  protected async supprimer(edition: Edition): Promise<void> {
    const saisi = await PromptDialog.ask(this.dialog, {
      title: $localize`:@@editions.delete.title:Supprimer l'édition ${edition.nom}:nom: ?`,
      label: $localize`:@@editions.delete.typeName:Saisissez « ${edition.nom}:nom: » pour confirmer`,
      confirmLabel: $localize`:@@common.delete:Supprimer`,
      // Deleting a whole edition is more destructive than emptying it: the
      // button reads as such, like the two other typed-back confirmations.
      danger: true,
    });
    if (saisi === null) {
      return;
    }
    if (saisi.trim() !== edition.nom.trim()) {
      this.notifications.notify({
        title: $localize`:@@editions.delete.mismatch:Nom incorrect : l'édition n'a pas été supprimée.`,
        variant: 'error',
      });
      return;
    }
    await this.executer(() => this.editionsApi.delete(edition.id));
  }

  /**
   * « E2 » reads as an edition id, and the server refuses it as a name: said
   * here first, before a round trip ends in a generic refusal.
   */
  private refuseIdShapedName(nom: string): boolean {
    if (!NOM_FORME_ID.test(nom)) {
      return false;
    }
    this.notifications.notify({
      title: $localize`:@@editions.nomFormeId:« ${nom}:nom: » a la forme d'un identifiant d'édition : choisissez un autre nom.`,
      variant: 'error',
    });
    return true;
  }

  private async executer(action: () => Promise<unknown>): Promise<void> {
    this.enCours.set(true);
    try {
      await action();
      await this.store.reload();
    } catch (error) {
      this.notifications.notify({
        title: errorMessage(error),
        variant: 'error',
      });
    } finally {
      this.enCours.set(false);
    }
  }

  private async recharger(): Promise<void> {
    try {
      await this.store.reload();
    } catch (error) {
      this.notifications.notify({
        title: errorMessage(error),
        variant: 'error',
      });
    }
  }
}
