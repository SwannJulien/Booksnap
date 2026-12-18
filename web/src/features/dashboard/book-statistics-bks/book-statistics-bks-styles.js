import { css } from 'lit';
import { sectionTitleStyles } from '../section-title-styles.js';

export const bookStatisticsBksStyles = [
  css`
    :host {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(18rem, 100%), 1fr));
      gap: 1.5rem;
    }

    section {
      padding: 1.2rem 1.5rem;
      border-radius: var(--border-radius-default);
      background: var(--clr-card-gray);
    }

    p {
      margin: 0;
    }

    .not-borrowed {
      margin-bottom: 1rem;
      color: #fbbf24;
    }

    ol {
      display: flex;
      flex-direction: column;
      gap: 0.9rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }

    li {
      display: grid;
      grid-template-columns: 1.75rem 1fr 3rem;
      align-items: center;
      gap: 0.5rem;
    }

    .rank {
      color: var(--clr-text-soft);
      font-family: var(--font-title);
      font-weight: 700;
    }

    .book {
      min-width: 0;
    }

    .book-title {
      display: block;
      font-weight: 600;
    }

    .last-borrowed {
      display: block;
      color: var(--clr-text-soft);
      font-size: var(--step--1);
    }

    .bar {
      height: 6px;
      margin-top: 0.4rem;
      border-radius: 3px;
      background: var(--clr-main-dark);
    }

    .bar-fill {
      height: 100%;
      border-radius: 3px;
      background: var(--clr-accent);
    }

    .loan-count {
      font-weight: 700;
      text-align: right;
    }
  `,
  sectionTitleStyles,
];
