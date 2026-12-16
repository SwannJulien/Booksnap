// Stands in for openlibrary.org and covers.openlibrary.org, for both backends of the
// harness. Started by the Playwright config; the specs program it through
// support/open-library.js, over the /__control routes.
import { createServer } from 'http';
import { readFileSync } from 'fs';
import { OPEN_LIBRARY_STUB_PORT } from './harness.js';

const MAX_COVER_BYTES = 2 * 1024 * 1024;

const fixture = name => readFileSync(new URL(`../fixtures/${name}`, import.meta.url));
const coverA = fixture('open-library-cover-a.jpg');

// A decodable JPEG followed by padding past the end-of-image marker, so it is too large
// to store but still a real image.
const COVERS = {
  a: coverA,
  b: fixture('open-library-cover-b.jpg'),
  oversized: Buffer.concat([coverA, Buffer.alloc(MAX_COVER_BYTES + 100_000 - coverA.length)]),
};

let books = new Map();
let unreachable = false;

function reset() {
  books = new Map();
  unreachable = false;
}

function readBody(req) {
  return new Promise(resolve => {
    const chunks = [];
    req.on('data', chunk => chunks.push(chunk));
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
  });
}

function sendJson(res, status, body) {
  res.writeHead(status, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify(body));
}

async function control(req, res, path) {
  if (path === '/__control/health') {
    return sendJson(res, 200, { status: 'UP' });
  }
  if (req.method !== 'POST') {
    return sendJson(res, 405, {});
  }
  if (path === '/__control/reset') {
    reset();
    return sendJson(res, 200, {});
  }
  if (path === '/__control/unreachable') {
    unreachable = true;
    return sendJson(res, 200, {});
  }
  if (path === '/__control/books') {
    const book = JSON.parse(await readBody(req));
    books.set(book.isbn, { ...book, coverId: books.size + 1000 });
    return sendJson(res, 200, {});
  }
  return sendJson(res, 404, {});
}

function coverUrls(origin, book) {
  if (!book.cover) {
    return undefined;
  }
  const url = size => `${origin}/b/id/${book.coverId}-${size}.jpg`;
  return { small: url('S'), medium: url('M'), large: url('L') };
}

function bookData(origin, book) {
  return {
    url: `${origin}/books/OL${book.coverId}M`,
    key: `/books/OL${book.coverId}M`,
    title: book.title,
    authors: (book.authors ?? []).map(name => ({ url: `${origin}/authors/OL1A`, name })),
    number_of_pages: book.numberOfPages ?? undefined,
    identifiers: { isbn_13: [book.isbn] },
    publishers: [{ name: 'Puffin' }],
    publish_date: '1988',
    cover: coverUrls(origin, book),
  };
}

function booksApi(res, origin, query) {
  const bibkeys = (query.get('bibkeys') ?? '').split(',').filter(Boolean);
  const body = {};
  bibkeys.forEach(bibkey => {
    const book = books.get(bibkey.replace(/^ISBN:/i, ''));
    if (book) {
      body[bibkey] = bookData(origin, book);
    }
  });
  sendJson(res, 200, body);
}

function coverImage(res, path) {
  const byId = path.match(/^\/b\/id\/(\d+)-[SML]\.jpg$/);
  const byIsbn = path.match(/^\/b\/isbn\/(\d+)-[SML]\.jpg$/);
  let book;
  if (byId) {
    book = [...books.values()].find(candidate => String(candidate.coverId) === byId[1]);
  } else if (byIsbn) {
    book = books.get(byIsbn[1]);
  }
  const bytes = book?.cover ? COVERS[book.cover] : null;
  if (!bytes) {
    res.writeHead(404, { 'Content-Type': 'text/plain' });
    res.end('Not Found');
    return;
  }
  res.writeHead(200, { 'Content-Type': 'image/jpeg', 'Content-Length': bytes.length });
  res.end(bytes);
}

const server = createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host}`);
  if (url.pathname.startsWith('/__control/')) {
    await control(req, res, url.pathname);
    return;
  }
  if (unreachable) {
    req.socket.destroy();
    return;
  }
  const origin = `http://${req.headers.host}`;
  if (url.pathname === '/api/books') {
    booksApi(res, origin, url.searchParams);
    return;
  }
  coverImage(res, url.pathname);
});

server.listen(OPEN_LIBRARY_STUB_PORT, '127.0.0.1');
