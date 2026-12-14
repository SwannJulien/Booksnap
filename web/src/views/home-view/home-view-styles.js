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

    select {
      background-color: var(--clr-main-dark);
      color: var(--clr-text-light);
    }
  `,
];
