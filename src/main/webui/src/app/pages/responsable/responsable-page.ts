import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  resource,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatToolbarModule } from '@angular/material/toolbar';
import { RouterLink } from '@angular/router';
import { AdminApi } from '../../core/api/admin-api';
import { ResponsableApi } from '../../core/api/responsable-api';
import { toDateKey } from '../../core/date-utils';
import { errorMessage } from '../../core/error-message';
import { StandResponsable, VacationResponsable } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { errorText, retainedValue } from '../../core/resource-state';
import { ROLE_RH } from '../../core/session';
import { SessionStore } from '../../core/session.store';
import { telHref } from '../../core/tel-href';
import { currentViewParams, keepViewInQueryParams } from '../../core/view-query-params';
import { BrandLogo } from '../../shared/brand-logo';
import { LanguageToggle } from '../../shared/language-toggle';
import { LegalFooter } from '../../shared/legal-footer';
import { StatusMessage } from '../../shared/status-message';
import {
  contactOf,
  personLabels,
  repereOf,
  splitDays,
  staffingLabel,
  vacancyLabel,
  windowLabel,
} from './responsable';

/**
 * « Mon stand » (`/responsable`): what a responsable de stand reads, outside the
 * administration — the published shifts of their stands on the active edition,
 * the empty seats, and the names only when the setting says so. Read only; each
 * stand prints its sheet. What this screen hides is comfort: the server serves
 * nothing it would have to hide.
 */
@Component({
  selector: 'app-responsable-page',
  imports: [
    BrandLogo,
    DatePipe,
    LanguageToggle,
    LegalFooter,
    MatButtonModule,
    MatButtonToggleModule,
    MatCardModule,
    MatIconModule,
    MatToolbarModule,
    RouterLink,
    StatusMessage,
  ],
  templateUrl: './responsable-page.html',
  styleUrl: './responsable-page.css',
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
  // A phone left open on the stand is read again when it comes back to the foreground.
  host: { '(document:visibilitychange)': 'revenu()' },
})
export class ResponsablePage {
  private readonly api = inject(ResponsableApi);
  private readonly adminApi = inject(AdminApi);
  private readonly notifications = inject(NotificationService);

  private readonly stands = resource({ loader: () => this.api.stands() });
  protected readonly view = retainedValue(this.stands);
  protected readonly erreur = errorText(this.stands);

  private readonly contactRead = resource({ loader: () => this.api.contact() });
  /** How to reach the organisation; `null` while unknown, failed, or when it names neither a phone nor an address. */
  protected readonly contact = computed(() =>
    contactOf(this.contactRead.hasValue() ? this.contactRead.value() : null),
  );

  protected readonly monStand = $localize`:@@responsable.title:Mon stand`;
  protected readonly windowLabel = windowLabel;
  protected readonly telHref = telHref;
  protected readonly staffingLabel = staffingLabel;
  protected readonly repereOf = repereOf;
  protected readonly splitDays = splitDays;
  protected readonly vacancyLabel = vacancyLabel;
  protected vacancies = (stand: StandResponsable): number =>
    stand.vacations.reduce((n, v) => n + v.vides, 0);
  protected readonly personLabelList = personLabels;

  /** The moment the page reads « today » and « now » on: the phone's clock, refreshed each minute. */
  protected readonly maintenant = signal(new Date());
  protected readonly aujourdhui = computed(() => toDateKey(this.maintenant()));
  /** When the stands were last read, for « À jour à 10:42 ». */
  protected readonly updatedAt = signal<Date | null>(null);

  private readonly choisi = signal<string | null>(currentViewParams().get('stand'));
  /** The stand on screen: the one the address names, else the first. */
  protected readonly standAffiche = computed(() => {
    const stands = this.view()?.stands ?? [];
    return stands.find((s) => s.standId === this.choisi()) ?? stands[0] ?? null;
  });

  private readonly session = inject(SessionStore);
  /** An account that is also an RH one lands here: it gets the way to its report. */
  protected readonly aussiRh = computed(
    () => this.session.statut()?.roles.includes(ROLE_RH) ?? false,
  );

  constructor() {
    void this.session.ready();
    const minute = setInterval(() => this.maintenant.set(new Date()), 60_000);
    inject(DestroyRef).onDestroy(() => clearInterval(minute));
    effect(() => {
      if (this.stands.hasValue()) {
        this.stands.value();
        this.updatedAt.set(new Date());
        this.maintenant.set(new Date());
      }
    });
    keepViewInQueryParams(() => ({
      stand: (this.view()?.stands.length ?? 0) > 1 ? (this.standAffiche()?.standId ?? null) : null,
    }));
  }

  protected choisirStand(standId: string): void {
    this.choisi.set(standId);
  }

  protected revenu(): void {
    if (document.visibilityState === 'visible') {
      this.stands.reload();
    }
  }

  /** The shifts this screen reported « il manque quelqu'un » on, by stand and start. */
  private readonly signales = signal<ReadonlySet<string>>(new Set());

  protected signale(stand: StandResponsable, vacation: VacationResponsable): boolean {
    return vacation.manqueSignale || this.signales().has(`${stand.standId}|${vacation.debut}`);
  }

  /** One tap: the shift only, no name and no text; the organisation sees it on Aujourd'hui. */
  protected async signalerManque(
    stand: StandResponsable,
    vacation: VacationResponsable,
  ): Promise<void> {
    try {
      await this.api.signalerManque(stand.standId, vacation.debut);
      this.signales.update((set) => new Set(set).add(`${stand.standId}|${vacation.debut}`));
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@responsable.manque.echec:Signalement impossible`,
        message: errorMessage(error),
        variant: 'error',
      });
    }
  }

  protected async imprimer(stand: StandResponsable, jour?: 'tout'): Promise<void> {
    try {
      await this.api.affichette(stand.standId, jour);
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@crud.error:Erreur`,
        message: errorMessage(error),
        variant: 'error',
      });
    }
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
