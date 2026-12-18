import { Router } from '@vaadin/router';
import { LitElement, html } from 'lit';
import { loginView } from './login-view-styles.js';
import '../../components/button-bks/button-bks.js';
import { login } from '../../api/auth.js';
import { getDemoMode } from '../../api/demo.js';
import {
  setAuthenticatedUser,
  takeRememberedDestination,
  takeSessionExpired,
} from '../../auth-state.js';
import '../../components/error-message-bks/error-message-bks.js';

// Where a sign-in lands when nothing else was asked for — someone who came to /login on
// their own rather than being sent there by the route guard.
const DEFAULT_AFTER_LOGIN_PATH = '/';

// Worded so that the first one says nothing about the account. "Unknown email" and "wrong
// password" have to be the same sentence here, for the same reason the server answers both
// with a single message (US-005): anything that tells them apart turns this form into a
// way of asking whether an address belongs to the school.
const VISIBILITY_ICON =
  'M480-320q75 0 127.5-52.5T660-500q0-75-52.5-127.5T480-680q-75 0-127.5 52.5T300-500q0 75 52.5 127.5T480-320Zm0-72q-45 0-76.5-31.5T372-500q0-45 31.5-76.5T480-608q45 0 76.5 31.5T588-500q0 45-31.5 76.5T480-392Zm0 192q-146 0-266-81.5T40-500q54-137 174-218.5T480-800q146 0 266 81.5T920-500q-54 137-174 218.5T480-200Zm0-300Zm0 220q113 0 207.5-59.5T832-500q-50-101-144.5-160.5T480-720q-113 0-207.5 59.5T128-500q50 101 144.5 160.5T480-280Z';
const VISIBILITY_OFF_ICON =
  'm644-428-58-58q9-47-27-88t-93-32l-58-58q17-8 34.5-12t37.5-4q75 0 127.5 52.5T660-500q0 20-4 37.5T644-428Zm128 126-58-56q38-29 67.5-63.5T832-500q-50-101-143.5-160.5T480-720q-29 0-57 4t-55 12l-62-62q41-17 84-25.5t90-8.5q151 0 269 83.5T920-500q-23 59-60.5 109.5T772-302Zm20 246L624-222q-35 11-70.5 16.5T480-200q-151 0-269-83.5T40-500q21-53 53-98.5t73-81.5L56-792l56-56 736 736-56 56ZM222-624q-29 26-53 57t-41 67q50 101 143.5 160.5T480-280q20 0 39-2.5t39-5.5l-36-38q-11 3-21 4.5t-21 1.5q-75 0-127.5-52.5T300-500q0-11 1.5-21t4.5-21l-84-82Zm319 93Zm-151 75Z';

const INVALID_CREDENTIALS_MESSAGE = 'Email or password is incorrect.';
const UNREACHABLE_SERVER_MESSAGE =
  'Booksnap cannot be reached. Check your connection, then try again.';
const UNEXPECTED_ERROR_MESSAGE =
  'Something went wrong while signing in. Please try again.';

// Shown to someone who did not come here on purpose: they were working, and the session
// went. Worded as an explanation rather than an error, because nothing they did was wrong.
const SESSION_EXPIRED_MESSAGE =
  'Your session has expired. Sign in again to carry on where you left off.';

// Spelled out, unlike the "Admin" of the Users list: this is a stranger's first screen.
const DEMO_ROLE_LABELS = { admin: 'Administrator', librarian: 'Librarian' };
const DEMO_ROLE_DESCRIPTIONS = {
  admin: 'Everything, including students and staff',
  librarian: 'Catalog, loans, returns and holds',
};

// No counts: they would silently go stale whenever the demo dataset changes.
const DEMO_HIGHLIGHTS = [
  'Preschool & Primary libraries',
  'A year of loans',
  'Overdue loans to chase',
  'Holds waiting',
];

export class LoginView extends LitElement {
  static styles = [loginView];

  static properties = {
    isSubmitting: { type: Boolean },
    errorMessage: { type: String },
    noticeMessage: { type: String },
    _passwordVisible: { state: true },
    _demoAccounts: { state: true }, // null until the server has answered
  };

  constructor() {
    super();
    this.isSubmitting = false;
    this.errorMessage = '';
    this._passwordVisible = false;
    this._demoAccounts = null;
    // Read once, here, because taking it clears it: a fresh view is built on every
    // navigation to this route, and only the one the expiry sent here should say so.
    this.noticeMessage = takeSessionExpired() ? SESSION_EXPIRED_MESSAGE : '';
  }

  connectedCallback() {
    super.connectedCallback();
    this._loadDemoAccounts();
  }

  async _loadDemoAccounts() {
    try {
      const { enabled, accounts } = await getDemoMode();
      this._demoAccounts = enabled ? accounts : [];
    } catch {
      // Without an answer the screen is what it is outside demo mode: the form still works.
      this._demoAccounts = [];
    }
  }

  render() {
    // Nothing until the server has answered: in demo mode the form would flash and vanish.
    if (this._demoAccounts === null) {
      return '';
    }

    return this._demoAccounts.length > 0
      ? this._renderDemoWelcome()
      : this._renderSignInCard();
  }

  _renderSignInCard() {
    return html`
      <section class="card login-card" aria-labelledby="sign-in-title">
        <p class="logo">Booksnap</p>
        <h1 id="sign-in-title" class="card-title">Sign in</h1>
        <p class="hint">Use the email address the library knows you by.</p>

        ${this._renderNotice()}

        <form
          class="login-form"
          @submit=${this._handleSubmit}
          @keydown=${this._handleKeydown}
        >
          <label for="email">Email</label>
          <input
            id="email"
            type="email"
            name="email"
            autocomplete="username"
            maxlength="254"
            required
          />

          <label for="password">Password</label>
          <div class="password-field">
            <input
              id="password"
              type=${this._passwordVisible ? 'text' : 'password'}
              name="password"
              autocomplete="current-password"
              maxlength="72"
              required
            />
            <button
              class="password-toggle"
              type="button"
              aria-label=${this._passwordVisible
                ? 'Hide password'
                : 'Show password'}
              aria-pressed=${this._passwordVisible}
              @click=${this._togglePasswordVisibility}
            >
              <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 -960 960 960">
                <path
                  d=${this._passwordVisible
                    ? VISIBILITY_OFF_ICON
                    : VISIBILITY_ICON}
                />
              </svg>
            </button>
          </div>

          <button-bks
            type="submit"
            label="${this.isSubmitting ? 'Signing in…' : 'Sign in'}"
            ?disabled=${this.isSubmitting}
          ></button-bks>
        </form>

        ${this._renderError()}
      </section>
    `;
  }

  _renderDemoWelcome() {
    return html`
      <div class="demo">
        <section class="demo-welcome" aria-labelledby="demo-welcome-title">
          <p class="logo">Booksnap</p>
          <h1 id="demo-welcome-title">You're in demo mode</h1>
          <p class="demo-lead">
            A school library, ready to use: a catalog already on the shelves,
            students already borrowing, some of them late. Add a book, lend it,
            take it back, place a hold. The demo does almost everything Booksnap
            does.
          </p>
          <ul class="demo-highlights">
            ${DEMO_HIGHLIGHTS.map(highlight => html`<li>${highlight}</li>`)}
          </ul>
          <p class="demo-reset">
            The demo is reset regularly. Book covers and the demo accounts
            cannot be changed.
          </p>
        </section>

        <section class="demo-accounts" aria-labelledby="demo-accounts-title">
          <h2 id="demo-accounts-title">Sign in as</h2>
          ${this._renderNotice()}
          <ul>
            ${this._demoAccounts.map(account =>
              this._renderDemoAccount(account),
            )}
          </ul>
          ${this._renderError()}
        </section>
      </div>
    `;
  }

  // The visible "Sign in →" is the same on both buttons, so aria-label carries the name
  // that tells them apart; the description is still announced through aria-describedby.
  _renderDemoAccount(account) {
    const label = DEMO_ROLE_LABELS[account.role] ?? account.role;
    const descriptionId = `demo-role-${account.role}`;
    return html`
      <li>
        <button
          type="button"
          aria-label="Sign in as ${label}"
          aria-describedby=${descriptionId}
          ?disabled=${this.isSubmitting}
          @click=${() => this._signIn(account.email, account.password)}
        >
          <strong>${label}</strong>
          <span id=${descriptionId} class="demo-role-description"
            >${DEMO_ROLE_DESCRIPTIONS[account.role] ?? ''}</span
          >
          <span class="demo-go" aria-hidden="true">Sign in →</span>
        </button>
      </li>
    `;
  }

  _togglePasswordVisibility() {
    this._passwordVisible = !this._passwordVisible;
  }

  /**
   * The reason the sign-in screen was reached, above the form rather than under it: it
   * explains what happened before the user starts typing, whereas an error explains what
   * came of what they typed.
   *
   * role="status" and not "alert": nothing has failed, so the announcement waits for a
   * pause instead of interrupting a screen reader mid-sentence.
   */
  _renderNotice() {
    if (!this.noticeMessage) {
      return '';
    }

    return html`<p class="message notice" role="status">
      ${this.noticeMessage}
    </p>`;
  }

  _renderError() {
    if (!this.errorMessage) {
      return '';
    }

    return html`<error-message-bks
      class="error"
      .message=${this.errorMessage}
    ></error-message-bks>`;
  }

  /**
   * Submits on Enter from either field.
   *
   * Needed because `button-bks` is a form-associated custom element, which the browser
   * does not count as a submit button: the form therefore has none, and implicit
   * submission then only happens on a form with a single field. This one has two, so
   * without this handler Enter does nothing at all.
   */
  _handleKeydown(event) {
    // event.target is retargeted to the host of whatever shadow root the key was pressed
    // in, so this is false for Enter on the button — which submits through its own click.
    const pressedInAField = event.target.tagName === 'INPUT';

    if (event.key !== 'Enter' || !pressedInAField || this.isSubmitting) {
      return;
    }

    event.preventDefault();
    // requestSubmit, not submit: it runs the constraint validation that stops an empty
    // form before any request is made, and it fires the submit event this view listens to.
    event.currentTarget.requestSubmit();
  }

  _handleSubmit(event) {
    // Without this the browser navigates and re-sends the password as a form field to a
    // page that expects none.
    event.preventDefault();

    const formData = new FormData(event.target);
    // Passed straight through and never assigned to a property: a reactive `password`
    // would keep the plain text alive in the component for as long as the view is on screen.
    this._signIn(formData.get('email'), formData.get('password'));
  }

  async _signIn(email, password) {
    // The buttons are disabled while a sign-in is in flight; the Enter key is not, and a
    // second call would go out with the first still open.
    if (this.isSubmitting) {
      return;
    }

    this.errorMessage = '';
    this.isSubmitting = true;

    try {
      const user = await login(email, password);
      // Published before navigating: the guard on the destination route reads this, and it
      // saves the /auth/me the rest of the application would otherwise need for something
      // the sign-in already answered.
      setAuthenticatedUser(user);
      Router.go(takeRememberedDestination() ?? DEFAULT_AFTER_LOGIN_PATH);
    } catch (error) {
      this.errorMessage = LoginView._messageFor(error);
      this._clearPassword();
    } finally {
      this.isSubmitting = false;
    }
  }

  /**
   * A refused sign-in and an unreachable server are two different problems with two
   * different fixes, and telling the user the wrong one sends them looking in the wrong
   * place. `error.status` is what separates them: the API layer attaches it to every
   * answer it got, and a `fetch` that never got one rejects without it.
   */
  static _messageFor(error) {
    if (error.status === 401) {
      return INVALID_CREDENTIALS_MESSAGE;
    }

    if (error.status === undefined) {
      return UNREACHABLE_SERVER_MESSAGE;
    }

    return UNEXPECTED_ERROR_MESSAGE;
  }

  /**
   * Empties the password field after a failed attempt, and leaves the email alone —
   * retyping the address is the part that was not the user's mistake.
   */
  _clearPassword() {
    const passwordInput = this.shadowRoot.querySelector('#password');

    if (passwordInput) {
      passwordInput.value = '';
      passwordInput.focus();
    }
  }
}

customElements.define('login-view', LoginView);
