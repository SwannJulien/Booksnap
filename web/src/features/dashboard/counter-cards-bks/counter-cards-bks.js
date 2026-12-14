import { LitElement, html } from 'lit';
import { counterCardsBksStyles } from './counter-cards-bks-styles.js';

const CARDS = [
  { id: 'copies', title: 'Copies', key: 'ownedCopies' },
  { id: 'on-loan', title: 'On loan now', key: 'loansInProgress' },
  { id: 'overdue', title: 'Overdue', key: 'overdueLoans', alertAbove: 0 },
  { id: 'holds-queue', title: 'Holds in queue', key: 'holdsInQueue' },
  { id: 'ready-pickup', title: 'Ready for pickup', key: 'holdsReadyForPickup' },
];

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
    return CARDS.map(({ id, title, key, alertAbove }) => {
      const value = this.counters[key];
      const valueClass =
        value > alertAbove ? 'counter-value is-alert' : 'counter-value';
      return html`
        <section class="counter-card" aria-labelledby="${id}-title">
          <h2 id="${id}-title">${title}</h2>
          <p class=${valueClass}>${value}</p>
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
