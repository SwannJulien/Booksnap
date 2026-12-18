import { LitElement, html } from 'lit';
import { styleMap } from 'lit/directives/style-map.js';
import { bookStatisticsBksStyles } from './book-statistics-bks-styles.js';
import { formatDate } from '../../../utils/dateFormatter.js';
import { periodPhrase } from '../statistics-period.js';
import { TREND_DOWN_ICON, TREND_UP_ICON } from '../section-icons.js';

function lastBorrowedLabel(lastBorrowed) {
  return lastBorrowed
    ? `Last borrowed ${formatDate(lastBorrowed)}`
    : 'Never borrowed';
}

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
    return html`
      ${this._mostBorrowedTpl(phrase)} ${this._leastBorrowedTpl(phrase)}
    `;
  }

  _mostBorrowedTpl(phrase) {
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

  _leastBorrowedTpl(phrase) {
    const { notBorrowed, leastBorrowed } = this.statistics;
    return html`
      <section class="tone-least" aria-labelledby="least-borrowed-title">
        <h2 id="least-borrowed-title">${TREND_DOWN_ICON}Least borrowed</h2>
        ${leastBorrowed.length === 0
          ? html`<p>No books in this library.</p>`
          : html`
              <p class="not-borrowed">
                ${notBorrowed} ${notBorrowed === 1 ? 'book' : 'books'} not
                borrowed ${phrase}
              </p>
              <ol>
                ${leastBorrowed.map((book, index) =>
                  BookStatisticsBks._rowTpl(
                    book,
                    index,
                    leastBorrowed,
                    lastBorrowedLabel(book.lastBorrowed),
                  ),
                )}
              </ol>
            `}
      </section>
    `;
  }

  static _rowTpl(book, index, books, detail) {
    const mostLoans = Math.max(...books.map(b => b.loans));
    const share = mostLoans === 0 ? 0 : (100 * book.loans) / mostLoans;
    return html`
      <li>
        <span class="rank">${index + 1}</span>
        <div class="book">
          <span class="book-title">${book.title}</span>
          ${detail ? html`<span class="last-borrowed">${detail}</span>` : null}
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
