// The actions of a referential row: « Modifier », the everyday one, as an icon
// of its own named after the row; duplicate and delete behind the « ⋯ » — a
// menu rather than a row of icons, so a table of a hundred and fifty rows stays
// a table. The name of the row, a link or a button on the page, is the first
// way in; the page may add its own items to the menu, projected.

import { ChangeDetectionStrategy, Component, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { SessionStore } from '../core/session.store';

@Component({
  selector: 'app-row-menu',
  imports: [MatButtonModule, MatIconModule, MatMenuModule],
  template: `
    <button matIconButton type="button" class="row-edit write-action" [disabled]="editDisabled()"
            [attr.aria-label]="editLabel()" [title]="editLabel()" (click)="edit.emit()">
      <mat-icon>edit</mat-icon>
    </button>
    <!-- A lecteur (ADR 0135) sees the « ⋯ » only when the page projects an item it keeps. -->
    @if (!lectureSeule() || consultable()) {
    <button matIconButton type="button" class="row-menu-trigger" [matMenuTriggerFor]="menu"
            [attr.aria-label]="triggerLabel()" [title]="triggerLabel()">
      <mat-icon>more_horiz</mat-icon>
    </button>
    }
    <mat-menu #menu="matMenu">
      @if (duplicable()) {
        <button mat-menu-item type="button" class="write-action" [disabled]="duplicateDisabled()" (click)="duplicate.emit()">
          <mat-icon>content_copy</mat-icon>
          <span i18n="@@rowMenu.duplicate">Dupliquer</span>
        </button>
      }
      <ng-content />
      <button mat-menu-item type="button" class="danger-action write-action" [disabled]="removeDisabled()" (click)="remove.emit()">
        <mat-icon>delete</mat-icon>
        <span i18n="@@common.delete">Supprimer</span>
      </button>
    </mat-menu>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RowMenu {
  /** What the row is called, for the trigger's accessible name. */
  readonly name = input.required<string>();
  readonly editDisabled = input(false);
  readonly duplicateDisabled = input(false);
  readonly removeDisabled = input(false);
  /** A page whose rows have nothing worth copying leaves the item out. */
  readonly duplicable = input(true);
  /** The page projects an item a lecteur keeps (« Détail », a link): its « ⋯ » stays for them. */
  readonly consultable = input(false);
  protected readonly lectureSeule = inject(SessionStore).lectureSeule;
  readonly edit = output<void>();
  readonly duplicate = output<void>();
  readonly remove = output<void>();

  protected editLabel(): string {
    return $localize`:@@rowMenu.edit:Modifier ${this.name()}:nom:`;
  }

  protected triggerLabel(): string {
    return $localize`:@@rowMenu.label:Actions sur ${this.name()}:nom:`;
  }
}
