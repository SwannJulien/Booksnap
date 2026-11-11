import { LitElement, html } from 'lit';
import { markLostModalBksStyles } from './mark-lost-modal-bks-styles.js';
import { markBorrowingLost } from '../../../api/borrowing.js';
import '../../../components/modal-bks/modal-bks.js';
import '../../../components/button-bks/button-bks.js';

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
  };

  constructor() {
    super();
    this.open = false;
    this.borrowingId = null;
    this.bookTitle = '';
    this.identificationCode = '';
    this.studentName = '';
    this._resetState();
  }

  willUpdate(changedProperties) {
    if (changedProperties.has('open') && this.open) {
      this._resetState();
    }
  }

  _resetState() {
    this._step = 'confirm';
    this._submitting = false;
    this._error = '';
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
        ${this._error ? html`<p class="error">${this._error}</p>` : ''}
        <div class="button-container">
          <button-bks
            label="Mark as lost"
            ?disabled=${this._submitting}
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
