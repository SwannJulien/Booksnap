import { css } from 'lit';

export const paginationBksStyles = css`
  :host {
    display: flex;
    flex-wrap: wrap;
    gap: 0.75rem 1rem;
    justify-content: space-between;
    align-items: center;
    margin: 1.5rem 0 2rem;
    padding-top: 1.5rem;
    border-top: 1px solid var(--clr-border);
  }

  .buttons {
    display: flex;
    gap: 0.5rem;
  }

  button-bks {
    margin-top: 0;
  }

  @media (max-width: 56.25rem) {
    :host {
      font-size: var(--step--1);
    }
  }
`;
