import { css } from 'lit';
import { sharedStyles } from '../../shared-styles.js';

export const homeView = [
  sharedStyles,
  css`
    h1 {
      font-size: var(--step-3);
    }

    .library-filter {
      display: flex;
      align-items: center;
      gap: 1rem;
      margin: 1.5rem 0;
      padding: 1.2rem;
      border-radius: var(--border-radius-default);
      background-color: var(--clr-card-gray);
    }

    .overdue-loans {
      margin-top: 1.5rem;
    }

    .statistics {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 1.5rem;
    }

    .period-filter {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem;
      margin: 1.5rem 0 1rem;
    }

    .period-filter h2 {
      margin: 0;
      font-family: var(--font-title);
      font-size: var(--step-1);
    }

    .period-options {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem;
      padding: 0.25rem;
      border-radius: var(--border-radius-default);
      background-color: var(--clr-nav-dark);
    }

    .period-options button {
      min-height: 2.5rem;
      padding: 0.6rem 1rem;
      border: none;
      border-radius: 6px;
      background-color: transparent;
      color: var(--clr-text-light);
      font-size: var(--step--1);
      font-weight: 600;
      cursor: pointer;
    }

    .period-options button:hover {
      color: var(--clr-accent);
    }

    .period-options button[aria-pressed='true'] {
      background-color: var(--clr-accent);
      color: var(--clr-nav-dark);
    }

    select {
      width: min(16rem, 100%);
      background-color: var(--clr-main-dark);
      color: var(--clr-text-light);
    }

    @media (max-width: 56.25rem) {
      .library-filter {
        flex-direction: column;
        align-items: stretch;
        gap: 0.4rem;
        padding: 0.9rem 1rem;
      }

      select {
        width: 100%;
        padding: 1rem 36px 1rem 1rem;
        background-color: var(--clr-nav-dark);
      }

      .period-options {
        display: grid;
        grid-template-columns: repeat(2, minmax(0, 1fr));
        width: 100%;
      }

      .period-options button {
        min-height: 2.75rem;
      }

      .statistics {
        grid-template-columns: minmax(0, 1fr);
      }
    }
  `,
];
