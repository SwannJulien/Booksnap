import { randomUUID } from 'crypto';
import { queryE2eDb } from './e2e-db.js';
import { uniqueTitle } from './lifecycle-fixtures.js';

function returnedId(output) {
  return Number(output.split('\n')[0]);
}

export function bookIdByTitle(titlePrefix) {
  return Number(
    queryE2eDb(
      `SELECT id FROM book WHERE title LIKE '${titlePrefix}%' ORDER BY id LIMIT 1`,
    ),
  );
}

export function sapiensId() {
  return bookIdByTitle('Sapiens');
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

export function bookTitle(bookId) {
  return queryE2eDb(`SELECT title FROM book WHERE id = ${bookId}`);
}

export function insertOverdueLoans(library, userId, daysLateList) {
  const codesByDaysLate = new Map(
    daysLateList.map(days => [days, `DSH-${randomUUID().slice(0, 8)}`]),
  );
  const rows = [...codesByDaysLate].map(
    ([days, code]) => `('${code}', ${days})`,
  );
  queryE2eDb(
    `WITH loan (code, days) AS (VALUES ${rows.join(', ')}),
     inserted AS (
       INSERT INTO copy (book_id, section_name, identification_code, library_id, status)
       SELECT ${sapiensId()}, 'History', code, ${library.id}, 'available' FROM loan
       RETURNING id, identification_code
     )
     INSERT INTO borrowing (copy_id, user_id, status, start_date, end_date)
     SELECT inserted.id, ${userId}, 'overdue', current_date - loan.days - 14, current_date - loan.days
     FROM inserted JOIN loan ON loan.code = inserted.identification_code`,
  );
  return codesByDaysLate;
}

export function copyCode(copyId) {
  return queryE2eDb(
    `SELECT identification_code FROM copy WHERE id = ${copyId}`,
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

const sqlText = value => (value == null ? 'NULL' : `'${value}'`);

export function createUser({
  firstName,
  lastName,
  keyStage = null,
  house = null,
  role = 'user',
}) {
  const email = `user.${randomUUID().slice(0, 8)}@example.com`;
  return returnedId(
    queryE2eDb(
      `INSERT INTO users (first_name, last_name, email, key_stage, house, role) VALUES (${sqlText(firstName)}, ${sqlText(lastName)}, '${email}', ${sqlText(keyStage)}, ${sqlText(house)}, '${role}') RETURNING id`,
    ),
  );
}

export function userIdByEmail(email) {
  return Number(queryE2eDb(`SELECT id FROM users WHERE email = '${email}'`));
}

export function insertBorrowing(
  copyId,
  status,
  {
    startDate = 'current_date - 3',
    endDate = 'current_date + 11',
    userId = createStudent(),
  } = {},
) {
  queryE2eDb(
    `INSERT INTO borrowing (copy_id, user_id, status, start_date, end_date) VALUES (${copyId}, ${userId}, '${status}', ${startDate}, ${endDate})`,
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

export function deactivateUser(userId) {
  queryE2eDb(`UPDATE users SET is_active = false WHERE id = ${userId}`);
}
