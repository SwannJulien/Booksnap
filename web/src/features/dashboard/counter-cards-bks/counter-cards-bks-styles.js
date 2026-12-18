import { css } from 'lit';

export const counterCardsBksStyles = css`
  :host {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(11rem, 1fr));
    gap: 1rem;
  }

  .counter-card {
    --tone: var(--clr-text-light);
    --tone-title: var(--clr-text-soft);
    --tone-border: var(--clr-border);

    position: relative;
    padding: 1.2rem 2.5rem 1.2rem 1.5rem;
    border: 1px solid var(--tone-border);
    border-radius: var(--border-radius-default);
    background: var(--clr-card-gray);
    transition:
      transform 0.15s,
      background-color 0.15s;
  }

  .counter-card:hover {
    background-color: #3d4757;
    transform: translateY(-2px);
  }

  .counter-card:focus-within {
    outline: 2px solid var(--tone);
    outline-offset: 2px;
  }

  .tone-loan {
    --tone: var(--clr-accent);
    --tone-title: #6ee7b7;
    --tone-border: rgba(52, 211, 153, 0.5);
  }

  .tone-overdue {
    --tone: var(--clr-warning);
    --tone-title: var(--clr-warning-text);
  }

  .tone-overdue.is-alert {
    --tone-border: var(--clr-warning);
    background-image: linear-gradient(
      rgba(255, 76, 76, 0.09),
      rgba(255, 76, 76, 0.09)
    );
  }

  .tone-queue {
    --tone: var(--clr-info);
    --tone-title: #9cc7fb;
    --tone-border: rgba(125, 179, 250, 0.5);
  }

  .tone-ready {
    --tone: var(--clr-ready);
    --tone-title: #fbbf24;
    --tone-border: rgba(245, 158, 11, 0.55);
  }

  h2 {
    margin: 0;
    font-family: var(--font-title);
    font-size: var(--step--1);
    letter-spacing: 1px;
    text-transform: uppercase;
  }

  /* The link covers the whole card, so the card is clickable while staying a named region */
  a {
    color: var(--tone-title);
    text-decoration: none;
    outline: none;
  }

  a::after {
    content: '';
    position: absolute;
    inset: 0;
    border-radius: inherit;
  }

  .arrow {
    position: absolute;
    top: 1.2rem;
    right: 1rem;
    width: 1.1rem;
    height: 1.1rem;
    color: var(--tone);
    opacity: 0.4;
    transition: opacity 0.15s;
  }

  .counter-card:hover .arrow,
  .counter-card:focus-within .arrow {
    opacity: 1;
  }

  .counter-value {
    margin: 0.5rem 0 0;
    font-size: var(--step-4);
    font-weight: bold;
  }

  .tone-loan .counter-value,
  .tone-queue .counter-value,
  .tone-ready .counter-value,
  .counter-value.is-alert {
    color: var(--tone);
  }

  .counter-subtitle {
    margin: 0.25rem 0 0;
    color: var(--clr-text-soft);
    font-size: var(--step--1);
  }

  @media (max-width: 56.25rem) {
    :host {
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 0.6rem;
    }

    .counter-card {
      padding: 0.9rem 1.9rem 0.8rem 0.9rem;
    }

    .copies {
      grid-column: 1 / -1;
    }

    .arrow {
      top: 0.9rem;
      right: 0.6rem;
    }

    .counter-value {
      font-size: var(--step-3);
    }
  }

  @media (prefers-reduced-motion: reduce) {
    .counter-card,
    .arrow {
      transition: none;
    }

    .counter-card:hover {
      transform: none;
    }
  }
`;
