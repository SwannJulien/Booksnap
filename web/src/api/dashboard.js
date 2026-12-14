import { API_BASE_URL, API_ROUTES } from './api-routes.js';
import { apiFetch } from './http.js';

async function fetchDashboard(path, params, what) {
  const query = new URLSearchParams(
    Object.entries(params).filter(([, value]) => value),
  ).toString();
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.DASHBOARD}/${path}${query ? `?${query}` : ''}`,
  );

  if (!response.ok) {
    const error = new Error(`Failed to fetch ${what}: ${response.status}`);
    error.status = response.status;
    throw error;
  }

  return response.json();
}

export function getDashboardCounters(libraryId) {
  return fetchDashboard('counters', { libraryId }, 'dashboard counters');
}

export function getOverdueLoans(libraryId) {
  return fetchDashboard('overdue-loans', { libraryId }, 'overdue loans');
}

export function getBookStatistics(libraryId, period) {
  return fetchDashboard(
    'book-statistics',
    { period, libraryId },
    'book statistics',
  );
}

export function getReaderStatistics(libraryId, period) {
  return fetchDashboard(
    'reader-statistics',
    { period, libraryId },
    'reader statistics',
  );
}
