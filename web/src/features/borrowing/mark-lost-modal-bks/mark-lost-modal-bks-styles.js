import { css } from 'lit';

export const markLostModalBksStyles = css`
  .mark-lost-modal-content {
    display: flex;
    flex-direction: column;
    min-width: min(24rem, 100%);
    text-align: center;
  }

  .mark-lost-modal-content h2 {
    margin-top: 0;
    font-size: 1.25rem;
  }

  .mark-lost-hint {
    margin: 0;
    color: var(--clr-text-muted);
  }

  .cancel-notice {
    margin-top: 1rem;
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
