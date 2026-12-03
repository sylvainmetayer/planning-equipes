import { ChangeDetectionStrategy, Component, ViewEncapsulation } from '@angular/core';
import { ComparerVersionsView } from './comparer-versions-view';

/**
 * « Comparer deux versions » (issue #272): what changed between two plan
 * versions. A thin host, so the heading stays here; the former `?vue=editions`
 * address, retired in 6.0, simply opens this view.
 */
@Component({
  selector: 'app-comparer-page',
  imports: [ComparerVersionsView],
  templateUrl: './comparer-page.html',
  // Global by design (AGENTS.md): no stylesheet of its own.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ComparerPage {}
