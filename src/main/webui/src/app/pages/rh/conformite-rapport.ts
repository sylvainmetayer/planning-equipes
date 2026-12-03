import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  ViewEncapsulation,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { ApiError } from '../../core/api.service';
import { RhApi } from '../../core/api/rh-api';
import { libelleEtatAutorisation, libelleTypeAutorisation } from '../../core/autorisation-labels';
import { errorMessage } from '../../core/error-message';
import { NotificationService } from '../../core/notification.service';
import { errorText, retainedValue } from '../../core/resource-state';
import { StatusMessage } from '../../shared/status-message';
import { hasFindings, hoursLabel, minorsOf, restLabel, yesNoLabel } from './conformite';

/**
 * The compliance report of one edition's published plan: the ceilings it was
 * checked against, the breaches of each legal rule, one line per person and the
 * minors on their own, with the PDF and CSV to take away. Read only; every
 * reading and every export is journalled by the server.
 */
@Component({
  selector: 'app-conformite-rapport',
  imports: [DatePipe, MatButtonModule, MatCardModule, MatIconModule, StatusMessage],
  templateUrl: './conformite-rapport.html',
  styleUrl: './conformite-rapport.css',
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConformiteRapport {
  private readonly api = inject(RhApi);
  private readonly notifications = inject(NotificationService);

  readonly editionId = input.required<string>();

  private readonly rapport = resource({
    params: () => this.editionId(),
    loader: ({ params }) => this.api.rapport(params),
  });
  protected readonly report = retainedValue(this.rapport);
  /** A 409 is the server saying nothing was ever published: news, not a failure. */
  protected readonly nonPublie = computed(() => {
    const error = this.rapport.error();
    return error instanceof ApiError && error.kind === 'conflict';
  });
  private readonly echec = errorText(this.rapport);
  protected readonly erreur = computed(() => (this.nonPublie() ? '' : this.echec()));
  protected readonly unpublishedText = computed(() =>
    this.nonPublie()
      ? $localize`:@@conformite.nonPublie:Rien n'est encore publié : le rapport sera disponible dès la première publication. Les contacts ci-dessous peuvent déjà être complétés.`
      : '',
  );

  protected readonly typeLabel = libelleTypeAutorisation;
  protected readonly etatLabel = libelleEtatAutorisation;
  protected readonly hoursLabel = hoursLabel;
  protected readonly minorsOf = minorsOf;
  protected readonly hasFindings = hasFindings;
  protected readonly restLabel = restLabel;
  protected readonly yesNoLabel = yesNoLabel;

  protected async exporter(format: 'pdf' | 'csv'): Promise<void> {
    try {
      await (format === 'pdf' ? this.api.pdf(this.editionId()) : this.api.csv(this.editionId()));
    } catch (error) {
      this.notifications.notify({
        title: $localize`:@@crud.error:Erreur`,
        message: errorMessage(error),
        variant: 'error',
      });
    }
  }
}
