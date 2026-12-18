import { LitElement, html } from 'lit';
import { styleMap } from 'lit/directives/style-map.js';
import { bookStatisticsBksStyles } from './book-statistics-bks-styles.js';
import { periodPhrase } from '../statistics-period.js';
import { TREND_UP_ICON } from '../section-icons.js';

export class BookStatisticsBks extends LitElement {
  static styles = [bookStatisticsBksStyles];

  static properties = {
    statistics: { type: Object },
    period: { type: String },
  };

  constructor() {
    super();
    this.statistics = null;
    this.period = '';
  }

  render() {
    if (!this.statistics) {
      return null;
    }
    const phrase = periodPhrase(this.period);
    const { mostBorrowed } = this.statistics;
    return html`
      <section class="tone-most" aria-labelledby="most-borrowed-title">
        <h2 id="most-borrowed-title">${TREND_UP_ICON}Most borrowed</h2>
        ${mostBorrowed.length === 0
          ? html`<p>No loans ${phrase}.</p>`
          : html`
              <ol>
                ${mostBorrowed.map((book, index) =>
                  BookStatisticsBks._rowTpl(book, index, mostBorrowed),
                )}
              </ol>
            `}
      </section>
    `;
  }

  static _rowTpl(book, index, books) {
    const mostLoans = Math.max(...books.map(b => b.loans));
    const share = mostLoans === 0 ? 0 : (100 * book.loans) / mostLoans;
    return html`
      <li>
        <span class="rank">${index + 1}</span>
        <div class="book">
          <span class="book-title">${book.title}</span>
          <div class="bar" aria-hidden="true">
            <div
              class="bar-fill"
              style=${styleMap({ width: `${share}%` })}
            ></div>
          </div>
        </div>
        <span class="loan-count">${book.loans}</span>
      </li>
    `;
  }
}

customElements.define('book-statistics-bks', BookStatisticsBks);
