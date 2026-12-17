import { API_BASE_URL, API_ROUTES } from './api-routes.js';
import { apiFetch } from './http.js';

const DEFAULT_COVER_TYPE = 'image/jpeg';

/**
 * Fetches the cover image for an ISBN.
 * A book with no cover is not an error: it resolves with a null blob.
 * @param {string} isbn
 * @returns {Promise<{status: number, blob: Blob|null}>}
 */
export async function getCover(isbn) {
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.COVERS}/${encodeURIComponent(isbn)}`,
    {
      method: 'GET',
    },
  );

  if (response.status === 404) {
    return { status: response.status, blob: null };
  }

  if (!response.ok) {
    const error = new Error(`Failed to fetch cover: ${response.statusText}`);
    error.status = response.status;
    throw error;
  }

  const blob = await response.blob();

  return { status: response.status, blob };
}

/**
 * Uploads a cover the user picked. An Open Library cover never goes through here: the
 * server fetches it itself (`importOpenLibraryCover`).
 * @param {Blob} imageBlob
 * @param {string} isbn
 * @returns {Promise<{status: number}>}
 */
export async function uploadCover(imageBlob, isbn) {
  if (!(imageBlob instanceof Blob)) {
    throw new Error('Invalid cover source type');
  }

  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.COVERS}?isbn=${encodeURIComponent(isbn)}`,
    {
      method: 'POST',
      headers: {
        'Content-Type': imageBlob.type || DEFAULT_COVER_TYPE,
      },
      body: imageBlob,
    },
  );

  if (!response.ok) {
    const error = new Error(`Failed to upload cover: ${response.statusText}`);
    error.status = response.status;
    throw error;
  }

  return { status: response.status };
}

/**
 * Has the server store Open Library's cover for an ISBN. Open Library having no cover
 * for it is not an error (204).
 * @param {string} isbn
 * @returns {Promise<{status: number}>}
 */
export async function importOpenLibraryCover(isbn) {
  const response = await apiFetch(
    `${API_BASE_URL}${API_ROUTES.COVERS}/open-library?isbn=${encodeURIComponent(isbn)}`,
    { method: 'POST' },
  );

  if (!response.ok) {
    const error = new Error(
      `Failed to import the Open Library cover: ${response.statusText}`,
    );
    error.status = response.status;
    throw error;
  }

  return { status: response.status };
}
