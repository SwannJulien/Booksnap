CREATE OR REPLACE FUNCTION fn_log_hold_event() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
DECLARE
    event lifecycle_event_type;
    c copy%ROWTYPE;
    u users%ROWTYPE;
    detail jsonb;
BEGIN
    IF TG_OP = 'INSERT' THEN
        event := 'hold_placed';
    ELSIF NEW.status IS DISTINCT FROM OLD.status THEN
        event := CASE NEW.status
            WHEN 'active' THEN 'hold_promoted'::lifecycle_event_type
            WHEN 'expired' THEN 'hold_expired'::lifecycle_event_type
            WHEN 'fulfilled' THEN 'hold_fulfilled'::lifecycle_event_type
            WHEN 'cancelled' THEN 'hold_cancelled'::lifecycle_event_type
        END;
    END IF;

    IF event IS NULL THEN
        RETURN NULL;
    END IF;

    IF NEW.copy_id IS NOT NULL THEN
        SELECT * INTO c FROM copy WHERE id = NEW.copy_id;
    END IF;
    SELECT * INTO u FROM users WHERE id = NEW.user_id;

    SELECT jsonb_strip_nulls(jsonb_build_object(
        'title', b.title, 'identification_code', c.identification_code,
        'start_date', NEW.start_date, 'end_date', NEW.end_date))
    INTO detail
    FROM book b WHERE b.id = NEW.book_id;

    INSERT INTO lifecycle_event (
        type, actor, book_id, copy_id, library_id, hold_id,
        student_id, student_first_name, student_last_name, student_key_stage, student_house, detail)
    VALUES (
        event, fn_lifecycle_actor(), NEW.book_id, NEW.copy_id, NEW.library_id, NEW.id,
        u.id, u.first_name, u.last_name, u.key_stage::text, u.house, detail);
    RETURN NULL;
END;
$$;
