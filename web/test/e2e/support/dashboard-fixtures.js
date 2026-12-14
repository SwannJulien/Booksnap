import { randomUUID } from 'crypto';
import { queryE2eDb } from './e2e-db.js';
import { uniqueTitle } from './lifecycle-fixtures.js';

function returnedId(output) {
  return Number(output.split('\n')[0]);
}

export function sapiensId() {
  return Number(
    queryE2eDb(
      "SELECT id FROM book WHERE title LIKE 'Sapiens%' ORDER BY id LIMIT 1",
    ),
  );
}

export function createLibrary(prefix) {
  const name = uniqueTitle(prefix);
  const id = returnedId(
    queryE2eDb(`INSERT INTO library (name) VALUES ('${name}') RETURNING id`),
  );
  return { id, name };
}

export function insertCopy(
  library,
  status = 'available',
  bookId = sapiensId(),
) {
  const code = `DSH-${randomUUID().slice(0, 8)}`;
  return returnedId(
    queryE2eDb(
      `INSERT INTO copy (book_id, section_name, identification_code, library_id, status) VALUES (${bookId}, 'History', '${code}', ${library.id}, '${status}') RETURNING id`,
    ),
  );
}

export function deleteCopyRow(copyId) {
  queryE2eDb(`UPDATE copy SET deleted_at = now() WHERE id = ${copyId}`);
}

export function createStudent() {
  const firstName = `Dash${randomUUID().slice(0, 8)}`;
  return returnedId(
    queryE2eDb(
      `INSERT INTO users (first_name, last_name, email) VALUES ('${firstName}', 'Reader', '${firstName.toLowerCase()}@example.com') RETURNING id`,
    ),
  );
}

export function insertBorrowing(
  copyId,
  status,
  { startDate = 'current_date - 3', endDate = 'current_date + 11' } = {},
) {
  queryE2eDb(
    `INSERT INTO borrowing (copy_id, user_id, status, start_date, end_date) VALUES (${copyId}, ${createStudent()}, '${status}', ${startDate}, ${endDate})`,
  );
}

export function insertHold(
  library,
  status,
  { bookId = sapiensId(), copyId } = {},
) {
  const dates = copyId ? 'current_date - 2, current_date + 5' : 'NULL, NULL';
  queryE2eDb(
    `INSERT INTO hold (book_id, library_id, user_id, status, copy_id, start_date, end_date) VALUES (${bookId}, ${library.id}, ${createStudent()}, '${status}', ${copyId ?? 'NULL'}, ${dates})`,
  );
}
