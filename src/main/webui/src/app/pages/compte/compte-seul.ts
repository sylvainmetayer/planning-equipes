import { Location } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, ViewEncapsulation } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatToolbarModule } from '@angular/material/toolbar';
import { BrandLogo } from '../../shared/brand-logo';
import { LanguageToggle } from '../../shared/language-toggle';
import { LegalFooter } from '../../shared/legal-footer';
import { ComptePage } from './compte-page';

/**
 * « Mon compte » outside the administration (`/mon-compte`): the same page as `/compte`, for an
 * account whose only right is an RH one or a stand's — the admin shell would answer every one of
 * its calls with a refusal. The page reads and writes `/api/mon-compte/totp` alone, the one route
 * those rights open besides their own.
 */
@Component({
  selector: 'app-compte-seul',
  imports: [
    BrandLogo,
    ComptePage,
    LanguageToggle,
    LegalFooter,
    MatButtonModule,
    MatIconModule,
    MatToolbarModule,
  ],
  template: `<mat-toolbar class="compte-seul-toolbar">
      <app-brand-logo />
      <h1 class="compte-seul-title" i18n="@@route.compte">Mon compte</h1>
      <span class="compte-seul-spacer"></span>
      <button matButton type="button" (click)="back()">
        <mat-icon>arrow_back</mat-icon>
        <ng-container i18n="@@compte.retour">Retour</ng-container>
      </button>
      <app-language-toggle />
    </mat-toolbar>
    <app-compte-page />
    <app-legal-footer />`,
  styleUrl: './compte-seul.css',
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CompteSeul {
  private readonly location = inject(Location);

  protected back(): void {
    this.location.back();
  }
}
