-- The demo dataset: two libraries, staff, students, a catalogue, and a year of library
-- activity dated relative to the loading day, so that every load shows the same situations
-- whatever the day. Loaded by scripts/reset-dev-db.sh, in one transaction, after reset.sql,
-- the Dewey reference data and the covers, with the psql variable `today` (YYYY-MM-DD).
--
-- Activity is replayed through the real triggers, in the order the application would write
-- it. Dates are only ever `today + constant`: a calendar computation (month starts, day of the
-- month) would make two loads a day apart differ.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

SELECT set_config('demo.today', :'today', true);

-- psql variables are not substituted inside $$ bodies: procedural code reads demo.today.

CREATE FUNCTION pg_temp.demo_at(day_offset int, hour int) RETURNS timestamptz
LANGUAGE sql STABLE AS $$
    SELECT ((current_setting('demo.today')::date + day_offset)::timestamp
            + hour * interval '1 hour') AT TIME ZONE 'UTC'
$$;

CREATE FUNCTION pg_temp.demo_act(at timestamptz, actor text) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM set_config('demo.clock', at::text, true);
    PERFORM set_config('booksnap.actor', actor, true);
END;
$$;

-- The journal stamps its rows with now() and refuses UPDATE: without this trigger, a year of
-- history would all be dated from the loading day. It lives only inside this transaction.
CREATE FUNCTION demo_dataset_clock() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    clock text := current_setting('demo.clock', true);
BEGIN
    IF coalesce(clock, '') <> '' THEN
        NEW.occurred_at := clock::timestamptz;
        IF NEW.detail ? 'returned_at' THEN
            NEW.detail := NEW.detail || jsonb_build_object('returned_at', clock::timestamptz);
        END IF;
        IF NEW.detail ? 'lost_at' THEN
            NEW.detail := NEW.detail || jsonb_build_object('lost_at', clock::timestamptz);
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_demo_dataset_clock BEFORE INSERT ON lifecycle_event
    FOR EACH ROW EXECUTE FUNCTION demo_dataset_clock();

SELECT pg_temp.demo_act(pg_temp.demo_at(-430, 9), 'system');

INSERT INTO library (name, created_by, created_date, last_modified_by, last_modified_date)
SELECT name, 'system', pg_temp.demo_at(-430, 9), 'system', pg_temp.demo_at(-430, 9)
FROM (VALUES (1, 'Preschool'), (2, 'Primary')) v(ord, name)
ORDER BY ord;

-- Staff have no house, key stage or parent email. The demo accounts have never signed in.
INSERT INTO users (first_name, last_name, email, genre, role, created_by, created_date,
                   last_modified_by, last_modified_date)
SELECT first_name, last_name, email, genre, role::user_role,
       'system', pg_temp.demo_at(-430, 9), 'system', pg_temp.demo_at(-430, 9)
FROM (VALUES
    (1, 'Demo',   'Administrator', 'admin@example.com',       'female', 'admin'),
    (2, 'Demo',   'Librarian',     'librarian@example.com',   'male',   'librarian'),
    (3, 'Marta',  'Ruiz',          'marta.ruiz@example.com',  'female', 'librarian'),
    (4, 'Oliver', 'Grant',         'oliver.grant@example.com', 'male',  'librarian')
) v(ord, first_name, last_name, email, genre, role)
ORDER BY ord;

INSERT INTO auth_identity (user_id, provider, password_hash)
SELECT u.id, 'local', crypt(p.password, gen_salt('bf', 10))
FROM (VALUES ('admin@example.com', 'booksnap-admin'),
             ('librarian@example.com', 'booksnap-librarian')) p(email, password)
JOIN users u ON u.email = p.email;

-- Students belong to a house (named after Spanish painters), independently of their key stage.
INSERT INTO users (first_name, last_name, email, genre, parent_email, key_stage, house, is_active,
                   created_by, created_date, last_modified_by, last_modified_date)
SELECT first_name, last_name,
       lower(first_name || '.' || last_name) || '@example.com', genre,
       'parent.' || lower(last_name) || '@example.com', key_stage::key_stage, house, is_active,
       'system', pg_temp.demo_at(-430, 9), 'system', pg_temp.demo_at(-430, 9)
FROM (VALUES
    (1,  'Alice',     'Martin',    'female', 'ks_2',       'Goya',      true),
    (2,  'Bob',       'Johnson',   'male',   'ks_3',       'Velazquez', true),
    (3,  'Clara',     'Dupont',    'female', 'ks_1',       'Picasso',   true),
    (4,  'Daniel',    'Smith',     'male',   'ks_4',       'Dali',      true),
    (5,  'Emma',      'Wilson',    'female', 'pre_school', 'Goya',      true),
    (6,  'Frank',     'Brown',     'male',   'ks_2',       'Velazquez', true),
    (7,  'Grace',     'Taylor',    'female', 'ks_5',       'Picasso',   true),
    (8,  'Henry',     'Anderson',  'male',   'ks_3',       'Dali',      true),
    (9,  'Isla',      'Thomas',    'female', 'ks_1',       'Goya',      true),
    (10, 'Jack',      'Evans',     'male',   'ks_4',       'Velazquez', true),
    (11, 'Katie',     'Walker',    'female', 'ks_5',       'Picasso',   true),
    (12, 'Leo',       'Garcia',    'male',   'pre_school', 'Dali',      true),
    (13, 'Mia',       'Lopez',     'female', 'ks_2',       'Goya',      true),
    (14, 'Noah',      'Clarke',    'male',   'ks_3',       'Velazquez', true),
    (15, 'Olivia',    'Hughes',    'female', 'ks_4',       'Picasso',   true),
    (16, 'Pablo',     'Fernandez', 'male',   'ks_5',       'Dali',      true),
    (17, 'Quinn',     'Murphy',    'female', 'ks_1',       'Goya',      true),
    (18, 'Ruby',      'Edwards',   'female', 'pre_school', 'Velazquez', true),
    (19, 'Samuel',    'Green',     'male',   'ks_2',       'Picasso',   true),
    (20, 'Tara',      'Patel',     'female', 'ks_3',       'Dali',      true),
    (21, 'Umar',      'Khan',      'male',   'ks_4',       'Goya',      true),
    (22, 'Valentina', 'Romero',    'female', 'ks_5',       'Velazquez', true),
    (23, 'William',   'Scott',     'male',   'ks_1',       'Picasso',   true),
    (24, 'Ximena',    'Torres',    'female', 'ks_2',       'Dali',      true),
    (25, 'Yusuf',     'Ali',       'male',   'ks_3',       'Goya',      true),
    (26, 'Zoe',       'Bennett',   'female', 'ks_4',       'Velazquez', true),
    (27, 'Adam',      'Collins',   'male',   'ks_5',       'Picasso',   true),
    (28, 'Bella',     'Price',     'female', 'pre_school', 'Dali',      true),
    (29, 'Carlos',    'Navarro',   'male',   'ks_1',       'Goya',      true),
    (30, 'Daisy',     'Turner',    'female', 'ks_2',       'Velazquez', true),
    (31, 'Ethan',     'Phillips',  'male',   'ks_3',       'Picasso',   true),
    (32, 'Freya',     'Campbell',  'female', 'ks_4',       'Dali',      true),
    (33, 'George',    'Parker',    'male',   'ks_5',       'Goya',      true),
    (34, 'Hannah',    'Mitchell',  'female', 'ks_1',       'Velazquez', true),
    (35, 'Ivan',      'Petrov',    'male',   'ks_2',       'Picasso',   true),
    (36, 'Julia',     'Moreno',    'female', 'ks_3',       'Dali',      true),
    (37, 'Kai',       'Robinson',  'male',   'pre_school', 'Goya',      true),
    (38, 'Lily',      'Cooper',    'female', 'ks_4',       'Velazquez', true),
    (39, 'Max',       'Ward',      'male',   'ks_5',       'Picasso',   true),
    (40, 'Nora',      'Diaz',      'female', 'ks_2',       'Dali',      true),
    (41, 'Lucas',     'Moreau',    'male',   'ks_5',       'Goya',      false),
    (42, 'Sofia',     'Rossi',     'female', 'ks_4',       'Picasso',   false)
) v(ord, first_name, last_name, genre, key_stage, house, is_active)
ORDER BY ord;

-- Catalogue. book_created and copy_created open each history before the first loan.
SELECT pg_temp.demo_act(pg_temp.demo_at(-420, 9), 'librarian@example.com');

INSERT INTO author (name) VALUES
('J.K. Rowling'), ('Neil deGrasse Tyson'), ('Roald Dahl'), ('Yuval Noah Harari'),
('Agatha Christie'), ('Walter Isaacson'), ('J.R.R. Tolkien'), ('Ian Stewart'),
('Eric Carle'), ('David Attenborough'), ('Maurice Sendak'), ('Julia Donaldson'),
('Axel Scheffler'), ('E.B. White'), ('C.S. Lewis'), ('R.J. Palacio'), ('Suzanne Collins'),
('Harper Lee'), ('John Steinbeck'), ('Mark Haddon'), ('Margaret Wise Brown'),
('Louis Sachar'), ('Jane Austen'), ('George Orwell'), ('Stephen Hawking'), ('Anne Frank'),
('Carl Sagan'), ('Rachel Carson'), ('Malala Yousafzai'), ('Christina Lamb'),
('Theodore Gray'), ('Margot Lee Shetterly'), ('Catherine D. Hughes');

INSERT INTO genre (name) VALUES
('Fantasy'), ('Adventure'), ('Young Adult'), ('Science'), ('Physics'), ('Astronomy'),
('Children'), ('Mystery'), ('Crime'), ('Thriller'), ('History'), ('Anthropology'),
('Biography'), ('Art'), ('Mathematics'), ('Picture Book'), ('Nature'), ('Biology'),
('Classic'), ('Dystopian'), ('Romance'), ('Memoir'), ('Chemistry'), ('Environment'),
('Animals');

-- Ordered: book ids follow this list. The first book is never the one deleted below.
INSERT INTO book (isbn10, isbn13, title, publishing_year, publisher, number_of_pages,
                  year_recommendation, is_fiction, code_dewey,
                  created_by, created_date, last_modified_by, last_modified_date)
SELECT isbn10, isbn13, title, publishing_year, publisher, number_of_pages,
       year_recommendation::key_stage, is_fiction, code_dewey,
       'librarian@example.com', pg_temp.demo_at(-420, 9),
       'librarian@example.com', pg_temp.demo_at(-420, 9)
FROM (VALUES
    (1,  '0439708184', '9780439708180', 'Harry Potter and the Sorcerer''s Stone', 1998, 'Scholastic', 309, 'ks_3', true, NULL),
    (2,  '0393609391', '9780393609394', 'Astrophysics for People in a Hurry', 2017, 'W. W. Norton & Company', 224, 'ks_4', false, '520'),
    (3,  '0142410314', '9780142410318', 'Charlie and the Chocolate Factory', 1964, 'Puffin Books', 176, 'ks_3', true, NULL),
    (4,  '0062316117', '9780062316110', 'Sapiens: A Brief History of Humankind', 2015, 'Harper', 443, 'ks_4', false, '900'),
    (5,  '0062693662', '9780062693662', 'Murder on the Orient Express', 1934, 'William Morrow', 256, 'ks_4', true, NULL),
    (6,  '1501139150', '9781501139154', 'Leonardo da Vinci', 2017, 'Simon & Schuster', 624, 'ks_4', false, '920'),
    (7,  '0618968636', '9780618968633', 'The Hobbit', 1937, 'Mariner Books', 366, 'ks_3', true, NULL),
    (8,  '184668532X', '9781846685323', 'Seventeen Equations that Changed the World', 2012, 'Profile Books', 352, 'ks_4', false, '510'),
    (9,  '0399226907', '9780399226908', 'The Very Hungry Caterpillar', 1969, 'Philomel Books', 26, 'ks_1', true, NULL),
    (10, '0002190915', '9780002190916', 'Life on Earth', 1979, 'HarperCollins', 319, 'ks_2', false, '570'),
    (11, '0142410373', '9780142410370', 'Matilda', 2007, 'Puffin Books', 240, 'ks_2', true, NULL),
    (12, '0060254920', '9780060254926', 'Where the Wild Things Are', 1963, 'HarperCollins', 48, 'pre_school', true, NULL),
    (13, '0333710932', '9780333710937', 'The Gruffalo', 1999, 'Macmillan Children''s Books', 32, 'pre_school', true, NULL),
    (14, '0064400557', '9780064400558', 'Charlotte''s Web', 1952, 'HarperTrophy', 184, 'ks_2', true, NULL),
    (15, '0064404994', '9780064404990', 'The Lion, the Witch and the Wardrobe', 1994, 'HarperTrophy', 189, 'ks_2', true, NULL),
    (16, '0375869026', '9780375869020', 'Wonder', 2012, 'Alfred A. Knopf', 315, 'ks_3', true, NULL),
    (17, '0439023521', '9780439023528', 'The Hunger Games', 2008, 'Scholastic', 374, 'ks_4', true, NULL),
    (18, '0060935464', '9780060935467', 'To Kill a Mockingbird', 2002, 'Harper Perennial', 336, 'ks_5', true, NULL),
    (19, '0140177396', '9780140177398', 'Of Mice and Men', 1993, 'Penguin Books', 107, 'ks_4', true, NULL),
    (20, '1400032717', '9781400032716', 'The Curious Incident of the Dog in the Night-Time', 2003, 'Vintage', 226, 'ks_4', true, NULL),
    (21, '0064430170', '9780064430173', 'Goodnight Moon', 1947, 'HarperTrophy', 32, 'pre_school', true, NULL),
    (22, '0440414806', '9780440414803', 'Holes', 2000, 'Dell Yearling', 233, 'ks_3', true, NULL),
    (23, '0141439513', '9780141439518', 'Pride and Prejudice', 2003, 'Penguin Classics', 435, 'ks_5', true, NULL),
    (24, '0451524934', '9780451524935', 'Nineteen Eighty-Four', 1961, 'Signet Classics', 328, 'ks_5', true, NULL),
    (25, '0553380168', '9780553380163', 'A Brief History of Time', 1998, 'Bantam', 212, 'ks_5', false, '523'),
    (26, '0553296981', '9780553296983', 'The Diary of a Young Girl', 1993, 'Bantam', 283, 'ks_4', false, '940'),
    (27, '0345539435', '9780345539434', 'Cosmos', 2013, 'Ballantine Books', 396, 'ks_5', false, '520'),
    (28, '0618249060', '9780618249060', 'Silent Spring', 2002, 'Mariner Books', 378, 'ks_5', false, '570'),
    (29, '0316322407', '9780316322409', 'I Am Malala', 2013, 'Little, Brown and Company', 327, 'ks_4', false, '920'),
    (30, '1579128955', '9781579128951', 'The Elements', 2012, 'Black Dog & Leventhal', 240, 'ks_3', false, '540'),
    (31, '006236359X', '9780062363596', 'Hidden Figures', 2016, 'William Morrow', 346, 'ks_4', false, '510'),
    (32, '1426307047', '9781426307041', 'Little Kids First Big Book of Animals', 2010, 'National Geographic Kids', 128, 'ks_1', false, '590')
) v(ord, isbn10, isbn13, title, publishing_year, publisher, number_of_pages, year_recommendation, is_fiction, code_dewey)
ORDER BY ord;

INSERT INTO book_author (author_id, book_id)
SELECT a.id, b.id
FROM (VALUES
    ('9780439708180', 'J.K. Rowling'), ('9780393609394', 'Neil deGrasse Tyson'),
    ('9780142410318', 'Roald Dahl'), ('9780062316110', 'Yuval Noah Harari'),
    ('9780062693662', 'Agatha Christie'), ('9781501139154', 'Walter Isaacson'),
    ('9780618968633', 'J.R.R. Tolkien'), ('9781846685323', 'Ian Stewart'),
    ('9780399226908', 'Eric Carle'), ('9780002190916', 'David Attenborough'),
    ('9780142410370', 'Roald Dahl'), ('9780060254926', 'Maurice Sendak'),
    ('9780333710937', 'Julia Donaldson'), ('9780333710937', 'Axel Scheffler'),
    ('9780064400558', 'E.B. White'), ('9780064404990', 'C.S. Lewis'),
    ('9780375869020', 'R.J. Palacio'), ('9780439023528', 'Suzanne Collins'),
    ('9780060935467', 'Harper Lee'), ('9780140177398', 'John Steinbeck'),
    ('9781400032716', 'Mark Haddon'), ('9780064430173', 'Margaret Wise Brown'),
    ('9780440414803', 'Louis Sachar'), ('9780141439518', 'Jane Austen'),
    ('9780451524935', 'George Orwell'), ('9780553380163', 'Stephen Hawking'),
    ('9780553296983', 'Anne Frank'), ('9780345539434', 'Carl Sagan'),
    ('9780618249060', 'Rachel Carson'), ('9780316322409', 'Malala Yousafzai'),
    ('9780316322409', 'Christina Lamb'), ('9781579128951', 'Theodore Gray'),
    ('9780062363596', 'Margot Lee Shetterly'), ('9781426307041', 'Catherine D. Hughes')
) v(isbn13, author)
JOIN book b ON b.isbn13 = v.isbn13
JOIN author a ON a.name = v.author;

INSERT INTO book_genre (genre_id, book_id)
SELECT g.id, b.id
FROM (VALUES
    ('9780439708180', 'Fantasy'), ('9780439708180', 'Adventure'), ('9780439708180', 'Young Adult'),
    ('9780393609394', 'Science'), ('9780393609394', 'Physics'), ('9780393609394', 'Astronomy'),
    ('9780142410318', 'Children'), ('9780142410318', 'Fantasy'), ('9780142410318', 'Adventure'),
    ('9780062316110', 'History'), ('9780062316110', 'Anthropology'), ('9780062316110', 'Science'),
    ('9780062693662', 'Mystery'), ('9780062693662', 'Crime'), ('9780062693662', 'Thriller'),
    ('9781501139154', 'Biography'), ('9781501139154', 'History'), ('9781501139154', 'Art'),
    ('9780618968633', 'Fantasy'), ('9780618968633', 'Adventure'), ('9780618968633', 'Children'),
    ('9781846685323', 'Mathematics'), ('9781846685323', 'Science'), ('9781846685323', 'History'),
    ('9780399226908', 'Children'), ('9780399226908', 'Picture Book'),
    ('9780002190916', 'Nature'), ('9780002190916', 'Biology'), ('9780002190916', 'Science'),
    ('9780142410370', 'Children'), ('9780142410370', 'Fantasy'),
    ('9780060254926', 'Children'), ('9780060254926', 'Picture Book'), ('9780060254926', 'Fantasy'),
    ('9780333710937', 'Children'), ('9780333710937', 'Picture Book'),
    ('9780064400558', 'Children'), ('9780064400558', 'Classic'), ('9780064400558', 'Animals'),
    ('9780064404990', 'Fantasy'), ('9780064404990', 'Adventure'), ('9780064404990', 'Classic'),
    ('9780375869020', 'Young Adult'), ('9780375869020', 'Children'),
    ('9780439023528', 'Young Adult'), ('9780439023528', 'Dystopian'), ('9780439023528', 'Adventure'),
    ('9780060935467', 'Classic'), ('9780060935467', 'Crime'),
    ('9780140177398', 'Classic'),
    ('9781400032716', 'Mystery'), ('9781400032716', 'Young Adult'),
    ('9780064430173', 'Children'), ('9780064430173', 'Picture Book'),
    ('9780440414803', 'Adventure'), ('9780440414803', 'Young Adult'), ('9780440414803', 'Mystery'),
    ('9780141439518', 'Classic'), ('9780141439518', 'Romance'),
    ('9780451524935', 'Classic'), ('9780451524935', 'Dystopian'),
    ('9780553380163', 'Science'), ('9780553380163', 'Physics'), ('9780553380163', 'Astronomy'),
    ('9780553296983', 'History'), ('9780553296983', 'Memoir'), ('9780553296983', 'Biography'),
    ('9780345539434', 'Science'), ('9780345539434', 'Astronomy'),
    ('9780618249060', 'Science'), ('9780618249060', 'Environment'), ('9780618249060', 'Nature'),
    ('9780316322409', 'Memoir'), ('9780316322409', 'Biography'),
    ('9781579128951', 'Science'), ('9781579128951', 'Chemistry'),
    ('9780062363596', 'History'), ('9780062363596', 'Mathematics'), ('9780062363596', 'Biography'),
    ('9781426307041', 'Children'), ('9781426307041', 'Animals'), ('9781426307041', 'Nature')
) v(isbn13, genre)
JOIN book b ON b.isbn13 = v.isbn13
JOIN genre g ON g.name = v.genre;

-- identification_code = first 3 letters of the section + "-" + first 3 letters of the author's surname.
INSERT INTO copy (book_id, section_name, identification_code, library_id, status,
                  created_by, created_date, last_modified_by, last_modified_date)
SELECT b.id, v.section, v.code, l.id, 'available',
       'librarian@example.com', pg_temp.demo_at(-420, 9),
       'librarian@example.com', pg_temp.demo_at(-420, 9)
FROM (VALUES
    (1,  '9780439708180', 'Fiction',       'FIC-ROW', 0, 3),
    (2,  '9780393609394', 'Science',       'SCI-TYS', 0, 2),
    (3,  '9780142410318', 'Children',      'CHI-DAH', 0, 2),
    (4,  '9780062316110', 'History',       'HIS-HAR', 0, 2),
    (5,  '9780062693662', 'Mystery',       'MYS-CHR', 0, 1),
    (6,  '9781501139154', 'Biography',     'BIO-ISA', 0, 1),
    (7,  '9780618968633', 'Fantasy',       'FAN-TOL', 0, 2),
    (8,  '9781846685323', 'Mathematics',   'MAT-STE', 0, 1),
    (9,  '9780399226908', 'Picture Books', 'PIC-CAR', 3, 0),
    (10, '9780002190916', 'Nature',        'NAT-ATT', 1, 1),
    (11, '9780142410370', 'Children',      'CHI-DAH', 1, 2),
    (12, '9780060254926', 'Picture Books', 'PIC-SEN', 2, 0),
    (13, '9780333710937', 'Picture Books', 'PIC-DON', 3, 0),
    (14, '9780064400558', 'Children',      'CHI-WHI', 1, 1),
    (15, '9780064404990', 'Fantasy',       'FAN-LEW', 0, 2),
    (16, '9780375869020', 'Fiction',       'FIC-PAL', 0, 2),
    (17, '9780439023528', 'Fiction',       'FIC-COL', 0, 2),
    (18, '9780060935467', 'Classics',      'CLA-LEE', 0, 1),
    (19, '9780140177398', 'Classics',      'CLA-STE', 0, 1),
    (20, '9781400032716', 'Mystery',       'MYS-HAD', 0, 1),
    (21, '9780064430173', 'Picture Books', 'PIC-BRO', 2, 0),
    (22, '9780440414803', 'Fiction',       'FIC-SAC', 0, 2),
    (23, '9780141439518', 'Classics',      'CLA-AUS', 0, 1),
    (24, '9780451524935', 'Classics',      'CLA-ORW', 0, 1),
    (25, '9780553380163', 'Science',       'SCI-HAW', 0, 1),
    (26, '9780553296983', 'History',       'HIS-FRA', 0, 2),
    (27, '9780345539434', 'Science',       'SCI-SAG', 0, 1),
    (28, '9780618249060', 'Nature',        'NAT-CAR', 0, 1),
    (29, '9780316322409', 'Biography',     'BIO-YOU', 0, 1),
    (30, '9781579128951', 'Science',       'SCI-GRA', 0, 1),
    (31, '9780062363596', 'History',       'HIS-SHE', 0, 1),
    (32, '9781426307041', 'Nature',        'NAT-HUG', 2, 0)
) v(ord, isbn13, section, code, preschool, primary_)
JOIN book b ON b.isbn13 = v.isbn13
CROSS JOIN LATERAL (VALUES (1, 'Preschool', v.preschool), (2, 'Primary', v.primary_)) per(lord, library, n)
JOIN library l ON l.name = per.library
CROSS JOIN LATERAL generate_series(1, per.n) g
ORDER BY v.ord, per.lord, g;

-- Activity helpers. Each step sets the clock and the actor the triggers record.

CREATE FUNCTION pg_temp.demo_student(student_email text) RETURNS bigint
LANGUAGE sql STABLE AS $$ SELECT id FROM users WHERE email = student_email $$;

-- The n-th copy, by id, of a book in a library.
CREATE FUNCTION pg_temp.demo_copy(isbn text, library_name text, n int) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT c.id FROM copy c JOIN book b ON b.id = c.book_id JOIN library l ON l.id = c.library_id
    WHERE b.isbn13 = isbn AND l.name = library_name
    ORDER BY c.id OFFSET n - 1 LIMIT 1
$$;

CREATE FUNCTION pg_temp.demo_lend(lent_copy bigint, student bigint, day_offset int, hour int, actor text)
RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    at timestamptz := pg_temp.demo_at(day_offset, hour);
    start_day date := current_setting('demo.today')::date + day_offset;
    loan_id bigint;
BEGIN
    PERFORM pg_temp.demo_act(at, actor);
    INSERT INTO borrowing (copy_id, user_id, status, start_date, end_date,
                           created_by, created_date, last_modified_by, last_modified_date)
    SELECT lent_copy, student, 'borrowed', start_day, start_day + l.borrowing_duration_days,
           actor, at, actor, at
    FROM copy c JOIN library l ON l.id = c.library_id
    WHERE c.id = lent_copy
    RETURNING id INTO loan_id;
    RETURN loan_id;
END;
$$;

-- An empty actor is the system, as for the nightly overdue run.
CREATE FUNCTION pg_temp.demo_set_loan(loan bigint, new_status text, day_offset int, hour int, actor text)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    at timestamptz := pg_temp.demo_at(day_offset, hour);
BEGIN
    PERFORM pg_temp.demo_act(at, actor);
    UPDATE borrowing
    SET status = new_status::borrowing_status,
        last_modified_by = coalesce(nullif(actor, ''), 'system'),
        last_modified_date = at
    WHERE id = loan;
END;
$$;

CREATE FUNCTION pg_temp.demo_place_hold(isbn text, library_name text, student bigint,
                                        day_offset int, hour int, actor text)
RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    at timestamptz := pg_temp.demo_at(day_offset, hour);
    hold_id bigint;
BEGIN
    PERFORM pg_temp.demo_act(at, actor);
    INSERT INTO hold (book_id, library_id, user_id, status,
                      created_by, created_date, last_modified_by, last_modified_date)
    SELECT b.id, l.id, student, 'pending', actor, at, actor, at
    FROM book b, library l
    WHERE b.isbn13 = isbn AND l.name = library_name
    RETURNING id INTO hold_id;
    RETURN hold_id;
END;
$$;

CREATE FUNCTION pg_temp.demo_promote_hold(hold_id bigint, set_aside bigint, day_offset int, hour int, actor text)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    at timestamptz := pg_temp.demo_at(day_offset, hour);
    start_day date := current_setting('demo.today')::date + day_offset;
BEGIN
    PERFORM pg_temp.demo_act(at, actor);
    UPDATE hold h
    SET status = 'active', copy_id = set_aside, start_date = start_day,
        end_date = start_day + l.pickup_window_days,
        last_modified_by = actor, last_modified_date = at
    FROM library l
    WHERE h.id = hold_id AND l.id = h.library_id;
END;
$$;

CREATE FUNCTION pg_temp.demo_set_hold(hold_id bigint, new_status text, day_offset int, hour int, actor text)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    at timestamptz := pg_temp.demo_at(day_offset, hour);
BEGIN
    PERFORM pg_temp.demo_act(at, actor);
    UPDATE hold
    SET status = new_status::hold_status,
        last_modified_by = coalesce(nullif(actor, ''), 'system'),
        last_modified_date = at
    WHERE id = hold_id;
END;
$$;

CREATE FUNCTION pg_temp.demo_set_copy_status(changed_copy bigint, new_status text, day_offset int, hour int, actor text)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    at timestamptz := pg_temp.demo_at(day_offset, hour);
BEGIN
    PERFORM pg_temp.demo_act(at, actor);
    UPDATE copy
    SET status = new_status::copy_status, last_modified_by = actor, last_modified_date = at
    WHERE id = changed_copy;
END;
$$;

-- Copies the situations below use: the returned-loan history leaves them alone from this day.
CREATE TEMP TABLE demo_reserved_copy ON COMMIT DROP AS
SELECT pg_temp.demo_copy(isbn, library, n) AS copy_id
FROM (VALUES
    ('9780618968633', 'Primary', 1),    -- The Hobbit: due today
    ('9780333710937', 'Preschool', 1),  -- The Gruffalo: due tomorrow
    ('9780439708180', 'Primary', 1),    -- Harry Potter: on time
    ('9780439708180', 'Primary', 3),    -- Harry Potter: deleted copy
    ('9780375869020', 'Primary', 1),    -- Wonder: on time
    ('9780439023528', 'Primary', 1),    -- The Hunger Games: on time, holds queue
    ('9780439023528', 'Primary', 2),    -- The Hunger Games: on time, holds queue
    ('9780399226908', 'Preschool', 1),  -- The Very Hungry Caterpillar: on time
    ('9780142410370', 'Primary', 1),    -- Matilda: on time
    ('9780553296983', 'Primary', 1),    -- The Diary of a Young Girl: on time
    ('9780440414803', 'Primary', 1),    -- Holes: started today
    ('9780064430173', 'Preschool', 1),  -- Goodnight Moon: started today
    ('9780142410318', 'Primary', 1),    -- Charlie and the Chocolate Factory: overdue
    ('9780060254926', 'Preschool', 1),  -- Where the Wild Things Are: overdue
    ('9780062316110', 'Primary', 1),    -- Sapiens: overdue
    ('9781426307041', 'Preschool', 1),  -- First Big Book of Animals: overdue
    ('9780393609394', 'Primary', 1),    -- Astrophysics: overdue
    ('9780060935467', 'Primary', 1),    -- To Kill a Mockingbird: to collect, ends today
    ('9780141439518', 'Primary', 1),    -- Pride and Prejudice: to collect, ends tomorrow
    ('9781400032716', 'Primary', 1),    -- The Curious Incident: fulfilled hold
    ('9780451524935', 'Primary', 1),    -- Nineteen Eighty-Four: expired hold
    ('9780618249060', 'Primary', 1),    -- Silent Spring: lost loan, cancelled hold
    ('9781846685323', 'Primary', 1),    -- Seventeen Equations: declared lost
    ('9781579128951', 'Primary', 1),    -- The Elements: damaged
    ('9780140177398', 'Primary', 1)     -- Of Mice and Men: deleted book
) v(isbn, library, n);

-- A year of returned loans, one start every other day and a second one every sixth day, so
-- that every calendar month holds several whatever the loading day. Popular books come up
-- more often. A few loans are returned late, going through overdue first.
DO $$
DECLARE
    reserved_until constant int := -75;
    weights constant jsonb := '{
        "9780439708180": 7, "9780618968633": 6, "9780142410318": 6, "9780142410370": 6,
        "9780375869020": 5, "9780439023528": 5, "9780399226908": 5, "9780333710937": 5,
        "9780440414803": 4, "9780060254926": 4, "9780064430173": 4, "9781426307041": 4,
        "9780553296983": 3, "9780064404990": 3, "9780064400558": 3, "9780062316110": 3,
        "9780002190916": 2, "9780393609394": 2, "9781400032716": 2, "9780141439518": 2,
        "9780062693662": 2, "9780140177398": 2, "9780060935467": 2, "9780451524935": 2,
        "9780316322409": 2, "9780062363596": 1, "9780553380163": 1, "9781501139154": 1,
        "9781846685323": 1, "9780345539434": 1, "9780618249060": 1, "9781579128951": 1}';
    librarians constant text[] := ARRAY['librarian@example.com', 'marta.ruiz@example.com',
                                        'oliver.grant@example.com'];
    pool bigint[];
    students bigint[];
    free_from jsonb := '{}';
    k int := 0;
    loans_today int;
    start_day int;
    due_day int;
    return_day int;
    late boolean;
    copy_id bigint;
    loan bigint;
    actor text;
    probe int;
BEGIN
    SELECT array_agg(b.id ORDER BY b.id, w)
    INTO pool
    FROM book b
    CROSS JOIN LATERAL generate_series(1, (weights ->> b.isbn13)::int) w;

    SELECT array_agg(id ORDER BY id) INTO students FROM users WHERE role = 'user';

    FOR start_day IN -400 .. -2 LOOP
        loans_today := CASE WHEN start_day % 2 = 0 THEN 1 ELSE 0 END
                     + CASE WHEN start_day % 6 = 0 THEN 1 ELSE 0 END;
        FOR j IN 1 .. loans_today LOOP
            k := k + 1;
            due_day := start_day + 14;
            late := k % 13 = 0 AND due_day + 2 <= -1;
            return_day := CASE WHEN late THEN due_day + 2 ELSE least(start_day + 3 + (k * 5) % 12, -1) END;

            copy_id := NULL;
            FOR probe IN 0 .. array_length(pool, 1) - 1 LOOP
                SELECT c.id INTO copy_id
                FROM copy c
                WHERE c.book_id = pool[1 + (k * 13 + probe) % array_length(pool, 1)]
                  AND coalesce((free_from ->> c.id::text)::int, -10000) <= start_day
                  AND (return_day < reserved_until
                       OR NOT EXISTS (SELECT 1 FROM demo_reserved_copy r WHERE r.copy_id = c.id))
                ORDER BY c.id
                LIMIT 1;
                EXIT WHEN copy_id IS NOT NULL;
            END LOOP;
            IF copy_id IS NULL THEN
                RAISE EXCEPTION 'demo dataset: no free copy for a loan starting on day %', start_day;
            END IF;

            actor := librarians[1 + k % 3];
            -- Every third loan goes to one of a handful of keen readers.
            loan := pg_temp.demo_lend(copy_id,
                                      students[1 + CASE WHEN k % 3 = 0 THEN (k * 5) % 7 * 6
                                                        ELSE ((k - k / 3) * 11) % array_length(students, 1) END],
                                      start_day, 9 + k % 5, actor);
            IF late THEN
                PERFORM pg_temp.demo_set_loan(loan, 'overdue', due_day + 1, 6, '');
            END IF;
            PERFORM pg_temp.demo_set_loan(loan, 'returned', return_day, 10 + k % 5, actor);
            free_from := free_from || jsonb_build_object(copy_id::text, return_day + 1);
        END LOOP;
    END LOOP;
END;
$$;

-- The situations a visitor finds on the loading day, in the order they happened.
DO $$
DECLARE
    lib constant text := 'librarian@example.com';
    marta constant text := 'marta.ruiz@example.com';
    loan bigint;
    hold_id bigint;
    r record;
BEGIN
    -- Nineteen Eighty-Four: a hold promoted when the copy came back, never collected.
    loan := pg_temp.demo_lend(pg_temp.demo_copy('9780451524935', 'Primary', 1),
                              pg_temp.demo_student('max.ward@example.com'), -70, 10, lib);
    hold_id := pg_temp.demo_place_hold('9780451524935', 'Primary',
                                       pg_temp.demo_student('george.parker@example.com'), -66, 11, lib);
    PERFORM pg_temp.demo_set_loan(loan, 'returned', -58, 10, lib);
    PERFORM pg_temp.demo_promote_hold(hold_id, pg_temp.demo_copy('9780451524935', 'Primary', 1), -58, 10, lib);
    PERFORM pg_temp.demo_set_hold(hold_id, 'expired', -50, 6, '');

    -- The Curious Incident: a hold collected by the student it waited for.
    loan := pg_temp.demo_lend(pg_temp.demo_copy('9781400032716', 'Primary', 1),
                              pg_temp.demo_student('tara.patel@example.com'), -60, 10, lib);
    hold_id := pg_temp.demo_place_hold('9781400032716', 'Primary',
                                       pg_temp.demo_student('ethan.phillips@example.com'), -55, 12, marta);
    PERFORM pg_temp.demo_set_loan(loan, 'returned', -48, 11, lib);
    PERFORM pg_temp.demo_promote_hold(hold_id, pg_temp.demo_copy('9781400032716', 'Primary', 1), -48, 11, lib);
    PERFORM pg_temp.demo_set_hold(hold_id, 'fulfilled', -45, 13, lib);
    loan := pg_temp.demo_lend(pg_temp.demo_copy('9781400032716', 'Primary', 1),
                              pg_temp.demo_student('ethan.phillips@example.com'), -45, 13, lib);
    PERFORM pg_temp.demo_set_loan(loan, 'returned', -33, 10, lib);

    -- Silent Spring: the only copy is lost while a student waits for it; the hold is cancelled.
    loan := pg_temp.demo_lend(pg_temp.demo_copy('9780618249060', 'Primary', 1),
                              pg_temp.demo_student('pablo.fernandez@example.com'), -40, 10, marta);
    hold_id := pg_temp.demo_place_hold('9780618249060', 'Primary',
                                       pg_temp.demo_student('katie.walker@example.com'), -30, 12, lib);
    PERFORM pg_temp.demo_set_loan(loan, 'overdue', -25, 6, '');
    PERFORM pg_temp.demo_set_loan(loan, 'lost', -6, 11, lib);
    PERFORM pg_temp.demo_set_hold(hold_id, 'cancelled', -6, 11, lib);

    PERFORM pg_temp.demo_set_copy_status(pg_temp.demo_copy('9781579128951', 'Primary', 1), 'damaged', -30, 15, lib);
    PERFORM pg_temp.demo_set_copy_status(pg_temp.demo_copy('9781846685323', 'Primary', 1), 'lost', -15, 15, marta);

    -- Overdue loans, marked by the nightly run the day after they fell due.
    FOR r IN
        SELECT * FROM (VALUES
            ('9780393609394', 'Primary',   'freya.campbell@example.com', -49),
            ('9781426307041', 'Preschool', 'leo.garcia@example.com',     -34),
            ('9780062316110', 'Primary',   'daniel.smith@example.com',   -26),
            ('9780060254926', 'Preschool', 'ruby.edwards@example.com',   -19),
            ('9780142410318', 'Primary',   'frank.brown@example.com',    -16)
        ) v(isbn, library, email, start_day)
    LOOP
        loan := pg_temp.demo_lend(pg_temp.demo_copy(r.isbn, r.library, 1),
                                  pg_temp.demo_student(r.email), r.start_day, 10, lib);
        PERFORM pg_temp.demo_set_loan(loan, 'overdue', r.start_day + 14 + 1, 6, '');
    END LOOP;

    -- To Kill a Mockingbird and Pride and Prejudice: copies back on the shelf for a waiting
    -- student, whose pickup window ends today and tomorrow.
    loan := pg_temp.demo_lend(pg_temp.demo_copy('9780060935467', 'Primary', 1),
                              pg_temp.demo_student('katie.walker@example.com'), -21, 10, lib);
    hold_id := pg_temp.demo_place_hold('9780060935467', 'Primary',
                                       pg_temp.demo_student('grace.taylor@example.com'), -15, 12, lib);
    PERFORM pg_temp.demo_set_loan(loan, 'returned', -7, 10, lib);
    PERFORM pg_temp.demo_promote_hold(hold_id, pg_temp.demo_copy('9780060935467', 'Primary', 1), -7, 10, lib);

    loan := pg_temp.demo_lend(pg_temp.demo_copy('9780141439518', 'Primary', 1),
                              pg_temp.demo_student('valentina.romero@example.com'), -19, 10, marta);
    hold_id := pg_temp.demo_place_hold('9780141439518', 'Primary',
                                       pg_temp.demo_student('adam.collins@example.com'), -14, 12, marta);
    PERFORM pg_temp.demo_set_loan(loan, 'returned', -6, 10, marta);
    PERFORM pg_temp.demo_promote_hold(hold_id, pg_temp.demo_copy('9780141439518', 'Primary', 1), -6, 10, marta);

    -- Loans in progress: due today, tomorrow and later, two of them started today.
    FOR r IN
        SELECT * FROM (VALUES
            ('9780618968633', 'Primary',   1, 'bob.johnson@example.com',    -14),
            ('9780333710937', 'Preschool', 1, 'emma.wilson@example.com',    -13),
            ('9780439708180', 'Primary',   1, 'henry.anderson@example.com', -10),
            ('9780439023528', 'Primary',   2, 'jack.evans@example.com',     -9),
            ('9780375869020', 'Primary',   1, 'noah.clarke@example.com',    -8),
            ('9780439023528', 'Primary',   1, 'olivia.hughes@example.com',  -5),
            ('9780399226908', 'Preschool', 1, 'clara.dupont@example.com',   -3),
            ('9780142410370', 'Primary',   1, 'mia.lopez@example.com',      -2),
            ('9780553296983', 'Primary',   1, 'zoe.bennett@example.com',    -1),
            ('9780440414803', 'Primary',   1, 'yusuf.ali@example.com',      0),
            ('9780064430173', 'Preschool', 1, 'kai.robinson@example.com',   0)
        ) v(isbn, library, n, email, start_day)
    LOOP
        PERFORM pg_temp.demo_lend(pg_temp.demo_copy(r.isbn, r.library, r.n),
                                  pg_temp.demo_student(r.email), r.start_day, 10, lib);
    END LOOP;

    -- The Hunger Games: both Primary copies are out, and two students queue for the next one.
    PERFORM pg_temp.demo_place_hold('9780439023528', 'Primary',
                                    pg_temp.demo_student('lily.cooper@example.com'), -4, 12, lib);
    PERFORM pg_temp.demo_place_hold('9780439023528', 'Primary',
                                    pg_temp.demo_student('umar.khan@example.com'), -2, 14, marta);

    -- Deletions, as the application writes them: a deleted book takes its copies with it,
    -- stamped with the very same deleted_at, which is how the archive tells them apart.
    PERFORM pg_temp.demo_act(pg_temp.demo_at(-20, 15), lib);
    UPDATE book SET deleted_at = pg_temp.demo_at(-20, 15),
                    last_modified_by = lib, last_modified_date = pg_temp.demo_at(-20, 15)
    WHERE isbn13 = '9780140177398';
    UPDATE copy SET deleted_at = pg_temp.demo_at(-20, 15),
                    last_modified_by = lib, last_modified_date = pg_temp.demo_at(-20, 15)
    WHERE book_id = (SELECT id FROM book WHERE isbn13 = '9780140177398');

    PERFORM pg_temp.demo_act(pg_temp.demo_at(-10, 15), lib);
    UPDATE copy SET deleted_at = pg_temp.demo_at(-10, 15),
                    last_modified_by = lib, last_modified_date = pg_temp.demo_at(-10, 15)
    WHERE id = pg_temp.demo_copy('9780439708180', 'Primary', 3);
END;
$$;

DROP TRIGGER trg_demo_dataset_clock ON lifecycle_event;
DROP FUNCTION demo_dataset_clock();

-- Cheap checks that fail the load rather than ship an incoherent demo.
DO $$
DECLARE
    bad text;
BEGIN
    SELECT string_agg(c.id::text, ', ') INTO bad
    FROM copy c
    WHERE c.status <> CASE
        WHEN EXISTS (SELECT 1 FROM borrowing b WHERE b.copy_id = c.id AND b.status IN ('borrowed', 'overdue'))
            THEN 'borrowed'
        WHEN EXISTS (SELECT 1 FROM hold h WHERE h.copy_id = c.id AND h.status = 'active')
            THEN 'on_hold'
        WHEN c.status IN ('damaged', 'lost') THEN c.status
        ELSE 'available' END::copy_status;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'demo dataset: copies whose status contradicts their loans and holds: %', bad;
    END IF;

    SELECT string_agg(b.id::text, ', ') INTO bad
    FROM borrowing b
    JOIN borrowing n ON n.copy_id = b.copy_id AND n.id <> b.id AND n.start_date >= b.start_date
    WHERE b.status IN ('returned', 'lost')
      AND n.created_date < b.last_modified_date
      AND n.created_date > b.created_date;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'demo dataset: loans that overlap another loan of the same copy: %', bad;
    END IF;

    SELECT string_agg(gap::text, ', ') INTO bad
    FROM (SELECT start_date - lag(start_date) OVER (ORDER BY start_date) AS gap
          FROM borrowing WHERE status = 'returned') gaps
    WHERE gap > 9;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'demo dataset: gaps of more than 9 days between returned loans: %', bad;
    END IF;
END;
$$;
