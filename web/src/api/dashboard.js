import { API_BASE_URL, API_ROUTES } from './api-routes.js';
import { apiFetch } from './http.js';

async function fetchDashboard(path, libraryId, what) {
  const query = libraryId ? `?libraryId=${encodeURIComponent(libraryId)}` : '';
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.DASHBOARD}/${path}${query}`,
  );

  if (!response.ok) {
    const error = new Error(`Failed to fetch ${what}: ${response.status}`);
    error.status = response.status;
    throw error;
  }

  return response.json();
}

export function getDashboardCounters(libraryId) {
  return fetchDashboard('counters', libraryId, 'dashboard counters');
}

export function getOverdueLoans(libraryId) {
  return fetchDashboard('overdue-loans', libraryId, 'overdue loans');
}
