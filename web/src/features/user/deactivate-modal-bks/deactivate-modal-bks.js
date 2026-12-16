import { LitElement, html, nothing } from 'lit';
import { deactivateModalBksStyles } from './deactivate-modal-bks-styles.js';
import {
  DEMO_ACCOUNT_LOCKED,
  deactivateUser,
  getDeactivationPreview,
} from '../../../api/user.js';
import { formatDate } from '../../../utils/dateFormatter.js';
import { accountName } from '../account-name.js';
import '../../../components/modal-bks/modal-bks.js';
import '../../../components/button-bks/button-bks.js';
import '../../../components/error-message-bks/error-message-bks.js';

const DEACTIVATE_ERROR = 'The account could not be deactivated.';

export class DeactivateModalBks extends LitElement {
  static styles = deactivateModalBksStyles;

  static properties = {
    open: { type: Boolean, reflect: true },
    account: { type: Object },
    _preview: { type: String, state: true },
    _loans: { type: Array, state: true },
    _holdsToExpire: { type: Number, state: true },
    _error: { type: String, state: true },
    _submitting: { type: Boolean, state: true },
  };

  constructor() {
    super();
    this.open = false;
    this.account = null;
    this._previewRequest = 0;
    this._resetState();
  }

  willUpdate(changedProperties) {
    if (!changedProperties.has('open')) return;
    this._resetState();
    if (this.open && this.account) this._loadPreview();
  }

  _resetState() {
    this._preview = 'loading';
    this._loans = [];
    this._holdsToExpire = 0;
    this._error = '';
    this._submitting = false;
    this._attempt = null;
  }

  async _loadPreview() {
    this._previewRequest += 1;
    const request = this._previewRequest;
    this._preview = 'loading';

    try {
      const preview = await getDeactivationPreview(this.account.id);
      if (request !== this._previewRequest || !this.open) return;
      this._loans = preview.loansInProgress;
      this._holdsToExpire = preview.holdsToExpire;
      this._preview = 'ready';
    } catch {
      if (request !== this._previewRequest || !this.open) return;
      this._preview = 'failed';
    }
  }

  get _name() {
    return accountName(this.account);
  }

  render() {
    return html`
      <modal-bks ?open=${this.open} @modal-close=${this._handleClose}>
        ${this.account
          ? html`<div class="content">
              <h2>Deactivate account</h2>
              ${this._bodyTpl}
            </div>`
          : nothing}
      </modal-bks>
    `;
  }

  get _bodyTpl() {
    if (this._preview === 'loading') return this._loadingTpl;
    if (this._preview === 'failed') return this._failedTpl;
    if (this._loans.length) return this._refusalTpl;
    return this._confirmTpl;
  }

  // Neither the notice nor the refusal: which one applies is not known yet.
  get _loadingTpl() {
    return html`
      <div class="button-container">
        <button-bks label="Deactivate" disabled></button-bks>
        <button-bks
          variant="secondary"
          label="Cancel"
          @button-click=${this._handleClose}
        ></button-bks>
      </div>
    `;
  }

  get _confirmTpl() {
    return html`
      <p>
        ${this._name} will be signed out and will no longer be able to sign in.
      </p>
      <p>Holds that will expire: ${this._holdsToExpire}.</p>
      ${this._error
        ? html`<error-message-bks
            class="form-error"
            .message=${this._error}
          ></error-message-bks>`
        : nothing}
      <div class="button-container">
        <button-bks
          label="Deactivate"
          ?disabled=${this._submitting}
          @button-click=${this._handleSubmit}
        ></button-bks>
        <button-bks
          variant="secondary"
          label="Cancel"
          @button-click=${this._handleClose}
        ></button-bks>
      </div>
    `;
  }

  get _refusalTpl() {
    return html`
      <p>
        ${this._name} cannot be deactivated while this account has loans in
        progress. Each book must be returned, or its loan marked as lost, first.
      </p>
      <ul>
        ${this._loans.map(
          loan => html`
            <li>
              <span class="loan-title">${loan.title}</span>
              <span class="loan-detail">${loan.identificationCode}</span>
              <span class="loan-detail">Due ${formatDate(loan.endDate)}</span>
              ${loan.late ? html`<span class="late">Late</span>` : nothing}
            </li>
          `,
        )}
      </ul>
      <div class="button-container">
        <button-bks
          variant="secondary"
          label="Close"
          @button-click=${this._handleClose}
        ></button-bks>
      </div>
    `;
  }

  get _failedTpl() {
    return html`
      <error-message-bks
        class="form-error"
        .message=${DEACTIVATE_ERROR}
      ></error-message-bks>
      <div class="button-container">
        <button-bks
          variant="secondary"
          label="Cancel"
          @button-click=${this._handleClose}
        ></button-bks>
      </div>
    `;
  }

  _handleClose() {
    this.dispatchEvent(
      new CustomEvent('modal-close', { bubbles: true, composed: true }),
    );
  }

  async _handleSubmit() {
    if (this._preview !== 'ready' || this._submitting) return;

    this._error = '';
    this._submitting = true;
    const attempt = {};
    this._attempt = attempt;
    try {
      await deactivateUser(this.account.id);
      this.dispatchEvent(
        new CustomEvent('account-deactivated', {
          bubbles: true,
          composed: true,
        }),
      );
      if (this._attempt === attempt) this._handleClose();
    } catch (err) {
      if (this._attempt !== attempt) return;
      if (err.status === DEMO_ACCOUNT_LOCKED) {
        this._error = err.message;
      } else if (err.status === 409) {
        // A loan recorded at the counter since the preview: show it instead of a bare failure.
        await this._loadPreview();
        if (this._attempt === attempt && !this._loans.length) {
          this._error = DEACTIVATE_ERROR;
        }
      } else {
        this._error = DEACTIVATE_ERROR;
      }
    } finally {
      if (this._attempt === attempt) this._submitting = false;
    }
  }
}

customElements.define('deactivate-modal-bks', DeactivateModalBks);
