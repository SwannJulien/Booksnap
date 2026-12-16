import { css } from 'lit';
import { sharedStyles } from '../../../shared-styles.js';

export const deactivateModalBksStyles = [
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

    ul {
      margin: 0;
      padding: 0;
      list-style: none;
      text-align: left;
    }

    li {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem 0.75rem;
      padding: 0.5rem 0;
      border-bottom: 1px solid var(--clr-border, rgba(255, 255, 255, 0.1));
    }

    .loan-title {
      flex: 1 1 100%;
      font-weight: 600;
    }

    .loan-detail {
      color: var(--clr-text-muted);
    }

    .late {
      color: var(--clr-warning);
      font-weight: 600;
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
