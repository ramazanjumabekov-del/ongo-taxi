package kg.bishkek.taxi.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "driver_profiles")
public class DriverAccountProfile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false, unique = true)
    private User account;

    private String driverName;
    private String region;
    private String carPlate;
    private String carMake;
    private String carModel;
    private Integer carYear;
    private Boolean online = false;
    private Double rating = 5.0;
    private Long ratingCount = 0L;
    private Double locationLat;
    private Double locationLng;
    private String locationName;
    private String shiftVehicleType = "CAR";
    private String shiftCargoCapacity;
    @Column(precision = 12, scale = 2)
    private BigDecimal commissionDebt = BigDecimal.ZERO;
    private LocalDateTime debtStartedAt;

    public Long getId() { return id; }
    public User getAccount() { return account; }
    public void setAccount(User account) { this.account = account; }
    public String getDriverName() { return driverName; }
    public void setDriverName(String driverName) { this.driverName = driverName; }
    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }
    public String getCarPlate() { return carPlate; }
    public void setCarPlate(String carPlate) { this.carPlate = carPlate; }
    public String getCarMake() { return carMake; }
    public void setCarMake(String carMake) { this.carMake = carMake; }
    public String getCarModel() { return carModel; }
    public void setCarModel(String carModel) { this.carModel = carModel; }
    public Integer getCarYear() { return carYear; }
    public void setCarYear(Integer carYear) { this.carYear = carYear; }
    public boolean isOnline() { return Boolean.TRUE.equals(online); }
    public void setOnline(Boolean online) { this.online = online; }
    public double getRating() { return rating == null ? 5.0 : rating; }
    public void setRating(Double rating) { this.rating = rating; }
    public long getRatingCount() { return ratingCount == null ? 0 : ratingCount; }
    public void setRatingCount(long ratingCount) { this.ratingCount = ratingCount; }
    public Double getLocationLat() { return locationLat; }
    public void setLocationLat(Double locationLat) { this.locationLat = locationLat; }
    public Double getLocationLng() { return locationLng; }
    public void setLocationLng(Double locationLng) { this.locationLng = locationLng; }
    public String getLocationName() { return locationName; }
    public void setLocationName(String locationName) { this.locationName = locationName; }
    public String getShiftVehicleType() { return shiftVehicleType == null ? "CAR" : shiftVehicleType; }
    public void setShiftVehicleType(String shiftVehicleType) { this.shiftVehicleType = shiftVehicleType; }
    public String getShiftCargoCapacity() { return shiftCargoCapacity; }
    public void setShiftCargoCapacity(String shiftCargoCapacity) { this.shiftCargoCapacity = shiftCargoCapacity; }
    public BigDecimal getCommissionDebt() { return commissionDebt == null ? BigDecimal.ZERO : commissionDebt; }
    public void setCommissionDebt(BigDecimal commissionDebt) { this.commissionDebt = commissionDebt; }
    public LocalDateTime getDebtStartedAt() { return debtStartedAt; }
    public void setDebtStartedAt(LocalDateTime debtStartedAt) { this.debtStartedAt = debtStartedAt; }
}
