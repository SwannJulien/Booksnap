import { LitElement, html } from 'lit';
import { markLostModalBksStyles } from './mark-lost-modal-bks-styles.js';
import { getLostPreview, markBorrowingLost } from '../../../api/borrowing.js';
import '../../../components/modal-bks/modal-bks.js';
import '../../../components/button-bks/button-bks.js';
import '../../../components/error-message-bks/error-message-bks.js';

export class MarkLostModalBks extends LitElement {
  static styles = [markLostModalBksStyles];

  static properties = {
    open: { type: Boolean, reflect: true },
    borrowingId: { type: Number },
    bookTitle: { type: String },
    identificationCode: { type: String },
    studentName: { type: String },
    _step: { type: String, state: true },
    _submitting: { type: Boolean, state: true },
    _error: { type: String, state: true },
    _libraryName: { type: String, state: true },
    _holdsToCancel: { type: Array, state: true },
    _preview: { type: String, state: true },
  };

  constructor() {
    super();
    this.open = false;
    this.borrowingId = null;
    this.bookTitle = '';
    this.identificationCode = '';
    this.studentName = '';
    this._previewRequest = 0;
    this._resetState();
  }

  willUpdate(changedProperties) {
    if (changedProperties.has('open') && this.open) {
      this._resetState();
      this._loadPreview();
    }
  }

  _resetState() {
    this._step = 'confirm';
    this._submitting = false;
    this._error = '';
    this._libraryName = '';
    this._holdsToCancel = [];
    this._preview = 'loading';
  }

  async _loadPreview() {
    this._previewRequest += 1;
    const request = this._previewRequest;

    try {
      const preview = await getLostPreview(this.borrowingId);
      if (request !== this._previewRequest || !this.open) return;
      this._libraryName = preview.libraryName;
      this._holdsToCancel = preview.holdsToCancel;
      this._preview = 'ready';
    } catch (err) {
      if (request !== this._previewRequest || !this.open) return;
      // eslint-disable-next-line no-console
      console.error('Failed to preview the loss:', err);
      this._preview = 'failed';
    }
  }

  static _holdsNotice(bookTitle, libraryName, holds) {
    const names = holds.map(hold => `${hold.firstName} ${hold.lastName}`);
    const list =
      names.length > 1
        ? `${names.slice(0, -1).join(', ')} and ${names.at(-1)}`
        : names[0];
    const noun = names.length > 1 ? 'holds' : 'hold';
    return `No copy of "${bookTitle}" is left at ${libraryName}: the ${noun} of ${list} will be cancelled.`;
  }

  render() {
    return html`
      <modal-bks ?open=${this.open} @modal-close=${this._handleClose}>
        ${this._step === 'closed' ? this._closedTpl : this._confirmTpl}
      </modal-bks>
    `;
  }

  get _confirmTpl() {
    return html`
      <div class="mark-lost-modal-content">
        <h2>Mark as lost?</h2>
        <p class="mark-lost-hint">
          "${this.bookTitle}" (${this.identificationCode}), borrowed by
          ${this.studentName}, will be recorded as lost. The loan is closed and
          students will no longer see this copy in the catalogue.
        </p>
        ${this._holdsToCancel.length
          ? html`<p class="mark-lost-hint cancel-notice">
              ${MarkLostModalBks._holdsNotice(
                this.bookTitle,
                this._libraryName,
                this._holdsToCancel,
              )}
            </p>`
          : ''}
        ${this._preview === 'failed'
          ? html`<p class="mark-lost-hint cancel-notice">
              The holds on this book could not be checked: marking it as lost
              may cancel some of them.
            </p>`
          : ''}
        ${this._error
          ? html`<error-message-bks
              class="error"
              .message=${this._error}
            ></error-message-bks>`
          : ''}
        <div class="button-container">
          <button-bks
            label="Mark as lost"
            ?disabled=${this._submitting || this._preview === 'loading'}
            @button-click=${this._handleConfirm}
          ></button-bks>
          <button-bks
            variant="secondary"
            label="Cancel"
            @button-click=${this._handleClose}
          ></button-bks>
        </div>
      </div>
    `;
  }

  get _closedTpl() {
    return html`
      <div class="mark-lost-modal-content">
        <h2>"${this.bookTitle}" is not out on loan.</h2>
        <p class="mark-lost-hint">
          Somebody has closed this loan already, so there is nothing to mark as
          lost.
        </p>
        <div class="button-container">
          <button-bks
            variant="secondary"
            label="Close"
            @button-click=${this._handleClose}
          ></button-bks>
        </div>
      </div>
    `;
  }

  async _handleConfirm() {
    this._submitting = true;
    this._error = '';

    try {
      await markBorrowingLost(this.borrowingId);
      this._notifyLost();
      this._handleClose();
    } catch (err) {
      // 409: the loan was closed from another desk. Nothing to retry; the caller's
      // list is stale, so it reloads too.
      if (err.status === 409) {
        this._step = 'closed';
        this._notifyLost();
        return;
      }

      // eslint-disable-next-line no-console
      console.error('Failed to mark borrowing as lost:', err);
      this._error = 'The loan could not be marked as lost.';
    } finally {
      this._submitting = false;
    }
  }

  _notifyLost() {
    this.dispatchEvent(
      new CustomEvent('borrowing-lost', {
        detail: { borrowingId: this.borrowingId },
        bubbles: true,
        composed: true,
      }),
    );
  }

  _handleClose() {
    this.dispatchEvent(
      new CustomEvent('modal-close', { bubbles: true, composed: true }),
    );
  }
}

customElements.define('mark-lost-modal-bks', MarkLostModalBks);
