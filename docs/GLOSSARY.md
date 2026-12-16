# BookSnap

Vocabulary of the school library app: the words the specifications, plans and
code reviews use, each with one meaning.

## Language

### Libraries

**Library**:
One site of the school that uses BookSnap. A library owns copies, holds,
students and librarians; it does not own books — a book is one record shared by
every library, and "a library's books" are the books with at least one copy
there.
_Avoid_: site, branch, school
_In code_: `library`

**Copy**:
One physical exemplar of a book. Every copy belongs to exactly one library; a
book itself belongs to none.
_Avoid_: item, exemplar, "the library's book" (when one copy is meant)
_In code_: `copy`

### Catalogue

**Cover**:
The image shown for a book. A cover belongs to an ISBN, not to a book record:
books that share an ISBN show the same cover.
_Avoid_: thumbnail, picture, jacket
_In code_: `cover` (keyed by `isbn`)

**ISBN lookup**:
Fetching a book's details and its cover from Open Library by its ISBN, to fill
in the add-book form.
_Avoid_: search (that is the catalogue search), scan (that is how the ISBN is
read from the barcode)
_In code_: `fetchByIsbn`

### Lending

**Loan**:
One copy lent to one student, from the day it is lent to the day it is
returned.
_Avoid_: checkout, emprunt (in English text)
_In code_: `borrowing`

**Lost loan**:
A loan closed because its copy will not come back, instead of being returned.
_Avoid_: returned as lost, lost return
_In code_: `borrowing.status` `lost`; journal event `lost`

**Loan in progress**:
A loan that is not over yet, on time or late.
_Avoid_: active loan, open loan, current borrowing
_In code_: `borrowing.status` `borrowed` or `overdue`

**Overdue loan**:
A loan in progress whose due date has passed.
_Avoid_: late loan, late borrowing, retard (in English text)
_In code_: `borrowing.status` `overdue`; shown as "Late" in the Borrowings filters

**Hold**:
A student's place in the queue for a book — not for one particular copy — at
one library: the library of the copy it was placed from.
_Avoid_: reservation, booking
_In code_: `hold`

**Cancelled hold**:
A hold withdrawn before it was served, by the library or by its student. Unlike an
expired hold, nobody failed to act: the hold was ended on purpose.
_Avoid_: expired (that is a pickup window running out, or the account being deactivated), deleted hold
_In code_: `hold.status` `cancelled`

**Borrowing duration**:
The number of days a library lends a copy for; it sets a loan's due date.
_Avoid_: loan period, lending time
_In code_: `library.borrowing_duration_days` / `Library.borrowingDurationDays`

**Pickup window**:
The number of days a copy set aside for a hold is kept for its student before
the hold expires.
_Avoid_: collection window, hold duration
_In code_: `library.pickup_window_days` / `Library.pickupWindowDays`

**Loan rules**:
A library's borrowing duration and pickup window, taken together.
_Avoid_: lending policy, parameters, global settings

### Lifecycle journal

**History**:
The ordered list of lifecycle journal events about one book, its copies'
included, or about one copy, oldest first.
_Avoid_: timeline, chronologie (in French documents, say _historique_)
_In code_: `history`

**Archive**:
The two lists of what has been deleted: deleted books, and copies deleted on
their own (not carried away by the deletion of their book).
_Avoid_: trash, recycle bin
_In code_: `archive`

### Accounts

**Account**:
One person known to BookSnap — a student or a staff member — whether or not they
can sign in. The account is the person; a password is one way of proving to be
them, attached to the account.
_Avoid_: user (in prose, when the person is meant), login, profile
_In code_: `users` / `User`; the means of signing in is `auth_identity`

**Student**:
An account whose role is `user`: someone who borrows, never administers.
_Avoid_: user, member, pupil, élève (in English text)
_In code_: `Role.user`

**Staff member**:
An account whose role is `librarian` or `admin`.
_Avoid_: personnel, employee, staff user

**Role**:
What an account may administer: student, librarian or admin. One per account,
school-wide.
_In code_: `users.role` (`user`, `librarian`, `admin`)

**House**:
The school house a student belongs to, independent of their key stage. Houses
compete with one another; staff members have none.
_Avoid_: team, group
_In code_: `users.house` (free text)

**Key stage**:
The stage of schooling a student is in: Pre-school, then KS-1 to KS-5.
_Avoid_: year group, grade, level
_In code_: `KeyStage` (`pre_school`, `ks_1` … `ks_5`), `users.key_stage`

**Deactivated account**:
An account that can no longer sign in and is no longer offered for new loans,
but keeps its whole history. The opposite is an _active_ account.
_Avoid_: disabled, suspended (suspension is a different, dated state), archived
_In code_: `users.is_active = false`

**Unused account**:
An account that has never signed in and has no loan, hold or notification — in
practice, one created by mistake.
_Avoid_: blank account, empty account, compte vierge (in English text)

**Temporary password**:
The password generated for a staff member when their account is created, to be
replaced by its owner.
_Avoid_: initial password, one-time password (it is not single-use)

### Settings

**Settings section**:
A titled block of the Settings page that groups what one kind of thing can be
configured, such as _Libraries_.
_Avoid_: sub-menu, tab, panel
_In code_: `library-section-bks` for _Libraries_

### Dashboard

**Dashboard**:
The home page as staff members see it: the state of the libraries right now,
the overdue loans, and the statistics of a period. Students do not have one.
_Avoid_: overview (except as its on-screen title), analytics, home (when the dashboard is meant)

**Statistics period**:
The stretch of time the dashboard's statistics count loans over: this week,
this month, this quarter or this school year, each running up to today.
_Avoid_: range, timeframe, window (a pickup window is something else)

**School year**:
The year of schooling that starts on 1 September and runs to the next
1 September.
_Avoid_: academic year, année scolaire (in English text), year (alone)


### Demo

**Demo mode**:
The way a BookSnap instance runs when it is the public demonstration, shared by
visitors who do not know one another, rather than a school's library.
_Avoid_: demo profile, sandbox, showcase mode
_In code_: `booksnap.demo.enabled`

**Demo account**:
One of the two staff accounts, an administrator and a librarian, whose
credentials the sign-in screen shows in demo mode. An account a visitor creates
is not one.
_Avoid_: test account (the end-to-end accounts are those), guest account, public account

**Demo dataset**:
The fixtures a development or demo database is filled with, written relative to
the day they are loaded on, so that they show the same situations whatever that
day is. The end-to-end fixtures are a different set.
_Avoid_: seed (that is the end-to-end set), sample data, dev fixtures

**Reset**:
Emptying a database's business data and loading the demo dataset again, keeping
the schema and its migration history.
_Avoid_: reseed, wipe, refresh
