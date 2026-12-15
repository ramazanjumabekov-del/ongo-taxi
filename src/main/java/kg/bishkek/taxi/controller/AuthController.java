package kg.bishkek.taxi.controller;

import kg.bishkek.taxi.model.DriverAccountProfile;
import kg.bishkek.taxi.model.OrderStatus;
import kg.bishkek.taxi.model.PassengerAccountProfile;
import kg.bishkek.taxi.model.User;
import kg.bishkek.taxi.repository.DriverProfileRepository;
import kg.bishkek.taxi.repository.OrderRepository;
import kg.bishkek.taxi.repository.PassengerProfileRepository;
import kg.bishkek.taxi.repository.UserRepository;
import kg.bishkek.taxi.service.CommissionService;
import kg.bishkek.taxi.service.AccountManagementService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.security.SecureRandom;
import java.security.MessageDigest;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

@RestController
@RequestMapping("/api/auth")
@CrossOrigin(origins = "*")
public class AuthController {

    private static final int HASH_ITERATIONS = 120_000;
    private static final int HASH_BITS = 256;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String INVALID_CREDENTIALS = "Неверный номер телефона, пароль или код";

    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final PassengerProfileRepository passengerProfileRepository;
    private final DriverProfileRepository driverProfileRepository;
    private final AccountManagementService accountManagementService;

    public AuthController(UserRepository userRepository, OrderRepository orderRepository,
                          PassengerProfileRepository passengerProfileRepository,
                          DriverProfileRepository driverProfileRepository,
                          AccountManagementService accountManagementService) {
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.passengerProfileRepository = passengerProfileRepository;
        this.driverProfileRepository = driverProfileRepository;
        this.accountManagementService = accountManagementService;
    }

    /** Authenticates an existing account. Login never creates accounts. */
    @PostMapping("/login")
    @Transactional
    public ResponseEntity<?> login(@RequestBody Map<String, String> payload) {
        String phone = clean(payload.get("phone"));
        String password = payload.getOrDefault("password", "");
        String pin = payload.getOrDefault("pin", "");
        if (phone.isBlank() || password.isBlank() || pin.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", INVALID_CREDENTIALS));
        }
        String requestedRole = clean(payload.getOrDefault("role", "PASSENGER")).toUpperCase();
        if (!requestedRole.equals("PASSENGER") && !requestedRole.equals("DRIVER")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Неизвестный режим"));
        }
        User user = userRepository.findByPhone(phone).orElse(null);
        if (user == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", INVALID_CREDENTIALS));
        String banMessage = accountManagementService.activeBanMessage(user);
        if (banMessage != null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(accountManagementService.activeBanResponse(user, banMessage));
        }
        if (user.getPasswordHash() == null || user.getPinHash() == null) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                    "code", "REGISTRATION_REQUIRED",
                    "error", "Завершите регистрацию: задайте пароль и 4-значный PIN-код"
            ));
        }
        if (!matches(password, user.getPasswordHash()) || !matches(pin, user.getPinHash())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", INVALID_CREDENTIALS));
        }
        String name = clean(payload.get("name"));
        if (!name.isBlank() && (user.getName() == null || user.getName().isBlank())) user.setName(name);
        final User account = user;

        PassengerAccountProfile passengerProfile = passengerProfileRepository.findByAccountPhone(phone)
                .orElseGet(() -> {
                    PassengerAccountProfile profile = new PassengerAccountProfile();
                    profile.setAccount(account);
                    profile.setPassengerName(account.getName() == null || account.getName().isBlank() ? "Пассажир" : account.getName());
                    return profile;
                });
        if (!name.isBlank()) passengerProfile.setPassengerName(name);
        passengerProfileRepository.save(passengerProfile);

        if (requestedRole.equals("DRIVER")) {
            String legacyCarModel = clean(payload.get("carModel"));
            String carPlate = clean(payload.get("carPlate"));
            String carMake = clean(payload.get("carMake"));
            String carModelName = clean(payload.get("carModelName"));
            Integer carYear = parseYear(payload.get("carYear"));
            String region = clean(payload.get("region"));
            DriverAccountProfile profile = driverProfileRepository.findByAccountPhone(phone)
                    .orElseGet(() -> migrateLegacyDriverProfile(account));

            // Older clients send carModel and carPlate; keep accepting that API shape.
            if (!carPlate.isBlank() && (!legacyCarModel.isBlank() || (!carMake.isBlank() && !carModelName.isBlank()))) {
                profile.setAccount(account);
                profile.setDriverName(name.isBlank() ? account.getName() : name);
                profile.setRegion(region.isBlank() ? extractRegion(carPlate) : region);
                profile.setCarPlate(carPlate);
                profile.setCarMake(carMake);
                profile.setCarModel(carModelName.isBlank() ? legacyCarModel : carModelName);
                if (carYear != null) profile.setCarYear(carYear);
                profile = driverProfileRepository.save(profile);
                account.setCarModel(legacyCarModel.isBlank()
                        ? carMake + " " + carModelName + (carYear == null ? "" : " · " + carYear)
                        : legacyCarModel);
                account.setCarPlate(carPlate);
                account.setDriverEnabled(true);
                account.setRole("DRIVER");
                userRepository.save(account);
            } else if (!isComplete(profile)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Заполните данные автомобиля и госномер"));
            }
        }
        return ResponseEntity.ok(account);
    }

    /** Creates a passenger account, or completes credential setup for a legacy account. */
    @PostMapping("/register")
    @Transactional
    public ResponseEntity<?> register(@RequestBody Map<String, String> payload) {
        String phone = clean(payload.get("phone"));
        String name = clean(payload.get("name"));
        String password = payload.getOrDefault("password", "");
        String pin = payload.getOrDefault("pin", "");
        ResponseEntity<?> validation = validateCredentials(phone, name, password, pin);
        if (validation != null) return validation;

        User user = userRepository.findByPhone(phone).orElse(null);
        String banMessage = user == null ? null : accountManagementService.activeBanMessage(user);
        if (banMessage != null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(accountManagementService.activeBanResponse(user, banMessage));
        }
        if (user != null && user.getPasswordHash() != null && user.getPinHash() != null) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Аккаунт уже существует. Войдите с паролем и PIN-кодом."));
        }
        if (user == null) {
            user = new User();
            user.setPhone(phone);
            user.setRole("PASSENGER");
        }
        user.setName(name);
        user.setPasswordHash(hash(password));
        user.setPinHash(hash(pin));
        user = userRepository.save(user);

        User account = user;
        PassengerAccountProfile profile = passengerProfileRepository.findByAccountPhone(phone).orElseGet(() -> {
            PassengerAccountProfile created = new PassengerAccountProfile();
            created.setAccount(account);
            return created;
        });
        profile.setPassengerName(name);
        passengerProfileRepository.save(profile);
        return ResponseEntity.status(HttpStatus.CREATED).body(user);
    }

    private ResponseEntity<?> validateCredentials(String phone, String name, String password, String pin) {
        if (phone.isBlank() || name.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Укажите имя и номер телефона"));
        }
        if (password.length() < 4) {
            return ResponseEntity.badRequest().body(Map.of("error", "Пароль должен содержать минимум 4 символа"));
        }
        if (!pin.matches("[0-9]{4}")) {
            return ResponseEntity.badRequest().body(Map.of("error", "PIN-код должен состоять из 4 цифр"));
        }
        return null;
    }

    private String hash(String value) {
        byte[] salt = new byte[16];
        SECURE_RANDOM.nextBytes(salt);
        byte[] derived = derive(value, salt, HASH_ITERATIONS);
        return "pbkdf2$" + HASH_ITERATIONS + "$" + Base64.getEncoder().withoutPadding().encodeToString(salt)
                + "$" + Base64.getEncoder().withoutPadding().encodeToString(derived);
    }

    private boolean matches(String value, String stored) {
        try {
            String[] parts = stored.split("\\$");
            if (parts.length != 4 || !parts[0].equals("pbkdf2")) return false;
            int iterations = Integer.parseInt(parts[1]);
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            return MessageDigest.isEqual(expected, derive(value, salt, iterations));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private byte[] derive(String value, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(value.toCharArray(), salt, iterations, HASH_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось проверить учётные данные", e);
        } finally {
            spec.clearPassword();
        }
    }

    @PostMapping("/verify-password")
    public ResponseEntity<?> verifyAccountPassword(@RequestBody Map<String, String> payload) {
        String phone = clean(payload.get("phone"));
        String password = payload.getOrDefault("password", "");
        User user = phone.isBlank() ? null : userRepository.findByPhone(phone).orElse(null);
        if (user == null || user.getPasswordHash() == null || !matches(password, user.getPasswordHash())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Неверный пароль"));
        }
        return ResponseEntity.ok(Map.of("verified", true));
    }

    @DeleteMapping("/account")
    @Transactional
    public ResponseEntity<?> deleteOwnAccount(@RequestBody Map<String, String> payload) {
        String phone = clean(payload.get("phone"));
        String password = payload.getOrDefault("password", "");
        User user = phone.isBlank() ? null : userRepository.findByPhone(phone).orElse(null);
        if (user == null || user.getPasswordHash() == null || !matches(password, user.getPasswordHash())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Неверный пароль"));
        }
        if (accountManagementService.hasActiveOrders(phone)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Нельзя удалить аккаунт до завершения или отмены активной поездки"));
        }
        accountManagementService.deleteAccount(user);
        return ResponseEntity.ok(Map.of("deleted", true));
    }

    @GetMapping("/driver/profile")
    @Transactional
    public ResponseEntity<?> getDriverProfile(@RequestParam("phone") String phone) {
        String cleanPhone = clean(phone);
        User user = userRepository.findByPhone(cleanPhone).orElse(null);
        if (user == null || !user.isDriverEnabled()) return ResponseEntity.notFound().build();
        String banMessage = accountManagementService.activeBanMessage(user);
        if (banMessage != null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(accountManagementService.activeBanResponse(user, banMessage));
        }
        DriverAccountProfile profile = findOrMigrateDriverProfile(user);
        if (!isComplete(profile)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(toDriverProfile(profile));
    }

    @GetMapping("/account/status")
    @Transactional
    public ResponseEntity<?> getAccountStatus(@RequestParam("phone") String phone) {
        User user = userRepository.findByPhone(clean(phone)).orElse(null);
        if (user == null) return ResponseEntity.notFound().build();
        String banMessage = accountManagementService.activeBanMessage(user);
        if (banMessage != null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(accountManagementService.activeBanResponse(user, banMessage));
        }
        return ResponseEntity.ok(accountManagementService.banStatus(user));
    }

    @PostMapping("/driver/status")
    @Transactional
    public ResponseEntity<?> setDriverStatus(@RequestBody Map<String, String> payload) {
        String phone = clean(payload.get("phone"));
        String onlineValue = payload.get("online");
        if (phone.isBlank() || onlineValue == null
                || (!onlineValue.equalsIgnoreCase("true") && !onlineValue.equalsIgnoreCase("false"))) {
            return ResponseEntity.badRequest().body(Map.of("error", "Укажите телефон и статус водителя"));
        }
        boolean online = Boolean.parseBoolean(onlineValue);
        User account = userRepository.findByPhone(phone).orElse(null);
        if (account == null || !account.isDriverEnabled()) return ResponseEntity.notFound().build();
        String banMessage = accountManagementService.activeBanMessage(account);
        if (online && banMessage != null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(accountManagementService.activeBanResponse(account, banMessage));
        }
        Double locationLat = parseCoordinate(payload.get("locationLat"), -90, 90);
        Double locationLng = parseCoordinate(payload.get("locationLng"), -180, 180);
        String locationName = clean(payload.get("locationName"));
        String requestedVehicleType = clean(payload.get("vehicleType")).toUpperCase();
        final String shiftVehicleType = List.of("CAR", "MINIVAN", "TRUCK").contains(requestedVehicleType)
                ? requestedVehicleType : "CAR";
        String shiftCargoCapacity = clean(payload.get("cargoCapacity"));
        if (online && shiftVehicleType.equals("TRUCK")
                && !List.of("500 кг", "1 т", "1.5 т", "2 т", "3 т").contains(shiftCargoCapacity)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Выберите грузоподъёмность грузового автомобиля"));
        }
        if (online && (locationLat == null || locationLng == null || locationName.isBlank())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Отметьте текущую точку на карте и укажите её название перед выходом на линию"));
        }
        if (!online && !orderRepository.findByDriverPhoneAndStatusInOrderByCreatedAtDesc(phone,
                List.of(OrderStatus.ACCEPTED, OrderStatus.ARRIVED, OrderStatus.IN_PROGRESS, OrderStatus.ON_THE_WAY)).isEmpty()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Нельзя уйти с линии до завершения или отмены активной поездки"));
        }
        return java.util.Optional.of(account)
                .filter(User::isDriverEnabled)
                .map(this::findOrMigrateDriverProfile)
                .filter(this::isComplete)
                .map(profile -> {
                    if (online && CommissionService.isOverdue(profile, LocalDateTime.now())) {
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                                "error", "Выход на линию заблокирован: не погашена комиссия сервиса (10%) за последние 7 дней"
                        ));
                    }
                    profile.setOnline(online);
                    if (online) {
                        profile.setLocationLat(locationLat);
                        profile.setLocationLng(locationLng);
                        profile.setLocationName(locationName);
                        profile.setShiftVehicleType(shiftVehicleType);
                        profile.setShiftCargoCapacity(shiftVehicleType.equals("TRUCK") ? shiftCargoCapacity : null);
                    }
                    driverProfileRepository.save(profile);
                    User driverUser = profile.getAccount();
                    driverUser.setDriverOnline(online);
                    userRepository.save(driverUser);
                    return ResponseEntity.ok(toDriverProfile(profile));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/role")
    @Transactional
    public ResponseEntity<?> switchRole(@RequestBody Map<String, String> payload) {
        String phone = clean(payload.get("phone"));
        String role = clean(payload.get("role")).toUpperCase();
        if (phone.isBlank() || (!role.equals("PASSENGER") && !role.equals("DRIVER"))) {
            return ResponseEntity.badRequest().body(Map.of("error", "Укажите телефон и корректный режим"));
        }
        var accountResult = userRepository.findByPhone(phone);
        if (accountResult.isEmpty()) return ResponseEntity.notFound().build();
        User user = accountResult.get();
        String banMessage = accountManagementService.activeBanMessage(user);
        if (banMessage != null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(accountManagementService.activeBanResponse(user, banMessage));
        }
        if (role.equals("DRIVER")) {
            DriverAccountProfile profile = findOrMigrateDriverProfile(user);
            if (!isComplete(profile)) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Сначала заполните профиль водителя"));
            }
            user.setDriverEnabled(true);
        } else {
            if (!orderRepository.findByDriverPhoneAndStatusInOrderByCreatedAtDesc(phone,
                    List.of(OrderStatus.ACCEPTED, OrderStatus.ARRIVED, OrderStatus.IN_PROGRESS, OrderStatus.ON_THE_WAY)).isEmpty()) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Завершите активную поездку перед переходом в режим пассажира"));
            }
            driverProfileRepository.findByAccountPhone(phone).ifPresent(profile -> {
                profile.setOnline(false);
                driverProfileRepository.save(profile);
            });
            user.setDriverOnline(false);
        }
        user.setRole(role);
        return ResponseEntity.ok(userRepository.save(user));
    }

    private DriverAccountProfile findOrMigrateDriverProfile(User account) {
        return driverProfileRepository.findByAccountPhone(account.getPhone())
                .orElseGet(() -> {
                    DriverAccountProfile profile = migrateLegacyDriverProfile(account);
                    return driverProfileRepository.save(profile);
                });
    }

    private DriverAccountProfile migrateLegacyDriverProfile(User account) {
        DriverAccountProfile profile = new DriverAccountProfile();
        profile.setAccount(account);
        profile.setDriverName(account.getName());
        profile.setCarModel(account.getCarModel());
        profile.setCarPlate(account.getCarPlate());
        profile.setRegion(extractRegion(account.getCarPlate()));
        profile.setOnline(account.isDriverOnline());
        profile.setRating(account.getDriverRating());
        return profile;
    }

    private DriverProfile toDriverProfile(DriverAccountProfile profile) {
        User account = profile.getAccount();
        long completed = orderRepository.countByDriverPhoneAndStatus(account.getPhone(), OrderStatus.COMPLETED);
        int progress = (int) (completed % 10);
        String carSummary = profile.getCarModel() == null ? "" : profile.getCarModel();
        if (profile.getCarYear() != null && !carSummary.contains(String.valueOf(profile.getCarYear()))) {
            carSummary += " · " + profile.getCarYear();
        }
        if (profile.getCarMake() != null && !profile.getCarMake().isBlank()
                && !carSummary.startsWith(profile.getCarMake())) {
            carSummary = profile.getCarMake() + " " + carSummary;
        }
        return new DriverProfile(account.getPhone(), profile.getDriverName(), carSummary,
                profile.getCarPlate(), profile.isOnline(), profile.getRating(), profile.getRatingCount(), completed,
                (int) (completed / 10), progress, 10 - progress, profile.getRegion(),
                profile.getCarMake(), profile.getCarModel(), profile.getCarYear(),
                profile.getLocationLat(), profile.getLocationLng(), profile.getLocationName(),
                profile.getShiftVehicleType(), profile.getShiftCargoCapacity(),
                profile.getCommissionDebt(), profile.getDebtStartedAt(),
                profile.getDebtStartedAt() == null ? null : profile.getDebtStartedAt().plusHours(168)
                        .atZone(ZoneId.systemDefault()).toOffsetDateTime(),
                account.isBanned(),
                account.getBannedUntil() == null ? null
                        : account.getBannedUntil().atZone(ZoneId.systemDefault()).toOffsetDateTime(),
                OffsetDateTime.now(ZoneId.systemDefault()));
    }

    private boolean isComplete(DriverAccountProfile profile) {
        return profile != null && profile.getCarPlate() != null && !profile.getCarPlate().isBlank()
                && profile.getCarModel() != null && !profile.getCarModel().isBlank();
    }

    private Integer parseYear(String value) {
        try { return value == null || value.isBlank() ? null : Integer.valueOf(value); }
        catch (NumberFormatException ignored) { return null; }
    }

    private Double parseCoordinate(String value, double min, double max) {
        try {
            double coordinate = Double.parseDouble(value);
            return Double.isFinite(coordinate) && coordinate >= min && coordinate <= max ? coordinate : null;
        } catch (RuntimeException e) { return null; }
    }

    private String extractRegion(String plate) {
        if (plate == null) return "";
        String[] parts = plate.trim().split("\\s+");
        return parts.length >= 2 ? parts[0] : "";
    }

    private String clean(String value) { return value == null ? "" : value.trim(); }

    public record DriverProfile(
            String phone, String name, String carModel, String carPlate,
            boolean online, double rating, long ratingCount, long completedOrders,
            int bonusesEarned, int progressToBonus, int ordersUntilBonus,
            String region, String carMake, String carModelName, Integer carYear,
            Double locationLat, Double locationLng, String locationName,
            String shiftVehicleType, String shiftCargoCapacity,
            java.math.BigDecimal commissionDebt, LocalDateTime debtStartedAt,
            OffsetDateTime commissionBlockAt, boolean banned,
            OffsetDateTime bannedUntil, OffsetDateTime serverTime
    ) {}
}
