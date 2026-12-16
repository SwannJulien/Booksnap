import { css } from 'lit';
import { sharedStyles } from '../../../shared-styles.js';

export const deleteAccountModalBksStyles = [
  sharedStyles,
  css`
    :host {
      display: block;
    }

    .content {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
      min-width: 24rem;
      text-align: center;
    }

    h2 {
      margin: 0 0 0.75rem;
    }

    p {
      margin: 0;
    }

    .form-error {
      padding: 0.75rem;
      color: var(--clr-warning);
      font-size: var(--step--1);
      background-color: rgba(239, 68, 68, 0.15);
      font-weight: 700;
      border-radius: var(--border-radius-default);
    }

    .button-container {
      display: flex;
      gap: 1rem;
      justify-content: center;
      margin-top: 1rem;
    }

    button-bks {
      margin-top: 0;
    }
  `,
];
