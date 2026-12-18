import { css } from 'lit';

export const deletedCopyTableBksStyles = css`
  :host {
    display: block;
    overflow-x: auto;
  }

  table {
    width: 100%;
    border-collapse: separate;
    border-spacing: 0;
  }

  @media (min-width: 56.3125rem) {
    table {
      overflow: hidden;
      border-radius: var(--border-radius-default);
    }

    tbody tr:last-child td {
      border-bottom: none;
    }
  }

  thead {
    background-color: #2d3748;
    text-align: left;
    color: var(--clr-text-muted);
    font-family: var(--font-title);
    font-size: var(--step--1);
    letter-spacing: 1px;
    text-transform: uppercase;
  }

  thead th:first-child {
    border-radius: var(--border-radius-default) 0 0 0;
  }

  thead th:last-child {
    border-radius: 0 var(--border-radius-default) 0 0;
  }

  tbody {
    background-color: var(--clr-card-gray);
  }

  th,
  td {
    padding: 1.2rem;
  }

  tbody td {
    border-bottom: 1px solid rgba(255, 255, 255, 0.15);
  }

  button-bks {
    margin-top: 0;
  }

  @media (max-width: 56.25rem) {
    thead {
      display: none;
    }

    tbody {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
      background: none;
    }

    tbody tr {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      gap: 0.35rem 1rem;
      padding: 1rem;
      background-color: var(--clr-card-gray);
      border-radius: var(--border-radius-default);
    }

    tbody td {
      grid-column: 1 / -1;
      padding: 0;
      border: none;
      overflow-wrap: anywhere;
      font-size: var(--step--1);
    }

    td.title {
      grid-row: 1;
      grid-column: 1;
      align-self: center;
      font-size: var(--step-0);
      font-weight: 600;
    }

    td.history {
      grid-row: 1;
      grid-column: 2;
    }

    td[data-label]::before {
      content: attr(data-label);
      margin-right: 0.5em;
      color: var(--clr-text-muted);
      font-size: var(--step--2);
      letter-spacing: 0.5px;
      text-transform: uppercase;
    }
  }
`;
