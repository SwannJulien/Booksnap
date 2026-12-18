import { css } from 'lit';
import { sharedStyles } from '../../shared-styles.js';

// sharedStyles first: the rules below have to be able to override its `input` block, and
// two sheets of equal specificity are decided by the later one.
export const loginView = [
  sharedStyles,
  css`
    :host {
      box-sizing: border-box;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      width: 100%;
      /* Not 100vh: <main> already carries padding of its own, and the two together add
         up to a page that scrolls by a few pixels with nothing below the fold. */
      min-height: 80vh;
      padding: 2rem 1rem;
    }

    .login-card {
      box-sizing: border-box;
      width: 100%;
      max-width: 26rem;
      margin: 0;
    }

    .logo {
      font-family: var(--font-title), sans-serif;
      font-weight: 600;
      font-size: var(--step-3);
      color: var(--clr-accent);
    }

    .card-title {
      font-family: var(--font-title), sans-serif;
      font-weight: 600;
      font-size: var(--step-1);
      margin-bottom: 0.5rem;
    }

    .hint {
      margin: 0 0 1.5rem;
      color: var(--clr-text-muted);
      font-size: var(--step--1);
    }

    .login-form {
      display: grid;
      gap: 0.5rem;
    }

    /* In rem, like the book form: the shared 0.6em shrinks with the smaller mobile font
       and leaves the field thin. */
    .login-form input {
      box-sizing: border-box;
      width: 100%;
      padding: 1rem;
      background-color: var(--clr-main-dark);
      color: var(--clr-text-light);
    }

    .password-field {
      position: relative;
    }

    .password-field input {
      padding-right: 3rem;
    }

    .password-toggle {
      position: absolute;
      top: 50%;
      right: 0.5rem;
      transform: translateY(-50%);
      display: flex;
      padding: 0.25rem;
      border: none;
      background: none;
      cursor: pointer;
    }

    .password-toggle svg {
      width: 24px;
      height: 24px;
      fill: var(--clr-text-muted);
    }

    .password-toggle:hover svg,
    .password-toggle:focus-visible svg {
      fill: var(--clr-text-light);
    }

    .login-form label:not(:first-of-type) {
      margin-top: 0.75rem;
    }

    .login-form button-bks {
      justify-self: start;
    }

    .message {
      margin: 1.25rem 0 0;
      padding: 0.75em 1em;
      border-radius: var(--border-radius-default);
      font-size: var(--step--1);
    }

    .error {
      margin: 1.25rem 0 0;
    }

    /* Not the error colours: an expired session is a fact to state, not a mistake to
       flag, and using the same red would make the screen look like the sign-in already
       failed before anything was typed. */
    .message.notice {
      margin: 0 0 1.25rem;
      background-color: var(--clr-accent-badge);
      color: var(--clr-accent);
    }

    .demo {
      display: grid;
      grid-template-columns: minmax(0, 1.25fr) minmax(0, 1fr);
      width: 100%;
      max-width: 72rem;
      border: 1px solid var(--clr-border);
      border-radius: var(--border-radius-default);
      overflow: hidden;
    }

    .demo-welcome {
      display: flex;
      flex-direction: column;
      justify-content: center;
      gap: 1rem;
      padding: 3rem clamp(1.25rem, 4vw, 3.5rem);
      background-color: var(--clr-card-gray);
    }

    .demo-welcome .logo {
      margin: 0;
    }

    .demo-welcome h1 {
      margin: 0;
      font-family: var(--font-title), sans-serif;
      font-weight: 600;
      font-size: var(--step-4);
      line-height: 1.1;
    }

    .demo-lead {
      margin: 0;
      font-size: var(--step-0);
      line-height: 1.55;
    }

    .demo-highlights {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }

    .demo-highlights li {
      padding: 0.3rem 0.8rem;
      border-radius: 999px;
      background-color: var(--clr-accent-badge);
      color: var(--clr-accent);
      font-size: var(--step--1);
      font-weight: 600;
    }

    .demo-reset {
      margin: 0;
      color: var(--clr-text-muted);
      font-size: var(--step--1);
    }

    .demo-accounts {
      display: flex;
      flex-direction: column;
      justify-content: center;
      gap: 1rem;
      padding: 3rem clamp(1.25rem, 4vw, 3rem);
      background-color: var(--clr-nav-dark);
    }

    .demo-accounts h2 {
      margin: 0;
      font-family: var(--font-title), sans-serif;
      font-weight: 600;
      font-size: var(--step-1);
    }

    .demo-accounts .message.notice,
    .demo-accounts .error {
      margin: 0;
    }

    .demo-accounts ul {
      display: grid;
      gap: 0.75rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }

    .demo-accounts button {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      align-items: center;
      gap: 0.25rem 1rem;
      width: 100%;
      min-height: 44px;
      padding: 1rem 1.1rem;
      border: 1px solid var(--clr-border);
      border-radius: var(--border-radius-default);
      background-color: var(--clr-card-gray);
      color: var(--clr-text-light);
      font: inherit;
      text-align: left;
      cursor: pointer;
    }

    .demo-accounts button:hover:not(:disabled),
    .demo-accounts button:focus-visible {
      border-color: var(--clr-accent);
    }

    .demo-accounts button:focus-visible {
      outline: 2px solid var(--clr-accent);
      outline-offset: 2px;
    }

    .demo-accounts button:disabled {
      cursor: progress;
      opacity: 0.6;
    }

    .demo-accounts strong {
      font-family: var(--font-title), sans-serif;
      font-weight: 600;
      font-size: var(--step-0);
    }

    .demo-role-description {
      grid-column: 1;
      color: var(--clr-text-muted);
      font-size: var(--step--1);
    }

    .demo-go {
      grid-row: 1 / 3;
      grid-column: 2;
      color: var(--clr-accent);
      font-family: var(--font-title), sans-serif;
      font-weight: 600;
      white-space: nowrap;
    }

    @media (max-width: 56.25rem) {
      :host {
        padding: 1.5rem 1rem;
      }

      .login-card {
        max-width: none;
      }

      .demo {
        grid-template-columns: minmax(0, 1fr);
      }

      .demo-welcome,
      .demo-accounts {
        padding: 2rem 1.25rem;
      }

      .login-form button-bks {
        justify-self: stretch;
      }
    }
  `,
];
