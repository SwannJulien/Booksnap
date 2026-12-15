import { LitElement, html } from 'lit';
import { Task } from '@lit/task';
import { homeView } from './home-view-styles.js';
import { isStaff } from '../../auth-state.js';
import { getLibraries } from '../../api/library.js';
import {
  getBookStatistics,
  getDashboardCounters,
  getOverdueLoans,
  getReaderStatistics,
} from '../../api/dashboard.js';
import {
  DEFAULT_PERIOD,
  STATISTICS_PERIODS,
} from '../../features/dashboard/statistics-period.js';
import '../../components/spinner-bks/spinner-bks.js';
import '../../features/dashboard/counter-cards-bks/counter-cards-bks.js';
import '../../features/dashboard/overdue-loans-bks/overdue-loans-bks.js';
import '../../features/dashboard/book-statistics-bks/book-statistics-bks.js';
import '../../features/dashboard/reader-statistics-bks/reader-statistics-bks.js';

const LOAD_ERROR = html`<p role="alert">
  Could not load the overview. Try again later.
</p>`;

const OVERDUE_LOAD_ERROR = html`<p role="alert">
  Could not load the overdue loans. Try again later.
</p>`;

const STATISTICS_LOAD_ERROR = html`<p role="alert">
  Could not load the book statistics. Try again later.
</p>`;

const READER_STATISTICS_LOAD_ERROR = html`<p role="alert">
  Could not load the reader statistics. Try again later.
</p>`;

class HomeView extends LitElement {
  static properties = {
    _libraryId: { state: true },
    _period: { state: true },
  };

  static styles = [homeView];

  constructor() {
    super();
    this._libraryId = '';
    this._period = DEFAULT_PERIOD;
    // Created for staff only: a student's 403 would surface as an access-denied message
    if (isStaff()) {
      this._librariesTask = new Task(this, {
        task: () => getLibraries(),
        args: () => [],
      });
      this._countersTask = new Task(this, {
        task: ([libraryId]) => getDashboardCounters(libraryId),
        args: () => [this._libraryId],
      });
      this._overdueTask = new Task(this, {
        task: ([libraryId]) => getOverdueLoans(libraryId),
        args: () => [this._libraryId],
      });
      this._bookStatisticsTask = new Task(this, {
        task: ([libraryId, period]) => getBookStatistics(libraryId, period),
        args: () => [this._libraryId, this._period],
      });
      this._readerStatisticsTask = new Task(this, {
        task: ([libraryId, period]) => getReaderStatistics(libraryId, period),
        args: () => [this._libraryId, this._period],
      });
    }
  }

  render() {
    if (!this._librariesTask) {
      return html`
        <section>
          <h1>Welcome to BookSnap</h1>
        </section>
      `;
    }

    return html`
      <section>
        <h1>Library overview</h1>
        ${this._librariesTask.render({
          pending: () => html`<spinner-bks></spinner-bks>`,
          complete: libraries => this._renderOverview(libraries),
          error: () => LOAD_ERROR,
        })}
      </section>
    `;
  }

  _renderOverview(libraries) {
    return html`
      <div class="library-filter">
        <label for="dashboard-library">Library</label>
        <select
          id="dashboard-library"
          .value=${this._libraryId}
          @change=${this._handleLibraryChange}
        >
          <option value="">All libraries</option>
          ${libraries.map(
            library =>
              html`<option value=${library.id}>${library.name}</option>`,
          )}
        </select>
      </div>
      ${this._countersTask.render({
        pending: () => html`<spinner-bks></spinner-bks>`,
        complete: counters =>
          html`<counter-cards-bks .counters=${counters}></counter-cards-bks>`,
        error: () => LOAD_ERROR,
      })}
      <div class="overdue-loans">
        ${this._overdueTask.render({
          pending: () => html`<spinner-bks></spinner-bks>`,
          complete: overdueLoans =>
            html`<overdue-loans-bks
              .overdueLoans=${overdueLoans}
            ></overdue-loans-bks>`,
          error: () => OVERDUE_LOAD_ERROR,
        })}
      </div>
      <div class="period-filter">
        <h2>Most and least borrowed books</h2>
        <div class="period-options" role="group" aria-label="Period">
          ${STATISTICS_PERIODS.map(
            period => html`
              <button
                type="button"
                aria-pressed=${this._period === period.value}
                @click=${() => this._handlePeriodChange(period.value)}
              >
                ${period.label}
              </button>
            `,
          )}
        </div>
      </div>
      ${this._bookStatisticsTask.render({
        pending: () => html`<spinner-bks></spinner-bks>`,
        complete: statistics =>
          html`<book-statistics-bks
            .statistics=${statistics}
            .period=${this._period}
          ></book-statistics-bks>`,
        error: () => STATISTICS_LOAD_ERROR,
      })}
      <div class="reader-statistics">
        ${this._readerStatisticsTask.render({
          pending: () => html`<spinner-bks></spinner-bks>`,
          complete: statistics =>
            html`<reader-statistics-bks
              .statistics=${statistics}
              .period=${this._period}
            ></reader-statistics-bks>`,
          error: () => READER_STATISTICS_LOAD_ERROR,
        })}
      </div>
    `;
  }

  _handleLibraryChange(e) {
    this._libraryId = e.target.value;
  }

  _handlePeriodChange(period) {
    this._period = period;
  }
}

customElements.define('home-view', HomeView);
