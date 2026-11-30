import {
  ChangeDetectionStrategy,
  Component,
  inject,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { SessionStore } from '../../core/session.store';
import { keepViewInQueryParams } from '../../core/view-query-params';
import { ArchiveEvenementCard } from '../exports/archive-evenement-card';
import { ExporterPanel } from '../exports/exporter-panel';
import { ImporterPanel } from '../imports/importer-panel';
import { OngletFichiers, readOngletFichiers } from './fichiers';

/**
 * « Fichiers »: the two halves of one gesture — export, correct in the
 * spreadsheet, import back — and the archive that closes an edition, on one
 * page of three tabs chosen by `?onglet=importer|exporter|archive`.
 *
 * <p>« Importer » carries the referential imports, the scenario file, the
 * examples bundled with the application and the validator (its own card key,
 * `?cible=`); « Exporter » the CSV archive and the scenario file; « Archive »
 * the end-of-event ZIP the home screen links to once the event is past.</p>
 *
 * <p>The page owns `onglet` and nothing else: the Importer tab writes its own
 * `cible` beside it (ADR 0012).</p>
 */
@Component({
  selector: 'app-fichiers-page',
  imports: [
    ArchiveEvenementCard,
    ExporterPanel,
    ImporterPanel,
    MatButtonToggleModule,
    MatIconModule,
    RouterLink,
  ],
  templateUrl: './fichiers-page.html',
  styleUrl: './fichiers-page.css',
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partials it hosts.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FichiersPage {
  private readonly route = inject(ActivatedRoute);

  protected readonly onglet = signal<OngletFichiers>('importer');
  /** A lecteur is refused every file of this page: one sentence says where the PDF are instead. */
  protected readonly lectureSeule = inject(SessionStore).lectureSeule;

  constructor() {
    // Followed rather than read once: « Aller à l'onglet Importer » and the
    // links of the other tabs navigate to this very route, and the router
    // reuses the component.
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      this.onglet.set(readOngletFichiers(params.get('onglet')));
    });
    keepViewInQueryParams(() => ({
      onglet: this.onglet() === 'importer' ? null : this.onglet(),
    }));
  }

  protected changerOnglet(onglet: OngletFichiers): void {
    this.onglet.set(onglet);
  }
}
