package kg.bishkek.taxi.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "taxi_orders")
public class TaxiOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String passengerName;
    private String passengerPhone;
    private String driverName;
    private String driverPhone;
    private String driverCarModel;
    private String driverCarPlate;

    private String fromAddress;
    private String fromZone;
    private double fromLat;
    private double fromLng;

    private String toAddress;
    private String toZone;
    private String zoneDirection;
    private double toLat;
    private double toLng;

    private double distanceKm;
    private int priceSom;
    private String tariff;
    private String tripType = "CITY";
    private String bookingFormat = "STANDARD";
    private Integer seatCount = 1;
    private String vehicleType = "CAR";
    private String cargoCapacity;
    private Boolean cargoLoader = false;

    private Double driverLat;
    private Double driverLng;
    private String driverLocationName;
    private String driverLocationSource;
    private LocalDateTime driverLocationUpdatedAt;
    private Integer estimatedPickupMinutes;
    private LocalDateTime arrivedAt;
    private Integer waitingCharge = 0;
    private Long tripStartedAtEpochMs;
    private Integer passengerDriverRating;
    @Column(length = 500)
    private String passengerDriverRatingTags;
    @Column(length = 500)
    private String passengerDriverRatingComment;
    private LocalDateTime passengerDriverRatedAt;
    private Double driverRating;
    private Long driverRatingCount = 0L;
    @Column(precision = 12, scale = 2)
    private BigDecimal commissionAmount;

    @Enumerated(EnumType.STRING)
    private OrderStatus status = OrderStatus.SEARCHING;

    @Column(length = 500)
    private String cancelReason;
    @Column(length = 16)
    private String cancelledBy;

    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getPassengerName() {
        return passengerName;
    }

    public void setPassengerName(String passengerName) {
        this.passengerName = passengerName;
    }

    public String getPassengerPhone() {
        return passengerPhone;
    }

    public void setPassengerPhone(String passengerPhone) {
        this.passengerPhone = passengerPhone;
    }

    public String getDriverName() {
        return driverName;
    }

    public void setDriverName(String driverName) {
        this.driverName = driverName;
    }

    public String getDriverPhone() {
        return driverPhone;
    }

    public void setDriverPhone(String driverPhone) {
        this.driverPhone = driverPhone;
    }

    public String getDriverCarModel() { return driverCarModel; }
    public void setDriverCarModel(String driverCarModel) { this.driverCarModel = driverCarModel; }
    public String getDriverCarPlate() { return driverCarPlate; }
    public void setDriverCarPlate(String driverCarPlate) { this.driverCarPlate = driverCarPlate; }

    public String getFromAddress() {
        return fromAddress;
    }

    public void setFromAddress(String fromAddress) {
        this.fromAddress = fromAddress;
    }

    public String getFromZone() { return fromZone; }
    public void setFromZone(String fromZone) { this.fromZone = fromZone; }

    public double getFromLat() {
        return fromLat;
    }

    public void setFromLat(double fromLat) {
        this.fromLat = fromLat;
    }

    public double getFromLng() {
        return fromLng;
    }

    public void setFromLng(double fromLng) {
        this.fromLng = fromLng;
    }

    public String getToAddress() {
        return toAddress;
    }

    public void setToAddress(String toAddress) {
        this.toAddress = toAddress;
    }

    public String getToZone() { return toZone; }
    public void setToZone(String toZone) { this.toZone = toZone; }
    public String getZoneDirection() { return zoneDirection; }
    public void setZoneDirection(String zoneDirection) { this.zoneDirection = zoneDirection; }

    public double getToLat() {
        return toLat;
    }

    public void setToLat(double toLat) {
        this.toLat = toLat;
    }

    public double getToLng() {
        return toLng;
    }

    public void setToLng(double toLng) {
        this.toLng = toLng;
    }

    public double getDistanceKm() {
        return distanceKm;
    }

    public void setDistanceKm(double distanceKm) {
        this.distanceKm = distanceKm;
    }

    public int getPriceSom() {
        return priceSom;
    }

    public void setPriceSom(int priceSom) {
        this.priceSom = priceSom;
    }

    public String getTariff() {
        return tariff;
    }

    public void setTariff(String tariff) {
        this.tariff = tariff;
    }

    public String getTripType() { return tripType; }
    public void setTripType(String tripType) { this.tripType = tripType; }
    public String getBookingFormat() { return bookingFormat; }
    public void setBookingFormat(String bookingFormat) { this.bookingFormat = bookingFormat; }
    public int getSeatCount() { return seatCount == null ? 1 : seatCount; }
    public void setSeatCount(int seatCount) { this.seatCount = seatCount; }
    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }
    public String getCargoCapacity() { return cargoCapacity; }
    public void setCargoCapacity(String cargoCapacity) { this.cargoCapacity = cargoCapacity; }
    public boolean isCargoLoader() { return Boolean.TRUE.equals(cargoLoader); }
    public void setCargoLoader(boolean cargoLoader) { this.cargoLoader = cargoLoader; }

    public Double getDriverLat() {
        return driverLat;
    }

    public void setDriverLat(Double driverLat) {
        this.driverLat = driverLat;
    }

    public Double getDriverLng() {
        return driverLng;
    }

    public void setDriverLng(Double driverLng) {
        this.driverLng = driverLng;
    }

    public String getDriverLocationName() { return driverLocationName; }
    public void setDriverLocationName(String driverLocationName) { this.driverLocationName = driverLocationName; }
    public String getDriverLocationSource() { return driverLocationSource; }
    public void setDriverLocationSource(String driverLocationSource) { this.driverLocationSource = driverLocationSource; }
    public LocalDateTime getDriverLocationUpdatedAt() { return driverLocationUpdatedAt; }
    public void setDriverLocationUpdatedAt(LocalDateTime driverLocationUpdatedAt) { this.driverLocationUpdatedAt = driverLocationUpdatedAt; }
    public Integer getEstimatedPickupMinutes() { return estimatedPickupMinutes; }
    public void setEstimatedPickupMinutes(Integer estimatedPickupMinutes) { this.estimatedPickupMinutes = estimatedPickupMinutes; }
    public LocalDateTime getArrivedAt() { return arrivedAt; }
    public void setArrivedAt(LocalDateTime arrivedAt) { this.arrivedAt = arrivedAt; }
    public int getWaitingCharge() { return waitingCharge == null ? 0 : waitingCharge; }
    public void setWaitingCharge(int waitingCharge) { this.waitingCharge = waitingCharge; }
    public Long getTripStartedAtEpochMs() { return tripStartedAtEpochMs; }
    public void setTripStartedAtEpochMs(Long tripStartedAtEpochMs) { this.tripStartedAtEpochMs = tripStartedAtEpochMs; }
    public Integer getPassengerDriverRating() { return passengerDriverRating; }
    public void setPassengerDriverRating(Integer passengerDriverRating) { this.passengerDriverRating = passengerDriverRating; }
    public String getPassengerDriverRatingTags() { return passengerDriverRatingTags; }
    public void setPassengerDriverRatingTags(String passengerDriverRatingTags) { this.passengerDriverRatingTags = passengerDriverRatingTags; }
    public String getPassengerDriverRatingComment() { return passengerDriverRatingComment; }
    public void setPassengerDriverRatingComment(String passengerDriverRatingComment) { this.passengerDriverRatingComment = passengerDriverRatingComment; }
    public LocalDateTime getPassengerDriverRatedAt() { return passengerDriverRatedAt; }
    public void setPassengerDriverRatedAt(LocalDateTime passengerDriverRatedAt) { this.passengerDriverRatedAt = passengerDriverRatedAt; }
    public Double getDriverRating() { return driverRating; }
    public void setDriverRating(Double driverRating) { this.driverRating = driverRating; }
    public long getDriverRatingCount() { return driverRatingCount == null ? 0 : driverRatingCount; }
    public void setDriverRatingCount(long driverRatingCount) { this.driverRatingCount = driverRatingCount; }
    public BigDecimal getCommissionAmount() { return commissionAmount; }
    public void setCommissionAmount(BigDecimal commissionAmount) { this.commissionAmount = commissionAmount; }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public String getCancelReason() { return cancelReason; }
    public void setCancelReason(String cancelReason) { this.cancelReason = cancelReason; }
    public String getCancelledBy() { return cancelledBy; }
    public void setCancelledBy(String cancelledBy) { this.cancelledBy = cancelledBy; }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
