import {
  ChangeDetectionStrategy,
  Component,
  OnDestroy,
  OnInit,
  inject,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { AdminApi } from '../../core/api/admin-api';
import { TotpApi } from '../../core/api/totp-api';
import { ApiError } from '../../core/api.service';
import { errorMessage } from '../../core/error-message';
import { TotpEnrollment, TotpStatus } from '../../core/models';
import { ConfirmService } from '../../shared/confirm-dialog';
import { StatusMessage } from '../../shared/status-message';

/** The server's code for a sign-in too old; the way back follows after an underscore. */
const CODE_RECONNEXION = 'RECONNEXION_REQUISE_';

/**
 * « Mon compte » — the second factor of the signed-in local account: an authenticator app
 * (RFC 6238) that takes the place of the code mailed at sign-in. The account chooses it; nothing
 * imposes it.
 *
 * The secret, the QR code and the backup codes live in signals only: they are on screen while the
 * page is, never in the browser's storage and never in a notification — leaving the page forgets
 * them, and the server shows the codes once.
 */
@Component({
  selector: 'app-compte-page',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    StatusMessage,
  ],
  templateUrl: './compte-page.html',
  styleUrl: './compte-page.css',
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partials.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ComptePage implements OnInit, OnDestroy {
  private readonly api = inject(TotpApi);
  private readonly adminApi = inject(AdminApi);
  private readonly confirm = inject(ConfirmService);

  /** `null` while the first read is under way. */
  protected readonly statut = signal<TotpStatus | null>(null);
  protected readonly enrolement = signal<TotpEnrollment | null>(null);
  protected readonly code = signal('');
  /** The backup codes of the last activation or renewal: shown until dismissed, never stored. */
  protected readonly codesSecours = signal<string[] | null>(null);
  protected readonly busy = signal(false);
  protected readonly erreur = signal('');
  /** The way back of a sign-in too old (`LOCAL`, `OIDC`, `BREAK_GLASS`), or `null`. */
  protected readonly reconnexion = signal<string | null>(null);

  ngOnInit(): void {
    void this.refresh();
  }

  ngOnDestroy(): void {
    this.enrolement.set(null);
    this.codesSecours.set(null);
    this.code.set('');
  }

  private async refresh(): Promise<void> {
    try {
      this.statut.set(await this.api.status());
    } catch (error) {
      this.erreur.set(errorMessage(error));
    }
  }

  /** Runs one gesture: the busy flag, the error line, and the sign-in-again offer. */
  private async run(geste: () => Promise<void>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.erreur.set('');
    this.reconnexion.set(null);
    try {
      await geste();
    } catch (error) {
      if (error instanceof ApiError && error.code?.startsWith(CODE_RECONNEXION)) {
        this.reconnexion.set(error.code.substring(CODE_RECONNEXION.length));
      } else {
        this.erreur.set(errorMessage(error));
      }
    } finally {
      this.busy.set(false);
    }
  }

  protected begin(): Promise<void> {
    return this.run(async () => {
      this.codesSecours.set(null);
      this.enrolement.set(await this.api.begin());
      this.code.set('');
    });
  }

  protected cancel(): void {
    this.enrolement.set(null);
    this.code.set('');
  }

  protected activate(): Promise<void> {
    const enrolement = this.enrolement();
    if (!enrolement || !this.code().trim()) {
      return Promise.resolve();
    }
    return this.run(async () => {
      const reponse = await this.api.activate(enrolement.enrolement, this.code().trim());
      this.codesSecours.set(reponse.codes);
      this.cancel();
      await this.refresh();
    });
  }

  protected regenerate(): Promise<void> {
    return this.run(async () => {
      this.codesSecours.set((await this.api.regenerateBackupCodes()).codes);
      await this.refresh();
    });
  }

  protected async disable(): Promise<void> {
    const ok = await this.confirm.ask({
      title: $localize`:@@compte.totp.desactiver.titre:Désactiver le second facteur ?`,
      message: $localize`:@@compte.totp.desactiver.message:Vous recevrez de nouveau un code par e-mail à chaque connexion. Les codes de secours restants sont supprimés.`,
      confirmLabel: $localize`:@@compte.totp.desactiver:Désactiver`,
      danger: true,
    });
    if (!ok) {
      return;
    }
    await this.run(async () => {
      await this.api.disable();
      this.codesSecours.set(null);
      await this.refresh();
    });
  }

  protected hideCodes(): void {
    this.codesSecours.set(null);
  }

  /** Signs in again, then comes back: the local session is closed and the login page takes over. */
  protected async reconnect(): Promise<void> {
    try {
      await this.adminApi.logout();
    } finally {
      window.location.assign('/login');
    }
  }
}
