// Material replacement for window.confirm: a dialog, plus a service exposing it
// as an awaitable boolean so pages keep their linear async flow.

import { ChangeDetectionStrategy, Component, Injectable, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { NewWindowLink } from './new-window-link';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';

export interface ConfirmData {
  title: string;
  message: string;
  confirmLabel?: string;
  /** Label of the dismiss button — defaults to « Annuler ». */
  cancelLabel?: string;
  danger?: boolean;
  /**
   * A second paragraph the caller is still fetching — typically what the
   * deletion would take with it, counted by the server.
   *
   * A promise rather than a string on purpose: the dialog must open on the
   * click that asked for it. Awaiting the count before opening left a window
   * in which the button was still live and nothing had appeared, so a double
   * click stacked two dialogs and then two deletions, the second failing on a
   * row the first had already removed. It arrives here instead, and a
   * rejection simply leaves the paragraph out — the count informs, it never
   * blocks.
   */
  detail?: Promise<string>;
  /** A box to tick alongside the answer — see {@link ConfirmService.askWithOption}. */
  option?: ConfirmOption;
  /** A page to read before answering, opened in another tab so the dialog and what is behind it stay. */
  lien?: ConfirmLink;
}

/** An in-app address the dialog offers beside its question. */
export interface ConfirmLink {
  route: string;
  queryParams: Record<string, string>;
  libelle: string;
}

/** One checkbox under the message: what else the confirmed gesture should do. */
export interface ConfirmOption {
  label: string;
  /** Its state when the dialog opens. */
  checked: boolean;
}

/** `null` when the dialog was cancelled. */
/** `true` confirmed, `false` the cancel button, `null` dismissed (Escape, backdrop). */
export type ConfirmResult = boolean | null;

/** The id of the message a dialog of id `dialogId` is described by. */
function confirmMessageId(dialogId: string): string {
  return `${dialogId}-message`;
}

let nextDialogId = 0;

@Component({
  selector: 'app-confirm-dialog',
  imports: [MatDialogModule, MatButtonModule, MatCheckboxModule, RouterLink, NewWindowLink],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <p [id]="messageId">{{ data.message }}</p>
      <!-- Live from the opening, so the count is spoken when it lands. -->
      <div role="status">
        @if (detail(); as texte) {
          <p>{{ texte }}</p>
        }
      </div>
      @if (data.lien; as lien) {
        <p><a [routerLink]="lien.route" [queryParams]="lien.queryParams" target="_blank">{{ lien.libelle }}</a></p>
      }
      @if (data.option; as option) {
        <mat-checkbox [checked]="optionChecked()" (change)="optionChecked.set($event.checked)">
          {{ option.label }}
        </mat-checkbox>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <!--
        Closes with false, not null: null is what Escape and the backdrop
        produce, and one dialog needs the two apart — the conflict of issue
        #362, whose cancel button ("Recharger") throws away what the user
        typed, so the gesture that means "I did not decide" must not perform
        it. ask() maps both to false, so every other caller is unchanged.
      -->
      <button matButton (click)="dialogRef.close(false)">
        {{ data.cancelLabel ?? defaultCancelLabel }}
      </button>
      <button
        matButton="filled"
        [color]="data.danger ? 'warn' : 'primary'"
        (click)="dialogRef.close(true)"
      >
        {{ data.confirmLabel ?? defaultConfirmLabel }}
      </button>
    </mat-dialog-actions>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConfirmDialog {
  protected readonly dialogRef = inject<MatDialogRef<ConfirmDialog, ConfirmResult>>(MatDialogRef);
  protected readonly data = inject<ConfirmData>(MAT_DIALOG_DATA);
  protected readonly defaultConfirmLabel = $localize`:@@confirmDialog.confirm:Confirmer`;
  protected readonly defaultCancelLabel = $localize`:@@confirmDialog.cancel:Annuler`;
  /** The message is the dialog's description: {@link ConfirmService} opens it described by this id. */
  protected readonly messageId = confirmMessageId(this.dialogRef.id);
  /** Empty until {@link ConfirmData.detail} resolves, and after it rejects. */
  protected readonly detail = signal('');
  /** The box of {@link ConfirmData.option}, read by the service once the dialog closes. */
  readonly optionChecked = signal(this.data.option?.checked ?? false);

  constructor() {
    void this.data.detail?.then((text) => this.detail.set(text)).catch(() => undefined);
  }
}

@Injectable({ providedIn: 'root' })
export class ConfirmService {
  private readonly dialog = inject(MatDialog);

  async ask(data: ConfirmData): Promise<boolean> {
    return (await this.open(data)) === true;
  }

  /**
   * Same dialog, all three answers kept apart: `true` confirmed, `false` the
   * cancel button, `null` dismissed (Escape, backdrop, the close cross). Use
   * it wherever cancelling and dismissing must not do the same thing — a
   * dialog whose cancel button performs a real action, for one (issue #362:
   * « Recharger » throws away what the user typed, so Escape must not).
   */
  async askThreeWay(data: ConfirmData): Promise<ConfirmResult> {
    return this.open(data);
  }

  /**
   * Same dialog with one box to tick under the message: `null` when it was
   * not confirmed, else whether the box was left ticked.
   */
  async askWithOption(
    data: ConfirmData & { option: ConfirmOption },
  ): Promise<{ checked: boolean } | null> {
    const dialogRef = this.openRef(data);
    // Read before closing: MatDialogRef drops its component instance once closed.
    const dialog = dialogRef.componentInstance;
    const confirmed = (await firstValueFrom(dialogRef.afterClosed())) === true;
    return confirmed ? { checked: dialog.optionChecked() } : null;
  }

  private async open(data: ConfirmData): Promise<ConfirmResult> {
    return (await firstValueFrom(this.openRef(data).afterClosed())) ?? null;
  }

  private openRef(data: ConfirmData) {
    const id = `confirm-dialog-${nextDialogId++}`;
    return this.dialog.open<ConfirmDialog, ConfirmData, ConfirmResult>(ConfirmDialog, {
      data,
      id,
      ariaDescribedBy: confirmMessageId(id),
      width: '32rem',
      autoFocus: 'dialog',
    });
  }
}
