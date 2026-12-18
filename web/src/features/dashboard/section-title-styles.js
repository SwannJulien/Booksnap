import { css } from 'lit';

export const sectionTitleStyles = css`
  section {
    --tone: var(--clr-text-light);
    --tone-tint: rgba(249, 250, 251, 0.1);
  }

  .tone-most {
    --tone: var(--clr-accent);
    --tone-tint: rgba(52, 211, 153, 0.15);
  }

  .tone-least {
    --tone: var(--clr-ready);
    --tone-tint: rgba(245, 158, 11, 0.15);
  }

  .tone-readers {
    --tone: var(--clr-info);
    --tone-tint: rgba(125, 179, 250, 0.15);
  }

  h2 {
    display: flex;
    align-items: center;
    gap: 0.6rem;
    margin: 0 0 1rem;
    color: var(--clr-text-light);
    font-family: var(--font-title);
    font-size: var(--step-0);
    font-weight: 700;
  }

  .title-icon {
    display: grid;
    flex: none;
    place-items: center;
    width: 1.75rem;
    height: 1.75rem;
    border-radius: 6px;
    background: var(--tone-tint);
    color: var(--tone);
  }

  .title-icon svg {
    width: 1rem;
    height: 1rem;
  }

  .rank {
    color: var(--tone);
  }

  .bar-fill {
    background: var(--tone);
  }

  @media (max-width: 56.25rem) {
    section {
      padding: 0.9rem 1rem;
    }
  }
`;
