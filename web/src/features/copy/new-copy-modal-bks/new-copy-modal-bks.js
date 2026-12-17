import { LitElement, html } from 'lit';
import { newCopyModalBksStyles } from './new-copy-modal-bks-styles.js';
import { sharedStyles } from '../../../shared-styles.js';
import { createCopy } from '../../../api/copy.js';
import { getLibraries } from '../../../api/library.js';
import '../../../components/modal-bks/modal-bks.js';
import '../../../components/button-bks/button-bks.js';
import '../../../components/error-message-bks/error-message-bks.js';

export class NewCopyModalBks extends LitElement {
  static styles = [sharedStyles, newCopyModalBksStyles];

  static properties = {
    open: { type: Boolean, reflect: true },
    bookId: { type: Number },
    suggestedLibraryId: { type: Number },
    suggestedSectionName: { type: String },
    _libraries: { state: true },
    _libraryId: { state: true },
    _sectionName: { state: true },
    _error: { state: true },
    _submitting: { state: true },
  };

  constructor() {
    super();
    this.open = false;
    this.bookId = null;
    this.suggestedLibraryId = null;
    this.suggestedSectionName = '';
    this._libraries = [];
    this._libraryId = '';
    this._sectionName = '';
    this._error = '';
    this._submitting = false;
  }

  willUpdate(changedProperties) {
    if (changedProperties.has('open') && this.open) {
      this._libraryId = this.suggestedLibraryId
        ? String(this.suggestedLibraryId)
        : '';
      this._sectionName = this.suggestedSectionName ?? '';
      this._error = '';
      this._loadLibraries();
    }
  }

  async _loadLibraries() {
    try {
      this._libraries = await getLibraries();
      if (!this._libraryId && this._libraries.length === 1) {
        this._libraryId = String(this._libraries[0].id);
      }
    } catch (err) {
      this._error = err.message;
    }
  }

  render() {
    return html`
      <modal-bks ?open=${this.open} @modal-close=${this._handleClose}>
        <div class="new-copy-modal-content">
          <h2>Add a copy</h2>
          ${this._error
            ? html`<error-message-bks
                class="new-copy-error"
                .message=${this._error}
              ></error-message-bks>`
            : ''}
          <form @submit=${this._handleSubmit}>
            <div class="new-copy-form-group">
              <label for="new-copy-library">Library</label>
              <select
                id="new-copy-library"
                required
                .value=${this._libraryId}
                @change=${e => {
                  this._libraryId = e.target.value;
                }}
              >
                <option value="" disabled ?selected=${!this._libraryId}>
                  Select a library
                </option>
                ${this._libraries.map(
                  library => html`
                    <option
                      value=${library.id}
                      ?selected=${String(library.id) === this._libraryId}
                    >
                      ${library.name}
                    </option>
                  `,
                )}
              </select>
            </div>
            <div class="new-copy-form-group">
              <label for="new-copy-section">Section</label>
              <input
                id="new-copy-section"
                type="text"
                maxlength="255"
                required
                .value=${this._sectionName}
                @input=${e => {
                  this._sectionName = e.target.value;
                }}
                placeholder="e.g.: Foreign languages"
              />
            </div>
            <div class="button-container">
              <button-bks
                type="submit"
                label="Add copy"
                ?disabled=${this._submitting}
              ></button-bks>
              <button-bks
                variant="secondary"
                type="button"
                label="Cancel"
                @button-click=${this._handleClose}
              ></button-bks>
            </div>
          </form>
        </div>
      </modal-bks>
    `;
  }

  _handleClose() {
    this.dispatchEvent(
      new CustomEvent('modal-close', { bubbles: true, composed: true }),
    );
  }

  async _handleSubmit(e) {
    e.preventDefault();
    this._submitting = true;
    this._error = '';

    try {
      await createCopy({
        bookId: this.bookId,
        libraryId: Number(this._libraryId),
        sectionName: this._sectionName.trim(),
        status: 'available',
      });
      this.dispatchEvent(
        new CustomEvent('copy-created', {
          detail: { bookId: this.bookId },
          bubbles: true,
          composed: true,
        }),
      );
    } catch (err) {
      this._error = err.message;
    } finally {
      this._submitting = false;
    }
  }
}

customElements.define('new-copy-modal-bks', NewCopyModalBks);
