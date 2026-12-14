import { LitElement, html } from 'lit';
import { overdueLoansBksStyles } from './overdue-loans-bks-styles.js';
import { formatDate, daysLate } from '../../../utils/dateFormatter.js';
import { KEY_STAGES } from '../../user/account-options.js';

function borrowerDetails({ keyStage, house }) {
  const keyStageLabel = KEY_STAGES.find(k => k.value === keyStage)?.label;
  return [keyStageLabel, house?.trim()].filter(Boolean).join(' · ');
}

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
    const { total, loans } = this.overdueLoans;
    return html`
      <section aria-labelledby="overdue-loans-title">
        <h2 id="overdue-loans-title">Overdue loans (${total})</h2>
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
            const details = borrowerDetails(loan.borrower);
            return html`
              <tr>
                <td>
                  <span class="borrower-name">
                    ${loan.borrower.firstName} ${loan.borrower.lastName}
                  </span>
                  ${details
                    ? html`<span class="borrower-details">${details}</span>`
                    : null}
                </td>
                <td>${loan.bookTitle}</td>
                <td>${loan.identificationCode}</td>
                <td>${formatDate(loan.endDate)}</td>
                <td>${daysLate(loan.endDate)}</td>
              </tr>
            `;
          })}
        </tbody>
      </table>
    `;
  }
}

customElements.define('overdue-loans-bks', OverdueLoansBks);
