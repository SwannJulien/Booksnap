import { css } from 'lit';
import { sharedStyles } from './shared-styles.js';

export const booksnapApp = [
  sharedStyles,
  css`
    :host {
      min-height: 100vh;
      color: var(--clr-text-light);
      display: grid;
      grid-template-columns: auto 1fr;
      padding-right: 2em;
      gap: 2em;
    }

    /* While /auth/me is being read at startup. The <nav> and <main> stay in the document
       and are only hidden: the router needs its outlet to exist, and the nav entries are
       queried on every navigation. */
    :host([session-loading]) {
      grid-template-columns: 1fr;
      padding-right: 0;
    }

    :host([session-loading]) nav,
    :host([session-loading]) main {
      display: none;
    }

    .session-loading {
      display: flex;
      align-items: center;
      justify-content: center;
      min-height: 100vh;
    }

    /* The sign-in screen, which is shown without the navigation: there is nothing to
       navigate to until the visitor is signed in, and offering the menu to someone who is
       not would only produce a row of 401s. The <nav> is kept in the document and hidden
       here rather than dropped from the template — see booksnap-app.js. */
    :host([hide-navigation]) {
      grid-template-columns: 1fr;
      padding-right: 0;
    }

    :host([hide-navigation]) nav {
      display: none;
    }

    /* Below 75rem the nav becomes a fixed bottom bar and <main> reserves 60px for it.
       With no bar there, that reservation only pushes the sign-in card off centre. */
    :host([hide-navigation]) main {
      padding-bottom: 0;
    }

    /* A grid item's min-width defaults to its content's: without this, one wide table
       widens <main> past the viewport instead of scrolling inside its own container. */
    main {
      min-width: 0;
      padding-top: 20px;
      min-height: 100vh;
    }

    /* A refusal the server sent about the action the user just took, shown over the page
       they stay on. Above the mobile navigation's z-index, or it would be covered by the
       bar it floats over on a tablet. */
    .access-denied {
      position: fixed;
      top: 1rem;
      left: 50%;
      transform: translateX(-50%);
      z-index: 200;
      box-sizing: border-box;
      width: max-content;
      max-width: min(90vw, 30rem);
    }

    nav {
      box-sizing: border-box;
      height: 100%;
      padding-top: 20px;
      width: clamp(12rem, 25vw, 16rem);
      border-right: 1px solid #000000;
      background-color: var(--clr-nav-dark);

      position: sticky;
      top: 0;
      align-self: start;
      transition: 300ms ease-in-out;
      overflow-x: hidden;
      overflow-y: hidden;
      text-wrap: nowrap;
    }

    nav.close {
      width: 60px;
      padding: 2px;

      a {
        padding: 0.5em;
      }
      li.active a {
        border-inline-start: 2px solid var(--clr-accent);
      }
      .logo {
        display: none;
      }
      ul.primary {
        margin: 1rem 0 0;
      }
      .toggle-btn {
        padding-right: 0.9rem;
      }
      /* Same as the entry labels next to it: the name goes with the collapsed sidebar,
         the way out stays. */
      .who {
        display: none;
      }
      li.session {
        justify-content: center;
        padding: 0.5em;
      }
    }

    nav ul {
      list-style: none;
      padding: 0;
      display: flex;
      flex-direction: column;
      margin: 0 1rem;
    }

    nav ul.primary > li:first-child {
      display: flex;
      justify-content: flex-end;
      align-items: center;
      margin-bottom: 16px;
    }

    nav ul li.divider {
      margin-top: 2rem;
      margin-bottom: 1rem;
      padding: 0 1rem;
      height: 1px;
      background-color: var(--clr-border, #4a5568);
    }

    nav ul li a {
      border-inline-start: 4px solid transparent;
    }

    /* Who is signed in, and the way out. One entry rather than two, because on the
       collapsed sidebar and on the mobile bar only the button survives and a second row
       would leave an empty one behind it. */
    nav ul li.session {
      display: flex;
      align-items: center;
      gap: 0.5em;
      padding: 0.85em;
      color: var(--clr-text-muted);
      font-size: var(--step--1);
    }

    .who {
      min-width: 0;
      display: flex;
    }

    .user-name {
      overflow: hidden;
      text-overflow: ellipsis;
    }

    /* Phone only: the account menu's toggle and the parts of the session entry it shows. */
    nav li.me,
    .account-backdrop,
    .who .avatar,
    .user-email,
    .sign-out-label {
      display: none;
    }

    .avatar {
      border-radius: 50%;
      background-color: var(--clr-accent);
      color: var(--clr-nav-dark);
      font-weight: 700;
      display: flex;
      align-items: center;
      justify-content: center;
    }

    .sign-out {
      margin-left: auto;
      display: flex;
      align-items: center;
      padding: 0;
      border: none;
      background: none;
      cursor: pointer;
    }

    .sign-out svg {
      width: 24px;
      height: 24px;
    }

    .sign-out:hover svg {
      fill: var(--clr-warning);
    }

    nav ul li.active a {
      border-inline-start: 4px solid var(--clr-accent);
      color: var(--clr-text-light);
      background-color: var(--clr-card-gray);
      border-radius: 0 var(--border-radius-default) var(--border-radius-default)
        0;

      svg {
        fill: var(--clr-text-light);
      }
    }

    nav svg {
      width: 30px;
      height: 30px;
      flex-shrink: 0;
      fill: var(--clr-text-muted);
    }

    nav a {
      padding: 0.85em;
      text-decoration: none;
      color: var(--clr-text-muted);
      display: flex;
      align-items: center;
      gap: 1em;
    }

    .logo {
      font-family: var(--font-title), sans-serif;
      font-weight: 600;
      font-size: var(--step-2);
      padding-left: 0.425em;
      padding-bottom: 0.3em;
      color: var(--clr-accent);
    }

    nav a:hover {
      color: var(--clr-text-light);

      svg {
        fill: var(--clr-text-light);
      }
    }

    .toggle-btn {
      margin-left: auto;
      padding-right: 1em;
      border: none;
      background: none;
      cursor: pointer;
      display: flex;
      align-items: center;
    }

    .toggle-btn svg {
      width: 30px;
      height: 30px;
    }

    .toggle-btn svg:hover {
      fill: var(--clr-text-light);
    }

    @media (max-width: 75rem) {
      :host {
        grid-template-columns: 1fr;
        padding-right: 0;
      }
      main {
        padding: 2em 1em 60px 1em;
      }

      nav {
        height: 60px;
        width: 100%;
        border-right: none;
        border-top: 1px solid #000000;
        padding: 0;
        position: fixed;
        top: unset;
        bottom: 0;
        display: flex;
        justify-content: center;
        z-index: 100;
      }

      /* Cells shrink below 60px rather than overflow: nav clips its content, so on a
         phone the last entry (the account menu) would be out of reach. */
      nav ul.primary {
        width: 100%;
        margin: 0;
        padding: 0;
        display: grid;
        grid-auto-columns: minmax(0, 60px);
        grid-auto-flow: column;
        justify-content: center;
        align-items: center;
        overflow-y: hidden;

        > li {
          height: 100%;
        }

        > li:first-child {
          display: none;
        }

        /* Hidden from sight only: they are the icons' accessible names. */
        a span {
          position: absolute;
          width: 1px;
          height: 1px;
          overflow: hidden;
          clip-path: inset(50%);
          white-space: nowrap;
        }

        a,
        .account-toggle {
          box-sizing: border-box;
          width: 100%;
          height: 60px;
          padding: 0;
          border-radius: 0;
          justify-content: center;
          border-bottom: 4px solid transparent;
          transition: border-bottom 0.5s ease;
        }

        li.active a,
        li.active .account-toggle {
          border-left: none;
          border-bottom: 4px solid var(--clr-accent);
          border-radius: var(--border-radius-default)
            var(--border-radius-default) 0 0;
          background-color: var(--clr-card-gray);
        }
      }

      nav ul.primary svg {
        width: min(30px, 70%);
      }

      nav li.me {
        display: flex;
      }

      .account-toggle {
        display: flex;
        align-items: center;
        border: none;
        background: none;
        cursor: pointer;
      }

      .account-toggle .avatar {
        width: 30px;
        height: 30px;
        font-size: 0.75rem;
      }

      nav[account-open] .account-toggle .avatar {
        box-shadow: 0 0 0 2px var(--clr-text-light);
      }

      /* Over the bar too, as the sheet covers it: a tap anywhere outside closes the menu. */
      nav[account-open] .account-backdrop {
        display: block;
        position: fixed;
        inset: 0;
        z-index: 1;
        background-color: rgb(0 0 0 / 55%);
        border: none;
        padding: 0;
        cursor: default;
      }

      nav ul.secondary {
        display: none;
      }

      nav[account-open] ul.secondary {
        display: flex;
        position: fixed;
        left: 0;
        right: 0;
        bottom: 0;
        z-index: 2;
        max-height: 85vh;
        overflow-y: auto;
        margin: 0;
        padding: 1rem 1rem calc(1.5rem + env(safe-area-inset-bottom));
        gap: 0.25rem;
        background-color: var(--clr-nav-dark);
        border-top: 1px solid var(--clr-border);
        border-radius: 18px 18px 0 0;
        text-wrap: wrap;

        a {
          height: 52px;
          box-sizing: border-box;
          padding: 0 0.75rem;
          gap: 1rem;
          border: none;
          border-radius: 10px;
          color: var(--clr-text-light);
        }

        svg {
          width: 24px;
          height: 24px;
          fill: currentColor;
        }

        li.active a {
          border: none;
          border-radius: 10px;
          color: var(--clr-accent);
          background-color: var(--clr-accent-badge);
        }

        li.divider {
          margin: 0.5rem 0;
          padding: 0;
        }

        /* A student's list starts with a divider, right under the header's own line. */
        li.divider:first-child {
          display: none;
        }

        /* The name goes to the top of the sheet and the way out to the bottom. */
        li.session {
          display: contents;
        }
      }

      nav[account-open] .who {
        order: -1;
        display: grid;
        grid-template-columns: 44px minmax(0, 1fr);
        column-gap: 0.75rem;
        align-items: center;
        padding: 0 0.5rem 1rem;
        margin-bottom: 0.25rem;
        border-bottom: 1px solid var(--clr-card-gray);

        .avatar {
          display: flex;
          grid-row: span 2;
          width: 44px;
          height: 44px;
        }

        .user-name {
          color: var(--clr-text-light);
          font-weight: 600;
          font-size: var(--step-0);
        }

        .user-email {
          display: block;
          overflow: hidden;
          text-overflow: ellipsis;
        }
      }

      nav[account-open] .sign-out {
        margin-left: 0;
        height: 52px;
        padding: 0 0.75rem;
        gap: 1rem;
        border-radius: 10px;
        color: var(--clr-warning-text);
        font: inherit;
        font-size: var(--step-0);

        svg {
          fill: currentColor;
        }

        .sign-out-label {
          display: inline;
        }
      }
    }

    @media print {
      nav {
        display: none !important;
      }
    }
  `,
];
