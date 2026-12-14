package net.booksnap.domain.dashboard.api.dto;

public record DashboardCountersResponse(
        long ownedCopies,
        long copiesOnTheShelf,
        long loansInProgress,
        long overdueLoans,
        long holdsInQueue,
        long holdsReadyForPickup) {
}
