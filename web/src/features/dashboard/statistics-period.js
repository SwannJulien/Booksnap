export const STATISTICS_PERIODS = [
  { value: 'week', label: 'This week', phrase: 'this week' },
  { value: 'month', label: 'This month', phrase: 'this month' },
  { value: 'quarter', label: 'This quarter', phrase: 'this quarter' },
  { value: 'school_year', label: 'School year', phrase: 'this school year' },
];

export const DEFAULT_PERIOD = 'month';

export function periodPhrase(period) {
  return STATISTICS_PERIODS.find(p => p.value === period)?.phrase ?? '';
}
