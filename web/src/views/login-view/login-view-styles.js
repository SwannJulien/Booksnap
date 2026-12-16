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

    .message.error {
      background-color: var(--clr-warning-badge);
      color: var(--clr-warning);
    }

    /* Not the error colours: an expired session is a fact to state, not a mistake to
       flag, and using the same red would make the screen look like the sign-in already
       failed before anything was typed. */
    .message.notice {
      margin: 0 0 1.25rem;
      background-color: var(--clr-accent-badge);
      color: var(--clr-accent);
    }

    .cards {
      display: flex;
      align-items: flex-start;
      justify-content: center;
      gap: 1.5rem;
      width: 100%;
    }

    .demo-card {
      order: 1;
      box-sizing: border-box;
      width: 100%;
      max-width: 20rem;
      margin: 0;
    }

    .demo-card .card-title {
      font-family: var(--font-title), sans-serif;
      font-weight: 600;
      font-size: var(--step-1);
      margin-bottom: 0.5rem;
    }

    .demo-card ul {
      display: grid;
      gap: 1.75rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }

    .demo-card li {
      display: grid;
      gap: 0.5rem;
      justify-items: start;
    }

    .demo-role {
      font-weight: 600;
    }

    /* button-bks carries a top margin of its own, meant for forms; the grid gap spaces
       the role and its button here. */
    .demo-card button-bks {
      margin-top: 0;
    }

    @media (max-width: 56.25rem) {
      :host {
        padding: 1.5rem 1rem;
      }

      .cards {
        flex-direction: column;
        align-items: stretch;
      }

      .demo-card {
        order: 0;
      }

      .login-card,
      .demo-card {
        max-width: none;
      }

      .demo-card button-bks {
        justify-self: stretch;
      }

      .login-form button-bks {
        justify-self: stretch;
      }
    }
  `,
];
