import { LitElement, html } from 'lit';
import { overdueLoansBksStyles } from './overdue-loans-bks-styles.js';
import { formatDate, daysLate } from '../../../utils/dateFormatter.js';
import { keyStageLabel } from '../student-details.js';

export class OverdueLoansBks extends LitElement {
  static styles = [overdueLoansBksStyles];

  static properties = {
    overdueLoans: { type: Object },
  };

  constructor() {
    super();
    this.overdueLoans = null;
  }

  render() {
    if (!this.overdueLoans) {
      return null;
    }
    const { loans } = this.overdueLoans;
    return html`
      <section aria-labelledby="overdue-loans-title">
        <h2 id="overdue-loans-title">Overdue loans</h2>
        ${loans.length === 0
          ? html`<p>No overdue loans.</p>`
          : html`
              ${OverdueLoansBks._tableTpl(loans)}
              <a href="/borrowings?status=overdue">
                See all overdue loans in Borrowings
              </a>
            `}
      </section>
    `;
  }

  static _tableTpl(loans) {
    return html`
      <table>
        <thead>
          <tr>
            <th>Student</th>
            <th>Book</th>
            <th>Copy</th>
            <th>Due</th>
            <th>Days late</th>
          </tr>
        </thead>
        <tbody>
          ${loans.map(loan => {
            const keyStage = keyStageLabel(loan.borrower.keyStage);
            return html`
              <tr>
                <td class="student">
                  <span class="borrower-name">
                    ${loan.borrower.firstName} ${loan.borrower.lastName}
                  </span>
                  ${keyStage
                    ? html`<span class="borrower-details">${keyStage}</span>`
                    : null}
                </td>
                <td class="book">${loan.bookTitle}</td>
                <td class="copy">${loan.identificationCode}</td>
                <td class="due">${formatDate(loan.endDate)}</td>
                <td class="late">
                  <span
                    class="late-pill"
                    data-unit=${daysLate(loan.endDate) === 1 ? 'day' : 'days'}
                    >${daysLate(loan.endDate)}</span
                  >
                </td>
              </tr>
            `;
          })}
        </tbody>
      </table>
    `;
  }
}

customElements.define('overdue-loans-bks', OverdueLoansBks);
