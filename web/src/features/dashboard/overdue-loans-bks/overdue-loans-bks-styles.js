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
    font-family: var(--font-title);
    font-size: var(--step-1);
  }

  /* The unit is drawn, not written: the cell's text stays the bare number of days */
  .late-pill {
    display: inline-block;
    min-width: 5.5rem;
    box-sizing: border-box;
    padding: 0.15rem 0.6rem;
    border-radius: 999px;
    text-align: center;
    background: rgba(255, 76, 76, 0.15);
    color: var(--clr-warning-text);
    font-size: var(--step--1);
    font-weight: 700;
  }

  .late-pill::after {
    content: ' ' attr(data-unit);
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
    color: var(--clr-text-soft);
    font-size: var(--step--1);
    font-weight: 600;
  }

  tbody tr + tr {
    border-top: 1px solid var(--clr-border);
  }

  .borrower-name,
  .borrower-details {
    display: block;
  }

  .borrower-name {
    font-weight: 600;
  }

  .borrower-details {
    color: var(--clr-text-soft);
    font-size: var(--step--1);
  }

  a {
    display: inline-block;
    margin-top: 1rem;
    font-weight: 600;
  }

  @media (max-width: 56.25rem) {
    section {
      padding: 0.9rem 1rem;
    }

    thead {
      display: none;
    }

    tbody tr {
      display: grid;
      grid-template-columns: 1fr auto;
      grid-template-areas:
        'student late'
        'book book'
        'copy due';
      gap: 0.3rem 0.5rem;
      padding: 0.75rem 0;
    }

    td {
      padding: 0;
    }

    .student {
      grid-area: student;
    }

    .late {
      grid-area: late;
    }

    .late-pill {
      min-width: 7.5rem;
    }

    .late-pill::after {
      content: ' ' attr(data-unit) ' late';
    }

    .book {
      grid-area: book;
    }

    .copy,
    .due {
      color: var(--clr-text-soft);
      font-size: var(--step--1);
    }

    .copy {
      grid-area: copy;
    }

    .due {
      grid-area: due;
      text-align: right;
    }

    .due::before {
      content: 'Due ';
    }

    a {
      display: flex;
      align-items: center;
      min-height: 2.75rem;
      margin-top: 0.25rem;
    }
  }
`;
