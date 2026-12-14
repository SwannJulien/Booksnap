import { css } from 'lit';

export const readerStatisticsBksStyles = css`
  :host {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(24rem, 1fr));
    gap: 1.5rem;
  }

  section {
    padding: 1.2rem 1.5rem;
    border-radius: var(--border-radius-default);
    background: var(--clr-card-gray);
  }

  h2 {
    margin: 0 0 1rem;
    color: var(--clr-text-muted);
    font-family: var(--font-title);
    font-size: var(--step--1);
    letter-spacing: 1px;
    text-transform: uppercase;
  }

  p {
    margin: 0;
  }

  ol {
    display: flex;
    flex-direction: column;
    gap: 0.9rem;
    margin: 0;
    padding: 0;
    list-style: none;
  }

  li {
    display: grid;
    grid-template-columns: 1.75rem 1fr 3rem;
    align-items: center;
    gap: 0.5rem;
  }

  .rank {
    color: var(--clr-text-muted);
    font-family: var(--font-title);
    font-weight: 700;
  }

  .reader {
    min-width: 0;
  }

  .reader-name {
    display: block;
    font-weight: 600;
  }

  .reader-details {
    display: block;
    color: var(--clr-text-muted);
    font-size: var(--step--1);
  }

  .bar {
    height: 6px;
    margin-top: 0.4rem;
    border-radius: 3px;
    background: var(--clr-main-dark);
  }

  .bar-fill {
    height: 100%;
    border-radius: 3px;
    background: var(--clr-accent);
  }

  .loan-count {
    font-weight: 700;
    text-align: right;
  }

  table {
    width: 100%;
    border-collapse: collapse;
  }

  th,
  td {
    padding: 0.5rem;
    text-align: left;
    white-space: nowrap;
  }

  th {
    color: var(--clr-text-muted);
    font-size: var(--step--1);
    font-weight: normal;
  }

  th:not(:first-child),
  td:not(:first-child) {
    text-align: right;
  }

  tbody tr + tr {
    border-top: 1px solid var(--clr-border);
  }
`;
