package kg.bishkek.taxi.model;

public enum OrderStatus {
    SEARCHING,
    ACCEPTED,
    ARRIVED,
    IN_PROGRESS,
    // Kept for orders created before the explicit arrival/start flow.
    ON_THE_WAY,
    COMPLETED,
    CANCELLED
}
