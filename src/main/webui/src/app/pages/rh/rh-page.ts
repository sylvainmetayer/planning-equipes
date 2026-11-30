import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { MatToolbarModule } from '@angular/material/toolbar';
import { RouterLink } from '@angular/router';
import { AdminApi } from '../../core/api/admin-api';
import { RhApi } from '../../core/api/rh-api';
import { ROLE_RESPONSABLE } from '../../core/session';
import { SessionStore } from '../../core/session.store';
import { currentViewParams, keepViewInQueryParams } from '../../core/view-query-params';
import { errorText } from '../../core/resource-state';
import { BrandLogo } from '../../shared/brand-logo';
import { LanguageToggle } from '../../shared/language-toggle';
import { LegalFooter } from '../../shared/legal-footer';
import { StatusMessage } from '../../shared/status-message';
import { ConformiteRapport } from './conformite-rapport';
import { ContactsRh } from './contacts-rh';

/**
 * « Conformité » (`/rh`): the one screen of an account whose only right is an RH
 * one, outside the administration — the report of the edition it picks among
 * those its rights name.
 */
@Component({
  selector: 'app-rh-page',
  imports: [
    BrandLogo,
    ConformiteRapport,
    ContactsRh,
    LanguageToggle,
    LegalFooter,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    MatToolbarModule,
    RouterLink,
    StatusMessage,
  ],
  templateUrl: './rh-page.html',
  styleUrl: './rh-page.css',
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RhPage {
  private readonly api = inject(RhApi);
  private readonly adminApi = inject(AdminApi);

  protected readonly titre = $localize`:@@rh.title:Conformité RH`;

  private readonly editions = resource({ loader: () => this.api.editions() });
  protected readonly liste = computed(() =>
    this.editions.hasValue() ? this.editions.value() : [],
  );
  protected readonly erreur = errorText(this.editions);
  private readonly choix = signal<string | null>(currentViewParams().get('edition'));
  /** The edition read: the one the address or the picker names, else the active one, else the first. */
  protected readonly edition = computed(() => {
    const liste = this.liste();
    return (
      liste.find((e) => e.id === this.choix())?.id ??
      liste.find((e) => e.active)?.id ??
      liste[0]?.id ??
      null
    );
  });

  private readonly session = inject(SessionStore);
  /** An account that is also a responsable de stand is sent to « Mon stand »: it gets the way back. */
  protected readonly aussiResponsable = computed(
    () => this.session.statut()?.roles.includes(ROLE_RESPONSABLE) ?? false,
  );

  constructor() {
    void this.session.ready();
    keepViewInQueryParams(() => ({ edition: this.edition() }));
  }

  protected choisir(id: string): void {
    this.choix.set(id);
  }

  /** Ends the session — the provider's too, when it names a route for that. */
  protected async logout(): Promise<void> {
    let destination = '/login';
    try {
      destination = (await this.adminApi.logout()).urlDeconnexion ?? destination;
    } finally {
      window.location.assign(destination);
    }
  }
}
