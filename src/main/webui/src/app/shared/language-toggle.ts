import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { getStoredLocale, setStoredLocaleAndReload } from '../core/locale';

/** « EN » / « FR » in a toolbar: messages resolve once at bootstrap, so switching reloads the page. */
@Component({
  selector: 'app-language-toggle',
  imports: [MatButtonModule],
  // The action is said in a hidden span rather than an aria-label, so the visible
  // « EN » / « FR » stays part of the accessible name (WCAG 2.5.3).
  template: `
    <button matButton type="button" (click)="toggle()">
      <span class="visually-hidden" i18n="@@shell.switchLanguage">Changer de langue</span>
      {{ locale === 'fr' ? 'EN' : 'FR' }}
    </button>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LanguageToggle {
  protected readonly locale = getStoredLocale();

  protected toggle(): void {
    setStoredLocaleAndReload(this.locale === 'fr' ? 'en' : 'fr');
  }
}
