package kg.bishkek.taxi.model;

import jakarta.persistence.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.LocalDateTime;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String phone;

    private String name;
    private String role; // PASSENGER или DRIVER
    private String carModel;
    private String carPlate;
    @JsonIgnore
    @Column(length = 180, name = "password_hash")
    private String passwordHash;
    @JsonIgnore
    @Column(length = 180, name = "pin_hash")
    private String pinHash;
    private Boolean driverEnabled = false;
    private Boolean driverOnline = false;
    private Boolean banned = false;
    @Column(name = "banned_until")
    private LocalDateTime bannedUntil;
    private Double driverRating = 5.0;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public String getCarModel() { return carModel; }
    public void setCarModel(String carModel) { this.carModel = carModel; }

    public String getCarPlate() { return carPlate; }
    public void setCarPlate(String carPlate) { this.carPlate = carPlate; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public String getPinHash() { return pinHash; }
    public void setPinHash(String pinHash) { this.pinHash = pinHash; }

    public boolean isDriverEnabled() { return Boolean.TRUE.equals(driverEnabled) || "DRIVER".equals(role); }
    public void setDriverEnabled(Boolean driverEnabled) { this.driverEnabled = driverEnabled; }

    public boolean isDriverOnline() { return Boolean.TRUE.equals(driverOnline); }
    public void setDriverOnline(Boolean driverOnline) { this.driverOnline = driverOnline; }

    public boolean isBanned() { return Boolean.TRUE.equals(banned); }
    public void setBanned(Boolean banned) { this.banned = banned; }
    public LocalDateTime getBannedUntil() { return bannedUntil; }
    public void setBannedUntil(LocalDateTime bannedUntil) { this.bannedUntil = bannedUntil; }

    public double getDriverRating() { return driverRating == null ? 5.0 : driverRating; }
    public void setDriverRating(Double driverRating) { this.driverRating = driverRating; }
}
