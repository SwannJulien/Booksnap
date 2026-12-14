package net.booksnap.domain.copy;

import java.util.Arrays;
import java.util.List;

public enum Status {
    available,
    borrowed,
    on_hold,
    lost,
    damaged,
    removed;

    public static final List<Status> OWNED = List.of(available, borrowed, on_hold, damaged);

    public static final List<Status> ON_THE_SHELF = Arrays.stream(values()).filter(Status::isBorrowable).toList();

    public boolean isBorrowable() {
        return this == available || this == damaged;
    }

    public boolean allowsManualChangeTo(Status target) {
        return (this == available && target == lost) || (this == lost && target == available);
    }
}
