import { css } from 'lit';

export const errorMessageBksStyles = css`
  :host {
    display: block;
  }

  .message {
    display: flex;
    align-items: center;
    gap: 1em;
    box-sizing: border-box;
    margin: 0;
    padding: 0.75em 1em;
    border: 1px solid var(--clr-warning);
    border-radius: var(--border-radius-default);
    background-color: var(--clr-warning-badge);
    color: var(--clr-warning);
    font-size: var(--step--1);
  }

  .text {
    flex: 1;
  }

  .dismiss {
    flex-shrink: 0;
    border: none;
    background: none;
    color: inherit;
    font-size: var(--step-1);
    line-height: 1;
    cursor: pointer;
  }
`;
