import { LitElement, html, nothing } from 'lit';
import { reactivateModalBksStyles } from './reactivate-modal-bks-styles.js';
import { reactivateUser } from '../../../api/user.js';
import { accountName } from '../account-name.js';
import '../../../components/modal-bks/modal-bks.js';
import '../../../components/button-bks/button-bks.js';
import '../../../components/error-message-bks/error-message-bks.js';

const REACTIVATE_ERROR = 'The account could not be reactivated.';

export class ReactivateModalBks extends LitElement {
  static styles = reactivateModalBksStyles;

  static properties = {
    open: { type: Boolean, reflect: true },
    account: { type: Object },
    _error: { type: String, state: true },
    _submitting: { type: Boolean, state: true },
  };

  constructor() {
    super();
    this.open = false;
    this.account = null;
    this._resetState();
  }

  willUpdate(changedProperties) {
    if (changedProperties.has('open')) this._resetState();
  }

  _resetState() {
    this._error = '';
    this._submitting = false;
    this._attempt = null;
  }

  render() {
    return html`
      <modal-bks ?open=${this.open} @modal-close=${this._handleClose}>
        ${this.account ? this._contentTpl : nothing}
      </modal-bks>
    `;
  }

  get _contentTpl() {
    return html`
      <div class="content">
        <h2>Reactivate account</h2>
        <p>
          ${accountName(this.account)} will be able to sign in again. Expired
          holds are not restored.
        </p>
        ${this._error
          ? html`<error-message-bks
              class="form-error"
              .message=${this._error}
            ></error-message-bks>`
          : nothing}
        <div class="button-container">
          <button-bks
            label="Reactivate"
            ?disabled=${this._submitting}
            @button-click=${this._handleSubmit}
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

  _handleClose() {
    this.dispatchEvent(
      new CustomEvent('modal-close', { bubbles: true, composed: true }),
    );
  }

  async _handleSubmit() {
    if (this._submitting) return;

    this._error = '';
    this._submitting = true;
    const attempt = {};
    this._attempt = attempt;
    try {
      await reactivateUser(this.account.id);
      this.dispatchEvent(
        new CustomEvent('account-reactivated', {
          bubbles: true,
          composed: true,
        }),
      );
      if (this._attempt === attempt) this._handleClose();
    } catch {
      if (this._attempt === attempt) this._error = REACTIVATE_ERROR;
    } finally {
      if (this._attempt === attempt) this._submitting = false;
    }
  }
}

customElements.define('reactivate-modal-bks', ReactivateModalBks);
