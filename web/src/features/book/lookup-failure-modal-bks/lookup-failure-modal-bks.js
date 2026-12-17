import { LitElement, html, nothing } from 'lit';
import { lookupFailureModalBksStyles } from './lookup-failure-modal-bks-styles.js';
import '../../../components/modal-bks/modal-bks.js';
import '../../../components/button-bks/button-bks.js';

export class LookupFailureModalBks extends LitElement {
  static styles = lookupFailureModalBksStyles;

  static properties = {
    open: { type: Boolean, reflect: true },
    isbn: { type: String },
    notFound: { type: Boolean },
  };

  constructor() {
    super();
    this.open = false;
    this.isbn = '';
    this.notFound = false;
  }

  render() {
    return html`
      <modal-bks ?open=${this.open}>
        <div class="lookup-failure-content">
          <div class="warning-icon">
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">
              <path d="M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z" />
            </svg>
          </div>
          <h2>
            ${this.notFound ? 'Book not found' : 'Open Library unavailable'}
          </h2>
          <p role="alert">
            ${this.notFound
              ? html`No book with ISBN <strong>${this.isbn}</strong> was found
                  on Open Library.`
              : 'Open Library could not be reached. Try again in a moment.'}
          </p>
          <div class="button-container">
            <button-bks
              variant="secondary"
              label="Fill in the details manually"
              @button-click=${() => this._emit('fill-in-manually')}
            ></button-bks>
            ${this.notFound
              ? nothing
              : html`<button-bks
                  label="Try again"
                  @button-click=${() => this._emit('retry-lookup')}
                ></button-bks>`}
          </div>
        </div>
      </modal-bks>
    `;
  }

  _emit(type) {
    this.dispatchEvent(
      new CustomEvent(type, { bubbles: true, composed: true }),
    );
  }
}

customElements.define('lookup-failure-modal-bks', LookupFailureModalBks);
