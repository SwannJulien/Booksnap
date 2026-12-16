import { API_BASE_URL, API_ROUTES } from './api-routes.js';
import { apiFetch } from './http.js';

/**
 * Looks a book up by ISBN. The server asks Open Library, and returns the cover as a
 * data URL preview.
 * @param {string} isbn
 * @returns {Promise<Object>} the book's details, `coverPreview` included
 * @throws {Error} with `notFound` when Open Library does not know the ISBN, otherwise
 * with `status`
 */
export async function lookUpIsbn(isbn) {
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.ISBN_LOOKUP}/${encodeURIComponent(isbn)}`,
  );

  if (response.status === 404) {
    const error = new Error(`No book found for ISBN ${isbn}`);
    error.notFound = true;
    throw error;
  }

  if (!response.ok) {
    const error = new Error(`ISBN lookup failed: ${response.statusText}`);
    error.status = response.status;
    throw error;
  }

  return response.json();
}
