import { API_BASE_URL, API_ROUTES } from './api-routes.js';
import { apiFetch } from './http.js';

/**
 * @typedef {object} DemoAccount
 * @property {string} role
 * @property {string} email
 * @property {string} password
 */

/**
 * Tells whether this instance is a demo and, if so, the accounts a visitor may sign in
 * with. Answers without a session.
 *
 * @returns {Promise<{ enabled: boolean, accounts: DemoAccount[] }>}
 */
export async function getDemoMode() {
  const response = await apiFetch(`${API_BASE_URL}${API_ROUTES.DEMO_MODE}`);

  if (!response.ok) {
    const error = new Error(`Failed to read the demo mode: ${response.status}`);
    error.status = response.status;
    throw error;
  }

  return response.json();
}
