import { Component, ElementRef, signal, viewChild } from '@angular/core';

/** What to ask. With reasonLabel the person must also type a reason (kept with the change). */
export interface ConfirmRequest {
  title: string;
  message: string;
  confirmLabel: string;
  danger?: boolean;
  reasonLabel?: string;
}

/**
 * "Are you sure?" pop-up for risky staff actions (delete, suspend, close, reveal sensitive data). A native modal
 * dialog: keyboard usable, Escape cancels, and focus starts on Cancel so the destructive button is never pre-selected.
 * confirm() resolves with the reason ('' when none is asked) or null when cancelled.
 */
@Component({
  selector: 'app-confirm-dialog',
  template: `
    <dialog #dialog class="otp-dialog" aria-labelledby="confirm-title" aria-describedby="confirm-message" (cancel)="onEscape($event)">
      <form (submit)="$event.preventDefault(); accept()">
        <h2 id="confirm-title">{{ request()?.title }}</h2>
        <p class="sub" id="confirm-message">{{ request()?.message }}</p>
        @if (request()?.reasonLabel; as label) {
          <div class="field">
            <label for="confirm-reason">{{ label }}</label>
            <textarea id="confirm-reason" rows="3" maxlength="500" [value]="reason()" (input)="onReason($any($event.target).value)"
              [class.invalid]="!!missing()" [attr.aria-invalid]="!!missing()"></textarea>
            @if (missing()) { <div class="err-text" role="alert">Enter a reason</div> }
          </div>
        }
        <div class="row otp-actions">
          <span class="otp-spacer"></span>
          <button #cancelButton type="button" class="btn ghost" (click)="cancel()">Cancel</button>
          <button type="submit" class="btn" [class.danger]="request()?.danger">{{ request()?.confirmLabel }}</button>
        </div>
      </form>
    </dialog>
  `
})
export class ConfirmDialog {
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private readonly cancelButton = viewChild.required<ElementRef<HTMLButtonElement>>('cancelButton');
  protected readonly request = signal<ConfirmRequest | null>(null);
  protected readonly reason = signal('');
  protected readonly missing = signal(false);
  private resolve: ((reason: string | null) => void) | null = null;

  confirm(request: ConfirmRequest): Promise<string | null> {
    this.resolve?.(null);
    this.request.set(request);
    this.reason.set('');
    this.missing.set(false);
    this.dialog().nativeElement.showModal();
    setTimeout(() => this.cancelButton().nativeElement.focus());
    return new Promise(resolve => (this.resolve = resolve));
  }

  protected onReason(value: string): void {
    this.reason.set(value);
    if (value.trim()) this.missing.set(false);
  }

  protected accept(): void {
    if (this.request()?.reasonLabel && !this.reason().trim()) {
      this.missing.set(true);
      return;
    }
    this.finish(this.reason().trim());
  }

  protected onEscape(event: Event): void {
    event.preventDefault();
    this.cancel();
  }

  protected cancel(): void { this.finish(null); }

  private finish(result: string | null): void {
    this.dialog().nativeElement.close();
    const resolve = this.resolve;
    this.resolve = null;
    resolve?.(result);
  }
}
