import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { PlanningApi } from '../../core/api/planning-api';
import { errorPrefix } from '../../core/error-message';
import { SolverJobService } from '../../core/solver-job.service';

/**
 * « Documents »: the four files the plan becomes, each one saying who it is
 * for — the animateur's sheet, the archive of every individual planning, the
 * organiser's binder and the detail of the changes — instead of four buttons
 * that all began with « Exporter ». Printing one day is the Planning's.
 *
 * <p>They read the planning persisted for the edition on screen, so they wait
 * on the per-edition lock and nothing else.</p>
 */
@Component({
  selector: 'app-documents-panel',
  imports: [MatButtonModule, MatCardModule, MatIconModule, MatProgressBarModule, RouterLink],
  templateUrl: './documents-panel.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentsPanel {
  private readonly planningApi = inject(PlanningApi);

  /** The line the page shows in its output panel. */
  readonly reported = output<string>();

  protected readonly editingLocked = inject(SolverJobService).editingLocked;
  /** The document being built, so its own card — and no other — shows the bar. */
  protected readonly enCours = signal<'feuilles' | 'archive' | 'classeur' | 'changements' | null>(
    null,
  );
  protected readonly busy = computed(() => this.enCours() !== null);
  /** What the wait is, and how long it can last: said under the bar of the card. */
  protected readonly duree = $localize`:@@diffuser.doc.duree:Le serveur fabrique le document depuis le planning enregistré : quelques secondes, jusqu'à une minute pour une grande édition. Vous pouvez rester sur cet écran.`;

  /** One A4 landscape sheet per person, recto calendar and verso teams — what gets printed and handed out. */
  protected feuilles(): Promise<void> {
    return this.run(
      'feuilles',
      $localize`:@@solver.exportFeuillesBuilding:Construction des feuilles recto-verso...`,
      () => this.planningApi.exportFeuilles(),
    );
  }

  /** Every individual planning, PDF and calendar file, in one archive. */
  protected archive(): Promise<void> {
    return this.run(
      'archive',
      $localize`:@@solver.exportBuilding:Construction de l'archive d'export...`,
      () => this.planningApi.exportBundle(),
    );
  }

  /** Every assignment in one PDF, by day, stand and animateur — the organiser's own copy. */
  protected classeur(): Promise<void> {
    return this.run(
      'classeur',
      $localize`:@@solver.exportGlobalBuilding:Construction du PDF global...`,
      () => this.planningApi.exportGlobalPdf(),
    );
  }

  /** One line per person to tell, read in a meeting before sending. */
  protected changements(): Promise<void> {
    return this.run('changements', null, () => this.planningApi.exportPublicationDiff());
  }

  private async run(
    document: 'feuilles' | 'archive' | 'classeur' | 'changements',
    annonce: string | null,
    build: () => Promise<string>,
  ): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.enCours.set(document);
    if (annonce) {
      this.reported.emit(annonce);
    }
    try {
      this.reported.emit(await build());
    } catch (error) {
      this.reported.emit(errorPrefix(error));
    } finally {
      this.enCours.set(null);
    }
  }
}
