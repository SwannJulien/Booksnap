import { css } from 'lit';
import { arrowDownIcon, searchIcon } from './icon-urls.js';

export const sharedStyles = css`
  h1,
  h2,
  h3,
  h4,
  h5,
  h6 {
    margin: 0;
    padding: 0;
  }

  .card {
    padding: 1.5em 1.5em;
    margin: 2rem 0;
    border-radius: var(--border-radius-default);
    background: var(--clr-card-gray);
  }

  .card-title {
    margin-bottom: 1.5rem;
  }

  label {
    text-align: left;
    padding-right: 1em;
    font-size: var(--step-0);
  }

  input,
  select {
    padding: 0.6em;
    border: 1px solid var(--clr-border);
    border-radius: var(--border-radius-default);
    font-size: var(--step-0);

    @media (max-width: 56.25rem) {
      font-size: var(--step--1);
      border-radius: var(--border-radius-mobile);
    }
  }

  select {
    appearance: none;
    -webkit-appearance: none;
    -moz-appearance: none;
    background-image: ${arrowDownIcon};
    background-repeat: no-repeat;
    background-position: right 6px center;
    background-size: 26px;
    padding-right: 36px;
    cursor: pointer;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  input:user-invalid,
  select:user-invalid {
    border: solid 2px red;
  }

  input:focus {
    outline: none;
  }
`;

export const searchInputStyles = css`
  input[type='search'] {
    box-sizing: border-box;
    padding: 0.6em 0.6em 0.6em 40px;
    border: 1px solid var(--clr-border);
    border-radius: var(--border-radius-default);
    font-size: var(--step-0);
    color: var(--clr-text-light);
    background-color: var(--clr-main-dark);
    background-image: ${searchIcon};
    background-repeat: no-repeat;
    background-position: left 10px center;
    background-size: 26px;
    outline: none;

    @media (max-width: 56.25rem) {
      padding: 1rem 0 1rem 40px;
      font-size: var(--step--1);
      border-radius: var(--border-radius-mobile);
      background-color: var(--clr-nav-dark);
    }
  }
`;
