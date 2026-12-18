import { css } from 'lit';

export const historyModalBksStyles = css`
  .history-content {
    min-width: min(70vw, 56rem);
    max-height: 70vh;
    overflow-y: auto;
  }

  h2 {
    margin: 0 0 1rem;
  }

  table {
    width: 100%;
    border-collapse: collapse;
  }

  th {
    text-align: left;
    color: var(--clr-text-muted);
    text-transform: uppercase;
    font-size: var(--step--1);
    letter-spacing: 1px;
  }

  th,
  td {
    padding: 0.6rem 0.8rem;
    border-bottom: 1px solid rgba(255, 255, 255, 0.15);
  }

  button-bks {
    display: block;
    text-align: center;
  }

  @media (max-width: 56.25rem) {
    h2 {
      font-size: var(--step-1);
      overflow-wrap: anywhere;
    }

    thead {
      display: none;
    }

    tbody tr {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem 0.75rem;
      padding: 0.75rem 0;
      border-bottom: 1px solid rgba(255, 255, 255, 0.15);
    }

    td {
      padding: 0;
      border: none;
      overflow-wrap: anywhere;
      color: var(--clr-text-muted);
      font-size: var(--step--1);
    }

    td:nth-child(2) {
      order: -1;
      flex-basis: 100%;
      color: var(--clr-text-light);
      font-size: var(--step-0);
    }

    td:empty {
      display: none;
    }
  }
`;
