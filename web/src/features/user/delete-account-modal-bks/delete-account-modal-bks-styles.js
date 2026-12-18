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
      min-width: min(24rem, 100%);
      text-align: center;
    }

    h2 {
      margin: 0 0 0.75rem;
    }

    p {
      margin: 0;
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
