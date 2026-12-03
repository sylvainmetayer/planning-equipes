import { ChangeDetectionStrategy, Component, ViewEncapsulation } from '@angular/core';
import { IndicateursView } from './indicateurs-view';

/**
 * « Mesures d'édition » (issue #272): the indicators of an edition's solves,
 * compared across editions, from the one `mesure_edition` table. The page only
 * hosts that view: the realised-against-published view it used to share the
 * screen with is gone, and an old `?vue=` in the address is simply ignored.
 */
@Component({
  selector: 'app-mesures-page',
  imports: [IndicateursView],
  templateUrl: './mesures-page.html',
  // Global by design (AGENTS.md): no stylesheet of its own.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MesuresPage {}
