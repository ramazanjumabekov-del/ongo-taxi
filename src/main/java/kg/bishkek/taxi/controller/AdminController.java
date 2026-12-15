package kg.bishkek.taxi.controller;

import kg.bishkek.taxi.model.DriverAccountProfile;
import kg.bishkek.taxi.model.OrderStatus;
import kg.bishkek.taxi.model.SupportSenderRole;
import kg.bishkek.taxi.model.SupportStatus;
import kg.bishkek.taxi.model.SupportTicket;
import kg.bishkek.taxi.model.TaxiOrder;
import kg.bishkek.taxi.model.User;
import kg.bishkek.taxi.repository.DriverProfileRepository;
import kg.bishkek.taxi.repository.OrderRepository;
import kg.bishkek.taxi.repository.SupportTicketRepository;
import kg.bishkek.taxi.repository.UserRepository;
import kg.bishkek.taxi.service.CommissionService;
import kg.bishkek.taxi.service.WaitingChargeService;
import kg.bishkek.taxi.service.AccountManagementService;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final String SESSION_ATTRIBUTE = "ongoAdminAuthenticated";
    private static final List<OrderStatus> ACTIVE_STATUSES = List.of(
            OrderStatus.SEARCHING, OrderStatus.ACCEPTED, OrderStatus.ARRIVED,
            OrderStatus.IN_PROGRESS, OrderStatus.ON_THE_WAY
    );

    private final String adminCode;
    private final UserRepository userRepository;
    private final DriverProfileRepository driverProfileRepository;
    private final OrderRepository orderRepository;
    private final SupportTicketRepository supportTicketRepository;
    private final CommissionService commissionService;
    private final WaitingChargeService waitingChargeService;
    private final AccountManagementService accountManagementService;

    public AdminController(@Value("${ongo.admin.code:0000}") String adminCode,
                           UserRepository userRepository,
                           DriverProfileRepository driverProfileRepository,
                           OrderRepository orderRepository,
                           SupportTicketRepository supportTicketRepository,
                           CommissionService commissionService,
                           WaitingChargeService waitingChargeService,
                           AccountManagementService accountManagementService) {
        this.adminCode = adminCode;
        this.userRepository = userRepository;
        this.driverProfileRepository = driverProfileRepository;
        this.orderRepository = orderRepository;
        this.supportTicketRepository = supportTicketRepository;
        this.commissionService = commissionService;
        this.waitingChargeService = waitingChargeService;
        this.accountManagementService = accountManagementService;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> payload, HttpSession session) {
        String suppliedCode = payload == null ? null : payload.get("code");
        if (suppliedCode == null) suppliedCode = "";
        if (adminCode.isBlank() || !MessageDigest.isEqual(
                suppliedCode.getBytes(StandardCharsets.UTF_8),
                adminCode.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Неверный код администратора"));
        }
        session.setAttribute(SESSION_ATTRIBUTE, true);
        return ResponseEntity.ok(Map.of("authenticated", true));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpSession session) {
        session.invalidate();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/overview")
    @Transactional(readOnly = true)
    public ResponseEntity<?> overview(HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();
        long drivers = userRepository.findAll().stream().filter(User::isDriverEnabled).count();
        return ResponseEntity.ok(new Overview(
                userRepository.count(),
                drivers,
                orderRepository.countByStatusIn(ACTIVE_STATUSES),
                orderRepository.countByStatus(OrderStatus.COMPLETED),
                LocalDateTime.now()
        ));
    }

    @GetMapping("/orders")
    @Transactional(readOnly = true)
    public ResponseEntity<?> orders(@RequestParam(required = false) String status, HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();
        if (status == null || status.isBlank() || status.equalsIgnoreCase("ALL")) {
            return ResponseEntity.ok(orderRepository.findAllByOrderByCreatedAtDesc());
        }
        try {
            OrderStatus orderStatus = OrderStatus.valueOf(status.trim().toUpperCase());
            return ResponseEntity.ok(orderRepository.findByStatusOrderByCreatedAtDesc(orderStatus));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Неизвестный статус заказа"));
        }
    }

    @GetMapping("/users")
    @Transactional
    public ResponseEntity<?> users(HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();

        userRepository.findAll().forEach(accountManagementService::activeBanMessage);
        Map<String, DriverAccountProfile> profilesByPhone = driverProfileRepository.findAll().stream()
                .collect(Collectors.toMap(
                        profile -> profile.getAccount().getPhone(),
                        profile -> profile,
                        (first, ignored) -> first
                ));
        List<AdminUserView> users = userRepository.findAll().stream()
                .sorted(Comparator.comparing(User::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(user -> toAdminUserView(user, profilesByPhone.get(user.getPhone())))
                .toList();
        return ResponseEntity.ok(users);
    }

    @GetMapping("/support")
    @Transactional(readOnly = true)
    public ResponseEntity<?> supportTickets(@RequestParam(required = false) String status, HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();
        if (status == null || status.isBlank() || status.equalsIgnoreCase("ALL")) {
            return ResponseEntity.ok(supportTicketRepository.findAllByOrderByCreatedAtDesc());
        }
        try {
            SupportStatus supportStatus = SupportStatus.valueOf(status.trim().toUpperCase());
            return ResponseEntity.ok(supportTicketRepository.findByStatusOrderByCreatedAtDesc(supportStatus));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Неизвестный статус обращения"));
        }
    }

    @PatchMapping("/support/{id}")
    @Transactional
    public ResponseEntity<?> updateSupportTicket(@PathVariable Long id,
                                                  @RequestBody SupportTicketUpdateRequest request,
                                                  HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();
        if (request == null || request.status() == null || request.status().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Укажите статус обращения"));
        }
        SupportStatus status;
        try {
            status = SupportStatus.valueOf(request.status().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Неизвестный статус обращения"));
        }
        if (request.adminReply() != null && request.adminReply().length() > 3000) {
            return ResponseEntity.badRequest().body(Map.of("error", "Ответ слишком длинный"));
        }
        return supportTicketRepository.findById(id)
                .<ResponseEntity<?>>map(ticket -> {
                    ticket.setStatus(status);
                    ticket.setAdminReply(request.adminReply() == null || request.adminReply().isBlank()
                            ? null : request.adminReply().trim());
                    return ResponseEntity.ok(supportTicketRepository.save(ticket));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/orders/{id}/status")
    @Transactional
    public ResponseEntity<?> updateStatus(@PathVariable Long id,
                                          @RequestBody Map<String, String> payload,
                                          HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();
        OrderStatus status;
        try {
            String requestedStatus = payload == null ? null : payload.get("status");
            if (requestedStatus == null || requestedStatus.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Укажите статус заказа"));
            }
            status = OrderStatus.valueOf(requestedStatus.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Неизвестный статус заказа"));
        }
        if (status == OrderStatus.CANCELLED) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Для отмены укажите причину через действие «Отменить заказ»"));
        }
        return orderRepository.findByIdForUpdate(id)
                .<ResponseEntity<?>>map(order -> {
                    if (status == OrderStatus.COMPLETED && order.getStatus() != OrderStatus.COMPLETED
                            && order.getCommissionAmount() == null
                            && (order.getDriverPhone() == null
                            || driverProfileRepository.findByAccountPhoneForUpdate(order.getDriverPhone()).isEmpty())) {
                        return ResponseEntity.status(HttpStatus.CONFLICT)
                                .body(Map.of("error", "Не удалось начислить комиссию: профиль назначенного водителя не найден"));
                    }
                    if ((status == OrderStatus.IN_PROGRESS || status == OrderStatus.COMPLETED)
                            && order.getTripStartedAtEpochMs() == null) {
                        waitingChargeService.settleWaitingCharge(order);
                        order.setTripStartedAtEpochMs(System.currentTimeMillis());
                    }
                    if (status == OrderStatus.ARRIVED) waitingChargeService.recordArrival(order);
                    if (status == OrderStatus.COMPLETED && order.getStatus() != OrderStatus.COMPLETED
                            && !commissionService.accrueForCompletedOrder(order)) {
                        return ResponseEntity.status(HttpStatus.CONFLICT)
                                .body(Map.of("error", "Не удалось начислить комиссию: профиль назначенного водителя не найден"));
                    }
                    order.setStatus(status);
                    return ResponseEntity.ok(orderRepository.save(order));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/users/{id}/commission/settle")
    @Transactional
    public ResponseEntity<?> settleDriverCommission(@PathVariable Long id, HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();
        return userRepository.findById(id)
                .<ResponseEntity<?>>map(user -> {
                    if (!user.isDriverEnabled()) {
                        return ResponseEntity.badRequest().body(Map.of("error", "У пользователя нет профиля водителя"));
                    }
                    return driverProfileRepository.findByAccountPhoneForUpdate(user.getPhone())
                            .<ResponseEntity<?>>map(profile -> {
                                profile.setCommissionDebt(BigDecimal.ZERO.setScale(2));
                                profile.setDebtStartedAt(null);
                                driverProfileRepository.save(profile);
                                return ResponseEntity.ok(Map.of(
                                        "phone", user.getPhone(),
                                        "commissionDebt", profile.getCommissionDebt(),
                                        "debtStartedAt", ""
                                ));
                            })
                            .orElseGet(() -> ResponseEntity.notFound().build());
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/users/{id}/ban")
    @Transactional
    public ResponseEntity<?> updateUserBan(@PathVariable Long id,
                                           @RequestBody(required = false) Map<String, String> payload,
                                           HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();
        String suppliedDuration = payload == null ? null : payload.get("duration");
        String duration = suppliedDuration == null ? "" : suppliedDuration.trim().toUpperCase();
        LocalDateTime bannedUntil;
        try {
            bannedUntil = parseBanExpiration(duration);
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
        }
        return userRepository.findById(id)
                .<ResponseEntity<?>>map(user -> {
                    user.setBanned(true);
                    user.setBannedUntil(bannedUntil);
                    user.setDriverOnline(false);
                    driverProfileRepository.findByAccountPhone(user.getPhone()).ifPresent(profile -> {
                        profile.setOnline(false);
                        driverProfileRepository.save(profile);
                    });
                    userRepository.save(user);
                    Map<String, Object> response = new java.util.LinkedHashMap<>(
                            accountManagementService.banStatus(user));
                    response.put("id", user.getId());
                    return ResponseEntity.ok(response);
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/users/{id}/unban")
    @Transactional
    public ResponseEntity<?> unbanUser(@PathVariable Long id, HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();
        return userRepository.findById(id)
                .<ResponseEntity<?>>map(user -> {
                    user.setBanned(false);
                    user.setBannedUntil(null);
                    userRepository.save(user);
                    Map<String, Object> response = new java.util.LinkedHashMap<>(
                            accountManagementService.banStatus(user));
                    response.put("id", user.getId());
                    return ResponseEntity.ok(response);
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/users/{id}")
    @Transactional
    public ResponseEntity<?> deleteUser(@PathVariable Long id, HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();
        return userRepository.findById(id)
                .<ResponseEntity<?>>map(user -> {
                    if (accountManagementService.hasActiveOrders(user.getPhone())) {
                        return ResponseEntity.status(HttpStatus.CONFLICT)
                                .body(Map.of("error", "Нельзя удалить аккаунт до завершения или отмены активной поездки"));
                    }
                    accountManagementService.deleteAccount(user);
                    return ResponseEntity.ok(Map.of("deleted", true));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/orders/{id}/cancel")
    @Transactional
    public ResponseEntity<?> cancelOrder(@PathVariable Long id,
                                         @RequestBody(required = false) Map<String, String> payload,
                                         HttpSession session) {
        if (!isAuthenticated(session)) return unauthorized();
        String reason = payload == null ? "" : payload.getOrDefault("cancelReason", "").trim();
        if (reason.isBlank() || reason.length() > 500) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", reason.isBlank() ? "Укажите причину отмены" : "Причина отмены не должна превышать 500 символов"
            ));
        }
        return orderRepository.findByIdForUpdate(id)
                .<ResponseEntity<?>>map(order -> {
                    if (!ACTIVE_STATUSES.contains(order.getStatus())) {
                        return ResponseEntity.status(HttpStatus.CONFLICT)
                                .body(Map.of("error", "Этот заказ уже закрыт"));
                    }
                    order.setCancelledBy("ADMIN");
                    order.setCancelReason(reason);
                    order.setStatus(OrderStatus.CANCELLED);
                    return ResponseEntity.ok(orderRepository.save(order));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private AdminUserView toAdminUserView(User user, DriverAccountProfile profile) {
        boolean driverEnabled = user.isDriverEnabled();
        return new AdminUserView(
                user.getId(),
                user.getPhone(),
                user.getName(),
                user.getRole(),
                user.isBanned(),
                user.getBannedUntil() == null ? null
                        : user.getBannedUntil().atZone(ZoneId.systemDefault()).toOffsetDateTime(),
                driverEnabled,
                driverEnabled && (profile == null ? user.isDriverOnline() : profile.isOnline()),
                profile != null && profile.getCarMake() != null && !profile.getCarMake().isBlank()
                        ? profile.getCarMake() + " " + nullToEmpty(profile.getCarModel())
                        : profile != null && profile.getCarModel() != null ? profile.getCarModel() : user.getCarModel(),
                profile != null && profile.getCarPlate() != null ? profile.getCarPlate() : user.getCarPlate(),
                profile == null ? null : profile.getShiftVehicleType(),
                profile == null ? null : profile.getShiftCargoCapacity(),
                profile == null ? BigDecimal.ZERO : profile.getCommissionDebt(),
                profile == null ? null : profile.getDebtStartedAt(),
                profile != null && CommissionService.isOverdue(profile, LocalDateTime.now())
        );
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private boolean isAuthenticated(HttpSession session) {
        return Boolean.TRUE.equals(session.getAttribute(SESSION_ATTRIBUTE));
    }

    private ResponseEntity<Map<String, String>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", "Требуется вход администратора"));
    }

    public record Overview(long totalUsers, long totalDrivers, long activeOrders,
                           long completedOrders, LocalDateTime generatedAt) {}

    public record AdminUserView(Long id, String phone, String name, String role, boolean banned,
                                OffsetDateTime bannedUntil,
                                boolean driverEnabled, boolean driverOnline,
                                String carModel, String carPlate,
                                String vehicleType, String cargoCapacity,
                                BigDecimal commissionDebt, LocalDateTime debtStartedAt,
                                boolean commissionOverdue) {}

    public record SupportTicketUpdateRequest(String status, String adminReply) {}

    private LocalDateTime parseBanExpiration(String duration) {
        LocalDateTime now = LocalDateTime.now();
        return switch (duration) {
            case "PERMANENT" -> null;
            case "2H" -> now.plusHours(2);
            case "7H" -> now.plusHours(7);
            case "7D" -> now.plusDays(7);
            case "1M" -> now.plusMonths(1);
            case "3M" -> now.plusMonths(3);
            default -> {
                if (duration.matches("[1-9][0-9]{0,3}")) {
                    yield now.plusHours(Long.parseLong(duration));
                }
                java.util.regex.Matcher matcher = java.util.regex.Pattern
                        .compile("([1-9][0-9]{0,3})(H|D|M)")
                        .matcher(duration);
                if (!matcher.matches()) {
                    throw new IllegalArgumentException("Выберите срок блокировки: 2H, 7H, 7D, 1M, 3M или PERMANENT");
                }
                long amount = Long.parseLong(matcher.group(1));
                yield switch (matcher.group(2)) {
                    case "H" -> now.plusHours(amount);
                    case "D" -> now.plusDays(amount);
                    case "M" -> now.plusMonths(amount);
                    default -> throw new IllegalArgumentException("Некорректный срок блокировки");
                };
            }
        };
    }
}
