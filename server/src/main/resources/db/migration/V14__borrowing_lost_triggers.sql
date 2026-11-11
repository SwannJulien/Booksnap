-- Marking a loan lost closes it, sends the copy to 'lost' and journals the loss.
--
-- The copy goes to 'lost' whatever it was before the loan, 'damaged' included
-- (pre_borrow_copy_status is deliberately ignored). The return branch now requires an
-- active loan: a lost loan moved to 'returned' would otherwise put the copy back on the shelf.

CREATE OR REPLACE FUNCTION public.fn_sync_copy_on_borrowing_update() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF NEW.status = 'returned' AND OLD.status IN ('borrowed', 'overdue') THEN
        IF NEW.pre_borrow_copy_status = 'damaged' THEN
            UPDATE copy SET status = 'damaged' WHERE id = NEW.copy_id;
        ELSIF EXISTS (SELECT 1 FROM hold WHERE copy_id = NEW.copy_id AND status = 'active') THEN
            UPDATE copy SET status = 'on_hold' WHERE id = NEW.copy_id;
        ELSE
            UPDATE copy SET status = 'available' WHERE id = NEW.copy_id;
        END IF;
    ELSIF NEW.status = 'lost' AND OLD.status IN ('borrowed', 'overdue') THEN
        UPDATE copy SET status = 'lost' WHERE id = NEW.copy_id;
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION fn_log_borrowing_event() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
DECLARE
    event lifecycle_event_type;
    c copy%ROWTYPE;
    u users%ROWTYPE;
    detail jsonb;
BEGIN
    IF TG_OP = 'INSERT' THEN
        event := 'borrowed';
    ELSIF NEW.status = 'overdue' AND OLD.status IS DISTINCT FROM 'overdue' THEN
        event := 'overdue';
    ELSIF NEW.status = 'returned' AND OLD.status IS DISTINCT FROM 'returned' THEN
        event := 'returned';
    ELSIF NEW.status = 'lost' AND OLD.status IS DISTINCT FROM 'lost' THEN
        event := 'lost';
    ELSE
        RETURN NULL;
    END IF;

    SELECT * INTO c FROM copy WHERE id = NEW.copy_id;
    SELECT * INTO u FROM users WHERE id = NEW.user_id;

    SELECT jsonb_build_object('title', b.title, 'identification_code', c.identification_code,
                              'start_date', NEW.start_date, 'due_date', NEW.end_date)
    INTO detail
    FROM book b WHERE b.id = c.book_id;

    IF event = 'returned' THEN
        detail := detail || jsonb_build_object('returned_at', now());
    ELSIF event = 'lost' THEN
        detail := detail || jsonb_build_object('lost_at', now());
    END IF;

    INSERT INTO lifecycle_event (
        type, actor, book_id, copy_id, library_id, borrowing_id,
        student_id, student_first_name, student_last_name, student_key_stage, student_house, detail)
    VALUES (
        event, fn_lifecycle_actor(), c.book_id, c.id, c.library_id, NEW.id,
        u.id, u.first_name, u.last_name, u.key_stage::text, u.house, detail);
    RETURN NULL;
END;
$$;
