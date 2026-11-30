import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { VersionFooter } from './version-footer';

/**
 * The foot of the screens outside both shells (« Mon stand », « Conformité RH »): the legal
 * notice and the privacy policy one click away, then the version footer, which carries the
 * accessibility statement.
 */
@Component({
  selector: 'app-legal-footer',
  imports: [RouterLink, VersionFooter],
  template: `
    <nav class="app-version-footer" aria-label="Informations légales" i18n-aria-label="@@espace.menuLegal">
      <a routerLink="/mentions-legales" i18n="@@nav.link.mentionsLegales">Mentions légales</a>
      <span aria-hidden="true">·</span>
      <a routerLink="/politique-confidentialite" i18n="@@nav.link.confidentialite"
        >Politique de confidentialité</a
      >
    </nav>
    <app-version-footer />
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LegalFooter {}
