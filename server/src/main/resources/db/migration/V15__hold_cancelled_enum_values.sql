-- A pending hold can be withdrawn, distinct from expired. The values are added alone in this file:
-- a value added by ADD VALUE cannot be used in the transaction that adds it, and Flyway runs
-- each migration in its own transaction. V16 is where the trigger starts using them.

ALTER TYPE hold_status ADD VALUE 'cancelled';
ALTER TYPE lifecycle_event_type ADD VALUE 'hold_cancelled' AFTER 'hold_fulfilled';
