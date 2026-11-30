import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';

/**
 * « Voir le planning » (#709): the grid of the plan one click away from the
 * home page and from the Solveur, opened on today.
 *
 * <p>No date in the link: the Planning page opens on the server's today when
 * the event holds it, its first day otherwise — the day the menu opens too.</p>
 */
@Component({
  selector: 'app-voir-planning-button',
  imports: [MatButtonModule, MatIconModule, RouterLink],
  template: `
    <a matButton="tonal" routerLink="/journee">
      <mat-icon>view_day</mat-icon>
      <ng-container i18n="@@voirPlanning.label">Voir le planning</ng-container>
    </a>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VoirPlanningButton {}
