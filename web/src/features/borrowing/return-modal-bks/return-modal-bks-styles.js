import { css } from 'lit';

export const returnModalBksStyles = css`
  .return-modal-content {
    display: flex;
    flex-direction: column;
    min-width: min(24rem, 100%);
    text-align: center;
  }

  .return-modal-content h2 {
    margin-top: 0;
    font-size: 1.25rem;
  }

  .book-title-highlight {
    color: var(--clr-accent);
    font-weight: 600;
  }

  .return-hint {
    margin: 0;
    color: var(--clr-text-muted);
  }

  .error {
    margin: 1em 0;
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
