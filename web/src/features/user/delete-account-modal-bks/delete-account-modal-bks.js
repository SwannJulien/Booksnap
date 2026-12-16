import { LitElement, html, nothing } from 'lit';
import { deleteAccountModalBksStyles } from './delete-account-modal-bks-styles.js';
import { DEMO_ACCOUNT_LOCKED, deleteUser } from '../../../api/user.js';
import { accountName } from '../account-name.js';
import '../../../components/modal-bks/modal-bks.js';
import '../../../components/button-bks/button-bks.js';
import '../../../components/error-message-bks/error-message-bks.js';

const DELETE_ERROR = 'The account could not be deleted.';

export class DeleteAccountModalBks extends LitElement {
  static styles = deleteAccountModalBksStyles;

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
        <h2>Delete account</h2>
        <p>
          ${accountName(this.account)} has never been used. The account will be
          removed for good.
        </p>
        ${this._error
          ? html`<error-message-bks
              class="form-error"
              .message=${this._error}
            ></error-message-bks>`
          : nothing}
        <div class="button-container">
          <button-bks
            variant="danger"
            label="Delete"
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
      await deleteUser(this.account.id);
      this.dispatchEvent(
        new CustomEvent('account-deleted', {
          bubbles: true,
          composed: true,
        }),
      );
      if (this._attempt === attempt) this._handleClose();
    } catch (error) {
      if (this._attempt === attempt) {
        this._error =
          error.status === DEMO_ACCOUNT_LOCKED ? error.message : DELETE_ERROR;
      }
    } finally {
      if (this._attempt === attempt) this._submitting = false;
    }
  }
}

customElements.define('delete-account-modal-bks', DeleteAccountModalBks);
