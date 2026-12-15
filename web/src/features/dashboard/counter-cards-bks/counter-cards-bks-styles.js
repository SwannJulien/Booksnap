import { css } from 'lit';

export const counterCardsBksStyles = css`
  :host {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(11rem, 1fr));
    gap: 1rem;
  }

  .counter-card {
    padding: 1.2rem 1.5rem;
    border-radius: var(--border-radius-default);
    background: var(--clr-card-gray);
  }

  h2 {
    margin: 0;
    color: var(--clr-text-muted);
    font-family: var(--font-title);
    font-size: var(--step--1);
    letter-spacing: 1px;
    text-transform: uppercase;
  }

  .counter-value {
    margin: 0.5rem 0 0;
    font-size: var(--step-4);
    font-weight: bold;
  }

  .counter-value.is-alert {
    color: var(--clr-warning);
  }

  .counter-subtitle {
    margin: 0.25rem 0 0;
    color: var(--clr-text-muted);
    font-size: var(--step--1);
  }
`;
