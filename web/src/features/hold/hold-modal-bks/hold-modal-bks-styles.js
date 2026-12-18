import { css } from 'lit';

export const holdModalBksStyles = css`
  .hold-modal-content {
    display: flex;
    flex-direction: column;
    min-width: min(24rem, 100%);
    text-align: center;
  }

  .hold-modal-content h2 {
    margin-top: 0;
    font-size: 1.25rem;
  }

  .book-title-highlight {
    color: var(--clr-accent);
    font-weight: 600;
  }

  .hold-hint {
    margin: 0 0 1rem;
    color: var(--clr-text-muted);
  }

  table {
    width: 100%;
    margin-top: 1rem;
    border-collapse: collapse;
    text-align: left;
  }

  th,
  td {
    padding: 0.75rem 1rem;
    border-bottom: 1px solid var(--clr-border);
  }

  th {
    color: var(--clr-text-muted);
    font-weight: 600;
  }

  tbody tr {
    cursor: pointer;
  }

  tbody tr:hover,
  tbody tr:focus {
    background-color: var(--clr-accent);
    color: var(--clr-main-dark);
  }

  @media (max-width: 56.25rem) {
    thead {
      display: none;
    }

    tbody tr {
      display: flex;
      flex-wrap: wrap;
      column-gap: 0.3em;
      padding: 0.75rem 1rem;
      border-bottom: 1px solid var(--clr-border);
    }

    td {
      padding: 0;
      border: none;
      font-weight: 600;
    }

    td:last-child {
      flex-basis: 100%;
      overflow-wrap: anywhere;
      font-weight: 400;
      font-size: var(--step--1);
    }
  }

  .no-results {
    margin-top: 1rem;
    color: var(--clr-text-muted);
  }

  .error {
    margin: 1em 0;
  }

  .hold-detail {
    margin: 0;
    color: var(--clr-text-muted);
  }

  .button-container {
    display: flex;
    gap: 1rem;
    justify-content: center;
    margin-top: 2rem;
  }

  button-bks {
    margin-top: 0;
  }
`;
