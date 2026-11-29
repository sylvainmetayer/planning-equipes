import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { FilEditionStore } from '../core/fil-edition.store';
import { intlLocale } from '../core/locale';
import { SessionStore } from '../core/session.store';
import { SolverJobService } from '../core/solver-job.service';

/**
 * The status line at the foot of the shell, on every page: the last solve, the
 * problems still open, the days read out of the total, and — while one runs —
 * the solve with its stop button. A reading of what the shell already holds;
 * the running solve is the job monitor's.
 */
@Component({
  selector: 'app-ligne-etat',
  imports: [MatButtonModule, RouterLink],
  template: `
    <p class="ligne-etat-item">
      @if (dernierCalcul(); as quand) {
        <ng-container i18n="@@ligneEtat.dernierCalcul">Dernier calcul : {{ quand }}</ng-container>
      } @else {
        <ng-container i18n="@@ligneEtat.aucunCalcul">Aucun calcul</ng-container>
      }
    </p>
    @if (problemes(); as nombre) {
      <a class="ligne-etat-item" routerLink="/diagnostic" [queryParams]="{ onglet: 'problemes' }" i18n="@@ligneEtat.problemes">{{ nombre }} problème(s) ouvert(s)</a>
    }
    @if (relecture(); as lecture) {
      <a class="ligne-etat-item" routerLink="/relire" i18n="@@ligneEtat.relues">{{ lecture.validees }} journée(s) relue(s) sur {{ lecture.total }}</a>
    }
    @if (jobs.activeJob(); as job) {
      <p class="ligne-etat-calcul">
        <span>{{ jobs.activeJobDescription() }}</span>
        @if (!lectureSeule()) {
          <button matButton type="button" (click)="arreter(job.id)" i18n="@@ligneEtat.arreter">Arrêter</button>
        }
      </p>
    }
  `,
  styleUrl: './ligne-etat.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { role: 'status' },
})
export class LigneEtat {
  protected readonly jobs = inject(SolverJobService);
  private readonly fil = inject(FilEditionStore);
  protected readonly lectureSeule = inject(SessionStore).lectureSeule;

  protected readonly dernierCalcul = computed(() => {
    const quand = this.fil.etat()?.resolution.resoluLe;
    return quand ? new Date(quand).toLocaleString(intlLocale()) : null;
  });
  protected readonly problemes = computed(() => {
    const problemes = this.fil.etat()?.problemes;
    return problemes ? problemes.bloquants + problemes.avertissements : 0;
  });
  protected readonly relecture = computed(() => {
    const relecture = this.fil.etat()?.relecture;
    return relecture && relecture.journees > 0
      ? { validees: relecture.journeesValidees, total: relecture.journees }
      : null;
  });

  protected arreter(jobId: string): void {
    void this.jobs.cancel(jobId);
  }
}
