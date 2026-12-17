import { LitElement, html } from 'lit';
import { coverUploadStyles } from './cover-upload-bks-styles.js';
import { getDemoMode } from '../../../api/demo.js';
import '../../../components/button-bks/button-bks.js';
import '../../../components/spinner-bks/spinner-bks.js';
import '../../../components/error-message-bks/error-message-bks.js';

export class CoverUploadBks extends LitElement {
  static styles = [coverUploadStyles];

  static properties = {
    coverUrl: { type: String }, // Object URL of a stored cover, or data URL of a lookup preview
    isLoading: { type: Boolean },
    _previewUrl: { type: String, state: true }, // Local preview URL
    _file: { type: Object, state: true }, // Uploaded file
    _demoMode: { state: true }, // null until the server has answered
    _refusalShown: { state: true },
  };

  constructor() {
    super();
    this.coverUrl = null;
    this.isLoading = false;
    this._previewUrl = null;
    this._file = null;
    this._demoMode = null;
    this._refusalShown = false;
  }

  connectedCallback() {
    super.connectedCallback();
    this._loadDemoMode();
  }

  // Read on every connection, never cached: the form is rebuilt each time it opens, and
  // must follow a server restarted in or out of demo mode.
  async _loadDemoMode() {
    try {
      const { enabled } = await getDemoMode();
      this._demoMode = enabled;
    } catch {
      // Without an answer the form is what it is outside demo mode; the server still refuses.
      this._demoMode = false;
    }
  }

  disconnectedCallback() {
    super.disconnectedCallback();
    this._cleanupPreview();
  }

  updated(changedProperties) {
    if (changedProperties.has('coverUrl') && this.coverUrl) {
      this.isLoading = true;
    }
  }

  render() {
    return html`
      ${this._coverDisplayTpl()}
      <button-bks
        type="button"
        label="Change Cover"
        @click=${this._handleUploadClick}
      ></button-bks>
      ${this._refusalShown
        ? html`<error-message-bks
            class="cover-refusal"
            message="Covers cannot be changed in demo mode."
          ></error-message-bks>`
        : ''}
      ${this._demoMode === false
        ? html`<input
            id="cover-upload"
            class="cover-input"
            type="file"
            accept="image/jpeg,image/jpg,.jpg,.jpeg"
            @change=${this._handleCoverChange}
          />`
        : ''}
    `;
  }

  _coverDisplayTpl() {
    // Prioritize user-uploaded preview over external URL
    if (this._previewUrl) {
      return html`
        <div class="cover-wrapper">
          ${this.isLoading ? html`<spinner-bks></spinner-bks>` : ''}
          <img
            src="${this._previewUrl}"
            alt="Book cover preview"
            class="cover-preview"
            style="${this.isLoading ? 'visibility:hidden' : ''}"
            @load=${this._handleCoverLoaded}
            @error=${this._handleCoverError}
          />
        </div>
      `;
    }

    if (this.coverUrl) {
      return html`
        <div class="cover-wrapper">
          ${this.isLoading ? html`<spinner-bks></spinner-bks>` : ''}
          <img
            src="${this.coverUrl}"
            alt="Book cover preview"
            class="cover-preview"
            style="${this.isLoading ? 'visibility:hidden' : ''}"
            @load=${this._handleCoverLoaded}
            @error=${this._handleCoverError}
          />
        </div>
      `;
    }

    return html`
      <div class="no-cover-container cover-preview">
        <p class="no-cover">No cover available</p>
      </div>
    `;
  }

  _handleUploadClick() {
    if (this._demoMode === true) {
      this._refusalShown = true;
    } else if (this._demoMode === false) {
      this.shadowRoot.getElementById('cover-upload').click();
    }
  }

  _handleCoverChange(e) {
    const input = e.target;
    const file = input.files && input.files[0];

    if (!file) {
      this._cleanupPreview();
      this._file = null;
      this.isLoading = false;
      this._notifyCoverChange(null);
      return;
    }

    // Validate file type - only accept JPEG
    const isJpeg = file.type === 'image/jpeg' || file.type === 'image/jpg';
    const hasJpegExtension =
      file.name.toLowerCase().endsWith('.jpg') ||
      file.name.toLowerCase().endsWith('.jpeg');

    if (!isJpeg && !hasJpegExtension) {
      this._cleanupPreview();
      this._file = null;
      this.isLoading = false;
      input.value = '';
      this._notifyCoverChange(null);

      // Dispatch error event to be handled by parent component
      this.dispatchEvent(
        new CustomEvent('cover-error', {
          detail: { message: 'Only JPEG images (.jpg, .jpeg) are allowed' },
          bubbles: true,
          composed: true,
        }),
      );
      return;
    }

    this._cleanupPreview();
    this._file = file;
    this._previewUrl = URL.createObjectURL(file);
    this.isLoading = true;
    this._notifyCoverChange(file);
  }

  _handleCoverLoaded() {
    this.isLoading = false;
  }

  _handleCoverError() {
    this.isLoading = false;
    if (!this._file && this.coverUrl) {
      // External cover failed to load
      this.coverUrl = null;
    }
    this.requestUpdate();
  }

  _cleanupPreview() {
    if (this._previewUrl) {
      URL.revokeObjectURL(this._previewUrl);
      this._previewUrl = null;
    }
  }

  _notifyCoverChange(file) {
    this.dispatchEvent(
      new CustomEvent('cover-change', {
        detail: { file },
      }),
    );
  }

  /**
   * Public method to get the current cover (File or URL)
   */
  getCover() {
    return this._file || this.coverUrl || null;
  }

  /**
   * Whether the user picked a new image during this session.
   * When updating a book, `coverUrl` is the cover already stored for it, so this is
   * what distinguishes "replace the cover" from "leave the existing one alone".
   */
  hasNewCover() {
    return Boolean(this._file);
  }

  /**
   * Public method to reset the cover upload
   */
  reset() {
    this._cleanupPreview();
    this._file = null;
    this.coverUrl = null;
    this.isLoading = false;
    const input = this.shadowRoot.getElementById('cover-upload');
    if (input) {
      input.value = '';
    }
  }
}

customElements.define('cover-upload-bks', CoverUploadBks);
