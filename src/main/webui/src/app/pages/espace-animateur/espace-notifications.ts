import { ChangeDetectionStrategy, Component, inject, ViewEncapsulation } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { EspaceAnimateurService } from '../../core/espace-animateur.service';
import { EspacePushService } from '../../core/espace-push.service';
import { StatusMessage } from '../../shared/status-message';

/**
 * « Notifications sur ce téléphone » (experimental): the explicit opt-in of the push
 * notifications, at the bottom of the planning page. Drawn only where the instance offers them —
 * with no key pair there is no button, not a dead one — and says, instead of a button,
 * what an iPhone tab or an unsupported browser must do or cannot. The mail stays the
 * way to be told whatever is decided here.
 */
@Component({
  selector: 'app-espace-notifications',
  imports: [MatButtonModule, MatCardModule, MatIconModule, StatusMessage],
  templateUrl: './espace-notifications.html',
  styleUrl: './espace-notifications.css',
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partial it was.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EspaceNotifications {
  protected readonly push = inject(EspacePushService);
  private readonly espace = inject(EspaceAnimateurService);

  constructor() {
    const jeton = this.espace.jeton();
    if (jeton) {
      void this.push.load(jeton);
    }
  }

  protected enable(): void {
    const jeton = this.espace.jeton();
    if (jeton) {
      void this.push.enable(jeton);
    }
  }

  protected disable(): void {
    const jeton = this.espace.jeton();
    if (jeton) {
      void this.push.disable(jeton);
    }
  }
}
