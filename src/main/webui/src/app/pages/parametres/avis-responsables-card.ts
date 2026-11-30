import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { ResponsableApi } from '../../core/api/responsable-api';
import { errorPrefix } from '../../core/error-message';
import { AvisResponsable } from '../../core/models';
import { StatusMessage } from '../../shared/status-message';

/**
 * « Mails aux responsables de stand » of Paramètres › Édition: for each stand of each
 * responsable right, whether its holder gets the summary of their stand the day before and
 * whether they are alerted when a publication moves a seat of it. Off until switched on here;
 * a switch saves at once. Names in those mails follow the setting of the card above.
 */
@Component({
  selector: 'app-avis-responsables-card',
  imports: [MatCardModule, MatSlideToggleModule, StatusMessage],
  template: `
    <mat-card appearance="outlined" class="page-card" id="avis-responsables">
      <mat-card-header>
        <h2 mat-card-title i18n="@@parametres.avisResponsables.title">
          Mails aux responsables de stand
        </h2>
        <mat-card-subtitle i18n="@@parametres.avisResponsables.subtitle"
          >Le résumé de la veille et l'alerte d'une publication qui change un siège. Rien ne part tant qu'un stand n'est pas activé ; seule l'édition active envoie.</mat-card-subtitle
        >
      </mat-card-header>
      <mat-card-content>
        @if (lignes().length === 0) {
          <p i18n="@@parametres.avisResponsables.vide">
            Aucun responsable de stand n'a de droit sur cette édition.
          </p>
        }
        @for (ligne of lignes(); track ligne.habilitationId + ligne.standId) {
          <div class="avis-ligne">
            <span class="avis-nom">{{ ligne.compteLibelle }} — {{ ligne.standNom }}</span>
            <mat-slide-toggle
              class="write-action"
              [checked]="ligne.resume"
              [disabled]="busy()"
              (change)="save(ligne, { resume: $event.checked })"
              i18n="@@parametres.avisResponsables.resume"
              >Résumé de la veille</mat-slide-toggle
            >
            <mat-slide-toggle
              class="write-action"
              [checked]="ligne.alerte"
              [disabled]="busy()"
              (change)="save(ligne, { alerte: $event.checked })"
              i18n="@@parametres.avisResponsables.alerte"
              >Alerte à la publication</mat-slide-toggle
            >
          </div>
        }
        <app-status-message [text]="error()" tone="error" />
      </mat-card-content>
    </mat-card>
  `,
  styles: `
    .avis-ligne {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 24px;
      padding: 4px 0;
    }
    .avis-nom {
      flex: 1 1 16rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AvisResponsablesCard implements OnInit {
  private readonly api = inject(ResponsableApi);

  protected readonly lignes = signal<AvisResponsable[]>([]);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  ngOnInit(): void {
    void this.load();
  }

  private async load(): Promise<void> {
    try {
      this.lignes.set(await this.api.avis());
    } catch (error) {
      this.error.set(errorPrefix(error));
    }
  }

  protected async save(
    ligne: AvisResponsable,
    champs: Partial<Pick<AvisResponsable, 'resume' | 'alerte'>>,
  ): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      const ecrite = await this.api.saveAvis({
        habilitationId: ligne.habilitationId,
        standId: ligne.standId,
        resume: champs.resume ?? ligne.resume,
        alerte: champs.alerte ?? ligne.alerte,
        modifieLe: ligne.modifieLe,
      });
      this.lignes.update((lignes) =>
        lignes.map((l) =>
          l.habilitationId === ecrite.habilitationId && l.standId === ecrite.standId ? ecrite : l,
        ),
      );
    } catch (error) {
      this.error.set(errorPrefix(error));
      await this.load();
    } finally {
      this.busy.set(false);
    }
  }
}
