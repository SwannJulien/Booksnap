import { LitElement, html } from 'lit';
import { counterCardsBksStyles } from './counter-cards-bks-styles.js';

const CARDS = [
  {
    id: 'copies',
    title: 'Copies',
    key: 'ownedCopies',
    href: '/catalog',
  },
  {
    id: 'on-loan',
    title: 'On loan now',
    key: 'loansInProgress',
    href: '/borrowings',
    tone: 'tone-loan',
  },
  {
    id: 'overdue',
    title: 'Overdue',
    key: 'overdueLoans',
    href: '/borrowings?status=overdue',
    tone: 'tone-overdue',
    alertAbove: 0,
  },
  {
    id: 'holds-queue',
    title: 'Holds in queue',
    key: 'holdsInQueue',
    href: '/borrowings?tab=holds&status=pending',
    tone: 'tone-queue',
  },
  {
    id: 'ready-pickup',
    title: 'Ready for pickup',
    key: 'holdsReadyForPickup',
    href: '/borrowings?tab=holds&status=active',
    tone: 'tone-ready',
  },
];

const ARROW_ICON = html`<svg
  class="arrow"
  viewBox="0 0 24 24"
  fill="none"
  stroke="currentColor"
  stroke-width="2"
  aria-hidden="true"
>
  <path d="M5 12h14M13 6l6 6-6 6" />
</svg>`;

const valueClass = isAlert =>
  isAlert ? 'counter-value is-alert' : 'counter-value';

export class CounterCardsBks extends LitElement {
  static styles = [counterCardsBksStyles];

  static properties = {
    counters: { type: Object },
  };

  constructor() {
    super();
    this.counters = null;
  }

  render() {
    if (!this.counters) {
      return null;
    }
    return CARDS.map(({ id, title, key, href, tone = '', alertAbove }) => {
      const value = this.counters[key];
      const isAlert = value > alertAbove;
      return html`
        <section
          class="counter-card ${id} ${tone} ${isAlert ? 'is-alert' : ''}"
          aria-labelledby="${id}-title"
        >
          <h2 id="${id}-title"><a href=${href}>${title}</a></h2>
          ${ARROW_ICON}
          <p class=${valueClass(isAlert)}>${value}</p>
          ${key === 'ownedCopies'
            ? html`<p class="counter-subtitle">
                ${this.counters.copiesOnTheShelf} on the shelf
              </p>`
            : null}
        </section>
      `;
    });
  }
}

customElements.define('counter-cards-bks', CounterCardsBks);
