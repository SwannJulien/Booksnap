import { API_BASE_URL, API_ROUTES } from './api-routes.js';
import { apiFetch } from './http.js';

export async function getDashboardCounters(libraryId) {
  const query = libraryId ? `?libraryId=${encodeURIComponent(libraryId)}` : '';
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.DASHBOARD}/counters${query}`,
  );

  if (!response.ok) {
    const error = new Error(
      `Failed to fetch dashboard counters: ${response.status}`,
    );
    error.status = response.status;
    throw error;
  }

  return response.json();
}
