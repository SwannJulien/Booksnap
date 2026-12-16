import { css } from 'lit';

export const newCopyModalBksStyles = css`
  .new-copy-modal-content {
    text-align: center;
  }

  .new-copy-modal-content h2,
  .new-copy-modal-content p {
    margin-top: 0;
  }

  .new-copy-form-group {
    display: flex;
    flex-direction: column;
    gap: 0.5rem;
    margin-bottom: 1.5rem;
    text-align: left;
  }

  .new-copy-form-group label {
    color: var(--clr-text-light);
    font-weight: 500;
    margin-bottom: 0.5rem;
  }

  .new-copy-form-group input,
  .new-copy-form-group select {
    padding: 0.75rem;
    border: 1px solid var(--clr-border);
    border-radius: var(--border-radius-default);
    font-size: 1rem;
    background-color: var(--clr-main-dark);
    color: var(--clr-text-light);
  }

  .new-copy-form-group select {
    padding-right: 36px;
  }

  .new-copy-form-group input:focus,
  .new-copy-form-group select:focus {
    outline: none;
    border-color: var(--clr-accent);
  }

  .new-copy-error {
    color: var(--clr-warning);
    background-color: rgba(239, 68, 68, 0.15);
    font-weight: 700;
    padding: 0.75rem;
    border-radius: var(--border-radius-default);
    margin-bottom: 1rem;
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
