import { API_BASE_URL, API_ROUTES } from './api-routes.js';
import { apiFetch } from './http.js';

// Returns a list of { id, firstName, lastName, email }.
export async function searchUsers(query) {
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.USERS}/search?q=${encodeURIComponent(query)}`,
  );

  if (!response.ok) {
    throw new Error(`Failed to search users: ${response.status}`);
  }

  return response.json();
}

// Returns a PagedResponse of { id, firstName, lastName, email, role, active, keyStage, house, parentEmail, sex, hasPassword, deletable }.
// role narrows to 'user', 'librarian' or 'admin'; status is 'active', 'deactivated' or 'all'.
export async function getUsers({
  page = 1,
  size = 10,
  q = '',
  role = '',
  status = 'active',
} = {}) {
  const params = new URLSearchParams({ page, size, status });
  if (q) params.set('q', q);
  if (role) params.set('role', role);

  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.USERS}?${params}`,
  );

  if (!response.ok) {
    const error = new Error(`Failed to fetch users: ${response.status}`);
    error.status = response.status;
    throw error;
  }

  return response.json();
}

// Resolves to the created account; staff accounts also carry `temporaryPassword`, shown once.
// A 409 means the email is taken.
export async function createUser(account) {
  const response = await apiFetch(`${API_BASE_URL}${API_ROUTES.USERS}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(account),
  });

  if (!response.ok) {
    const errorData = await response.json().catch(() => ({}));
    const error = new Error(
      errorData.message || `Failed to create account: ${response.status}`,
    );
    error.status = response.status;
    throw error;
  }

  return response.json();
}

// The status of a refused change to a demo account: its message is meant to be shown.
export const DEMO_ACCOUNT_LOCKED = 423;

// Resolves to the updated account. A 409 means the email is taken. Changing the email closes
// the account's sessions, the caller's own included.
export async function updateUser(id, account) {
  const response = await apiFetch(`${API_BASE_URL}${API_ROUTES.USERS}/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(account),
  });

  if (!response.ok) {
    const errorData = await response.json().catch(() => ({}));
    const error = new Error(
      errorData.message || `Failed to update account: ${response.status}`,
    );
    error.status = response.status;
    throw error;
  }

  return response.json();
}

// Resolves to the updated account. Changing the role closes the account's sessions.
// keyStage is only read when a student is made of an account that has none.
export async function changeUserRole(id, { role, keyStage }) {
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.USERS}/${id}/role`,
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ role, keyStage }),
    },
  );

  if (!response.ok) {
    const errorData = await response.json().catch(() => ({}));
    const error = new Error(
      errorData.message || `Failed to change role: ${response.status}`,
    );
    error.status = response.status;
    throw error;
  }

  return response.json();
}

// Returns the houses already in use, as a list of strings.
export async function getHouses() {
  const response = await apiFetch(`${API_BASE_URL}${API_ROUTES.USERS}/houses`);

  if (!response.ok) {
    const error = new Error(`Failed to fetch houses: ${response.status}`);
    error.status = response.status;
    throw error;
  }

  return response.json();
}

// Returns { loansInProgress: [{ borrowingId, title, identificationCode, endDate, late }], holdsToExpire }.
// Any loan in progress refuses the deactivation.
export async function getDeactivationPreview(id) {
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.USERS}/${id}/deactivation-preview`,
  );

  if (!response.ok) {
    const error = new Error(
      `Failed to preview the deactivation: ${response.status}`,
    );
    error.status = response.status;
    throw error;
  }

  return response.json();
}

// Resolves to the updated account. Closes the account's sessions and expires its holds.
// A 409 means the account has loans in progress.
export async function deactivateUser(id) {
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.USERS}/${id}/deactivate`,
    { method: 'POST' },
  );

  if (!response.ok) {
    const errorData = await response.json().catch(() => ({}));
    const error = new Error(
      errorData.message || `Failed to deactivate account: ${response.status}`,
    );
    error.status = response.status;
    throw error;
  }

  return response.json();
}

// Resolves to the updated account. Expired holds are not restored.
export async function reactivateUser(id) {
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.USERS}/${id}/reactivate`,
    { method: 'POST' },
  );

  if (!response.ok) {
    const errorData = await response.json().catch(() => ({}));
    const error = new Error(
      errorData.message || `Failed to reactivate account: ${response.status}`,
    );
    error.status = response.status;
    throw error;
  }

  return response.json();
}

// Only an account that has never been used can be deleted; a 409 means it has been.
export async function deleteUser(id) {
  const response = await apiFetch(`${API_BASE_URL}${API_ROUTES.USERS}/${id}`, {
    method: 'DELETE',
  });

  if (!response.ok) {
    const errorData = await response.json().catch(() => ({}));
    const error = new Error(
      errorData.message || `Failed to delete account: ${response.status}`,
    );
    error.status = response.status;
    throw error;
  }
}
