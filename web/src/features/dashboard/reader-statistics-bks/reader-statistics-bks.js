import { LitElement, html } from 'lit';
import { styleMap } from 'lit/directives/style-map.js';
import { readerStatisticsBksStyles } from './reader-statistics-bks-styles.js';
import { periodPhrase } from '../statistics-period.js';
import { studentDetails } from '../student-details.js';
import { READER_ICON } from '../section-icons.js';
import { KEY_STAGES } from '../../user/account-options.js';

const perStudent = row => (row.loans / row.students).toFixed(1);

// Ties share the top spot, and a period with no loans has no winner
function isTopPerStudent(row, rows) {
  const best = Math.max(...rows.map(r => Number(perStudent(r))));
  return best > 0 && Number(perStudent(row)) === best;
}

function keyStageLabel(keyStage) {
  return KEY_STAGES.find(k => k.value === keyStage)?.label ?? keyStage;
}

export class ReaderStatisticsBks extends LitElement {
  static styles = [readerStatisticsBksStyles];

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
    const { houses, keyStages } = this.statistics;
    return html`
      ${this._topReadersTpl()}
      ${ReaderStatisticsBks._groupsTpl({
        id: 'houses-title',
        title: 'Houses',
        firstColumn: 'House',
        empty: 'No houses yet.',
        rows: houses.map(row => ({ ...row, name: row.house })),
      })}
      ${ReaderStatisticsBks._groupsTpl({
        id: 'key-stages-title',
        title: 'Key stages',
        firstColumn: 'Key stage',
        empty: 'No key stages yet.',
        rows: keyStages.map(row => ({
          ...row,
          name: keyStageLabel(row.keyStage),
        })),
      })}
    `;
  }

  _topReadersTpl() {
    const { topReaders } = this.statistics;
    return html`
      <section class="tone-readers" aria-labelledby="top-readers-title">
        <h2 id="top-readers-title">${READER_ICON}Top readers</h2>
        ${topReaders.length === 0
          ? html`<p>No loans ${periodPhrase(this.period)}.</p>`
          : html`
              <ol>
                ${topReaders.map((reader, index) =>
                  ReaderStatisticsBks._readerTpl(
                    reader,
                    index,
                    topReaders[0].loans,
                  ),
                )}
              </ol>
            `}
      </section>
    `;
  }

  static _readerTpl(reader, index, mostLoans) {
    const details = studentDetails(reader);
    const share = mostLoans === 0 ? 0 : (100 * reader.loans) / mostLoans;
    return html`
      <li>
        <span class="rank">${index + 1}</span>
        <div class="reader">
          <span class="reader-name"
            >${reader.firstName} ${reader.lastName}</span
          >
          ${details
            ? html`<span class="reader-details">${details}</span>`
            : null}
          <div class="bar" aria-hidden="true">
            <div
              class="bar-fill"
              style=${styleMap({ width: `${share}%` })}
            ></div>
          </div>
        </div>
        <span class="loan-count">${reader.loans}</span>
      </li>
    `;
  }

  static _groupsTpl({ id, title, firstColumn, empty, rows }) {
    return html`
      <section aria-labelledby=${id}>
        <h2 id=${id}>${title}</h2>
        ${rows.length === 0
          ? html`<p>${empty}</p>`
          : html`
              <table>
                <thead>
                  <tr>
                    <th scope="col">${firstColumn}</th>
                    <th scope="col">Loans</th>
                    <th scope="col">Students</th>
                    <th scope="col">Per student</th>
                  </tr>
                </thead>
                <tbody>
                  ${rows.map(
                    row => html`
                      <tr>
                        <td>${row.name}</td>
                        <td>${row.loans}</td>
                        <td>${row.students}</td>
                        <td class=${isTopPerStudent(row, rows) ? 'top' : ''}>
                          ${perStudent(row)}
                        </td>
                      </tr>
                    `,
                  )}
                </tbody>
              </table>
            `}
      </section>
    `;
  }
}

customElements.define('reader-statistics-bks', ReaderStatisticsBks);
