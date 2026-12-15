import { css } from 'lit';

export const overdueLoansBksStyles = css`
  :host {
    display: block;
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

  table {
    width: 100%;
    border-collapse: collapse;
  }

  th,
  td {
    padding: 0.5rem;
    text-align: left;
    vertical-align: top;
  }

  th {
    color: var(--clr-text-muted);
    font-size: var(--step--1);
    font-weight: normal;
  }

  tbody tr + tr {
    border-top: 1px solid var(--clr-border);
  }

  .borrower-name,
  .borrower-details {
    display: block;
  }

  .borrower-details {
    color: var(--clr-text-muted);
    font-size: var(--step--1);
  }

  a {
    display: inline-block;
    margin-top: 1rem;
  }
`;
