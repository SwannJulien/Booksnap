import { readFileSync } from 'fs';
import { OPEN_LIBRARY_STUB_PORT } from './harness.js';

const CONTROL = `http://127.0.0.1:${OPEN_LIBRARY_STUB_PORT}/__control`;

async function control(path, body) {
  const response = await fetch(`${CONTROL}/${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body ?? {}),
  });
  if (!response.ok) {
    throw new Error(`Open Library stub: ${path} -> ${response.status}`);
  }
}

export function resetOpenLibrary() {
  return control('reset');
}

/** `cover`: 'a', 'b', 'oversized' (over 2 MB) or null. The record only exposes the ISBN-13. */
export function openLibraryKnows(
  isbn,
  { title, authors = [], numberOfPages = null, cover = null },
) {
  return control('books', { isbn, title, authors, numberOfPages, cover });
}

export function openLibraryUnreachable() {
  return control('unreachable');
}

export function openLibraryCover(name) {
  return readFileSync(new URL(`../fixtures/open-library-cover-${name}.jpg`, import.meta.url));
}

export const UPLOAD_COVER_PATH = new URL('../fixtures/upload-cover.jpg', import.meta.url).pathname;

export function uploadCoverBytes() {
  return readFileSync(UPLOAD_COVER_PATH);
}

export async function storedCover(page, isbn) {
  const response = await page.request.get(`/api/v1/covers/${isbn}`);
  if (response.status() === 404) {
    return null;
  }
  if (!response.ok()) {
    throw new Error(`GET /api/v1/covers/${isbn} -> ${response.status()}`);
  }
  return response.body();
}

export function uniqueIsbn13() {
  const digits = Array.from({ length: 10 }, () => Math.floor(Math.random() * 10)).join('');
  return `978${digits}`;
}
