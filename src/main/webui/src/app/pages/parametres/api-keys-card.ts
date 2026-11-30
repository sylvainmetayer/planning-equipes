import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  OnDestroy,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { AdminApi } from '../../core/api/admin-api';
import { ApiKeysApi } from '../../core/api/api-keys-api';
import { McpApi } from '../../core/api/mcp-api';
import { ApiError } from '../../core/api.service';
import { copyToClipboard } from '../../core/clipboard';
import { EditionStore } from '../../core/edition.store';
import { errorMessage } from '../../core/error-message';
import { ApiKey, NewApiKey, ApiKeyRole } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import {
  ApiKeyDraft,
  API_KEY_ROLES,
  draftComplete,
  apiKeyRoleLabel,
  apiKeyRoleSentence,
  sortKeys,
  apiKeyStatusLabel,
  toDemande,
} from './api-keys';

/** The server's code for a sign-in too old; the way back follows after an underscore. */
const CODE_RECONNEXION = 'RECONNEXION_REQUISE_';

/**
 * « Clés d'API nommées » of Paramètres › MCP, for the administrators:
 * a key a script or an assistant carries, with a role (lecteur or organisateur),
 * the editions it sees and an expiry. The value is shown once, right after it
 * is made or renewed, and held in a signal only — leaving the page forgets it.
 */
@Component({
  selector: 'app-api-keys-card',
  imports: [
    DatePipe,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
  ],
  templateUrl: './api-keys-card.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ApiKeysCard implements OnInit, OnDestroy {
  /** How long a value stays on screen without being copied. */
  private static readonly EFFACEMENT_MS = 2 * 60 * 1000;

  private readonly api = inject(ApiKeysApi);
  private readonly mcpApi = inject(McpApi);
  private readonly adminApi = inject(AdminApi);
  private readonly confirm = inject(ConfirmService);
  private readonly notifications = inject(NotificationService);
  private readonly editionStore = inject(EditionStore);

  protected readonly roles = API_KEY_ROLES;
  protected readonly editions = this.editionStore.editions;
  protected readonly colonnes = ['nom', 'role', 'editions', 'statut', 'usage', 'actions'];

  /** `null` while the first read is under way: not an empty list. */
  private readonly liste = signal<ApiKey[] | null>(null);
  protected readonly keys = computed(() => {
    const liste = this.liste();
    return liste === null ? null : sortKeys(liste);
  });
  protected readonly busy = signal(false);

  protected readonly formulaireOuvert = signal(false);
  protected readonly nom = signal('');
  protected readonly role = signal<ApiKeyRole>('LECTEUR');
  protected readonly editionIds = signal<string[]>([]);
  protected readonly expiresOn = signal('');

  /** The key whose renewal form is open, and how long its old value keeps working, in minutes (0: it stops at once). */
  protected readonly renouvellement = signal<ApiKey | null>(null);
  protected readonly recouvrement = signal(15);

  /** The value just made or renewed: the one moment it can be copied. */
  protected readonly montree = signal<NewApiKey | null>(null);

  /** Set when the sign-in is too old: how this session signs in again (`OIDC`, `LOCAL`, `BREAK_GLASS`). */
  protected readonly reconnexion = signal<string | null>(null);

  protected readonly complet = computed(() => draftComplete(this.draft()));

  private effacement?: ReturnType<typeof setTimeout>;

  ngOnInit(): void {
    void this.load();
  }

  ngOnDestroy(): void {
    this.oublier();
  }

  protected roleLabel(role: ApiKeyRole): string {
    return apiKeyRoleLabel(role);
  }

  protected readonly roleSentence = apiKeyRoleSentence;
  protected readonly statutLabel = apiKeyStatusLabel;

  protected editionsLabel(key: ApiKey): string {
    return key.editions.map((id) => this.editions().find((e) => e.id === id)?.nom ?? id).join(', ');
  }

  protected openForm(): void {
    this.formulaireOuvert.set(true);
    this.reconnexion.set(null);
  }

  protected cancel(): void {
    this.formulaireOuvert.set(false);
  }

  protected async create(): Promise<void> {
    const demande = toDemande(this.draft());
    await this.run(async () => {
      this.montrer(await this.api.create(demande));
      this.formulaireOuvert.set(false);
      this.nom.set('');
      this.editionIds.set([]);
      this.expiresOn.set('');
    });
  }

  /** Opens the renewal form of a key: how long the old value keeps working is asked there. */
  protected startRenew(key: ApiKey): void {
    this.renouvellement.set(key);
    this.reconnexion.set(null);
  }

  protected cancelRenew(): void {
    this.renouvellement.set(null);
  }

  protected async renew(key: ApiKey): Promise<void> {
    const minutes = Math.max(0, Math.floor(Number(this.recouvrement()) || 0));
    await this.run(async () => {
      this.montrer(await this.api.rotate(key.id, minutes));
      this.renouvellement.set(null);
    });
  }

  protected async revoke(key: ApiKey): Promise<void> {
    const ok = await this.confirm.ask({
      title: $localize`:@@cles.revoquer.titre:Révoquer cette clé ?`,
      message: $localize`:@@cles.revoquer.message:« ${key.nom}:nom: » ne pourra plus rien lire ni écrire, dès sa prochaine requête.`,
      confirmLabel: $localize`:@@cles.revoquer:Révoquer`,
      danger: true,
    });
    if (!ok) {
      return;
    }
    await this.run(async () => {
      await this.api.revoke(key.id);
      await this.load();
    });
  }

  /**
   * Signs in again, then comes back here: the provider is asked afresh for an
   * OIDC session; a local or break-glass session is closed and the login page
   * takes over.
   */
  protected async reconnect(): Promise<void> {
    if (this.reconnexion() === 'OIDC') {
      this.mcpApi.reauthenticate('/parametres?onglet=mcp');
      return;
    }
    try {
      await this.adminApi.logout();
    } finally {
      window.location.assign('/login');
    }
  }

  protected async copy(text: string): Promise<void> {
    const copied = await copyToClipboard(
      this.notifications,
      text,
      { title: $localize`:@@cles.copiee:Clé copiée.`, variant: 'success', timeout: 3000 },
      {
        title: $localize`:@@output.copyFailed:Copie impossible`,
        message: $localize`:@@output.copyFailedMessage:Le navigateur a refusé l'accès au presse-papiers. Sélectionnez le texte et copiez-le à la main.`,
        variant: 'error',
      },
    );
    if (copied && this.montree()) {
      this.armerEffacement();
    }
  }

  protected oublier(): void {
    clearTimeout(this.effacement);
    this.effacement = undefined;
    this.montree.set(null);
  }

  private draft(): ApiKeyDraft {
    return {
      nom: this.nom(),
      role: this.role(),
      editions: this.editionIds(),
      expiresOn: this.expiresOn(),
    };
  }

  private montrer(created: NewApiKey): void {
    this.montree.set(created);
    this.armerEffacement();
    void this.load();
  }

  private armerEffacement(): void {
    clearTimeout(this.effacement);
    this.effacement = setTimeout(() => this.oublier(), ApiKeysCard.EFFACEMENT_MS);
  }

  private async run(work: () => Promise<void>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.reconnexion.set(null);
    try {
      await work();
    } catch (error) {
      if (error instanceof ApiError && error.code?.startsWith(CODE_RECONNEXION)) {
        // The sign-in is too old: the server says which way back this session has.
        this.reconnexion.set(error.code.substring(CODE_RECONNEXION.length));
        this.formulaireOuvert.set(false);
      } else {
        this.notifyError(error);
      }
    } finally {
      this.busy.set(false);
    }
  }

  private async load(): Promise<void> {
    try {
      this.liste.set(await this.api.list());
    } catch (error) {
      this.notifyError(error);
    }
  }

  private notifyError(error: unknown): void {
    this.notifications.notify({
      title: $localize`:@@crud.error:Erreur`,
      message: errorMessage(error),
      variant: 'error',
    });
  }
}
