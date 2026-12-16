import { LitElement, html, nothing } from 'lit';
import { errorMessageBksStyles } from './error-message-bks-styles.js';

export class ErrorMessageBks extends LitElement {
  static styles = [errorMessageBksStyles];

  static properties = {
    message: { type: String },
    dismissible: { type: Boolean },
  };

  constructor() {
    super();
    this.message = '';
    this.dismissible = false;
  }

  render() {
    if (!this.message) {
      return nothing;
    }

    return html`
      <p class="message" role="alert">
        <span class="text">${this.message}</span>
        ${this.dismissible
          ? html`<button
              class="dismiss"
              type="button"
              aria-label="Dismiss"
              @click=${this._dismiss}
            >
              ×
            </button>`
          : nothing}
      </p>
    `;
  }

  _dismiss() {
    this.dispatchEvent(
      new CustomEvent('message-dismiss', { bubbles: true, composed: true }),
    );
  }
}

customElements.define('error-message-bks', ErrorMessageBks);
