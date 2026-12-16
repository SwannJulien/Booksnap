import { css } from 'lit';

export const lookupFailureModalBksStyles = css`
  .lookup-failure-content {
    text-align: center;
  }

  .lookup-failure-content h2,
  .lookup-failure-content p {
    margin-top: 0;
  }

  .warning-icon {
    display: flex;
    justify-content: center;
    margin-bottom: 1rem;
  }

  .warning-icon svg {
    width: 48px;
    height: 48px;
    fill: var(--clr-warning);
    background-color: rgba(239, 68, 68, 0.15);
    border-radius: 50%;
    padding: 0.5rem;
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
