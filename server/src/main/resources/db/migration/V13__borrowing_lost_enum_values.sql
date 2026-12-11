-- A loan can end as lost, distinct from returned. The values are added alone in this file:
-- a value added by ADD VALUE cannot be used in the transaction that adds it, and Flyway runs
-- each migration in its own transaction. V14 is where the triggers start using them.

ALTER TYPE borrowing_status ADD VALUE 'lost';
ALTER TYPE lifecycle_event_type ADD VALUE 'lost' AFTER 'returned';
