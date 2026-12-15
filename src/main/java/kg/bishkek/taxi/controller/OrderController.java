package kg.bishkek.taxi.controller;

import kg.bishkek.taxi.model.OrderStatus;
import kg.bishkek.taxi.model.ChatMessage;
import kg.bishkek.taxi.model.DriverAccountProfile;
import kg.bishkek.taxi.model.TaxiOrder;
import kg.bishkek.taxi.repository.ChatMessageRepository;
import kg.bishkek.taxi.repository.DriverProfileRepository;
import kg.bishkek.taxi.repository.OrderRepository;
import kg.bishkek.taxi.repository.UserRepository;
import kg.bishkek.taxi.service.IntercityPricing;
import kg.bishkek.taxi.service.CommissionService;
import kg.bishkek.taxi.service.WaitingChargeService;
import kg.bishkek.taxi.service.AccountManagementService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;

@RestController
@RequestMapping("/api/orders")
@CrossOrigin(origins = "*")
public class OrderController {

    private static final Map<String, Fare> FARES = Map.of(
            "ECONOMY", new Fare("Эконом", 100, 15),
            "COMFORT", new Fare("Комфорт", 150, 20),
            "BUSINESS", new Fare("Бизнес", 250, 30)
    );
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final DriverProfileRepository driverProfileRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final CommissionService commissionService;
    private final WaitingChargeService waitingChargeService;
    private final AccountManagementService accountManagementService;

    public OrderController(OrderRepository orderRepository, UserRepository userRepository,
                           DriverProfileRepository driverProfileRepository,
                           ChatMessageRepository chatMessageRepository,
                           CommissionService commissionService,
                           WaitingChargeService waitingChargeService,
                           AccountManagementService accountManagementService) {
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.driverProfileRepository = driverProfileRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.commissionService = commissionService;
        this.waitingChargeService = waitingChargeService;
        this.accountManagementService = accountManagementService;
    }

    @GetMapping
    public List<TaxiOrder> getAllOrders() {
        return hydrateParticipants(orderRepository.findAllByOrderByCreatedAtDesc());
    }

    @GetMapping("/available")
    public List<TaxiOrder> getAvailableOrders() {
        return orderRepository.findByStatusOrderByCreatedAtDesc(OrderStatus.SEARCHING);
    }

    @GetMapping("/driver/active")
    public ResponseEntity<?> getDriverActiveOrders(@RequestParam("phone") String phone) {
        String cleanPhone = phone == null ? "" : phone.trim();
        if (cleanPhone.isBlank()) return ResponseEntity.badRequest().body(Map.of("error", "Укажите телефон водителя"));
        var driver = userRepository.findByPhone(cleanPhone).filter(kg.bishkek.taxi.model.User::isDriverEnabled);
        if (driver.isEmpty()) return ResponseEntity.notFound().build();
        String banMessage = accountManagementService.activeBanMessage(driver.get());
        if (banMessage != null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(accountManagementService.activeBanResponse(driver.get(), banMessage));
        }
        return ResponseEntity.ok(hydrateParticipants(orderRepository.findByDriverPhoneAndStatusInOrderByCreatedAtDesc(
                cleanPhone, List.of(OrderStatus.ACCEPTED, OrderStatus.ARRIVED, OrderStatus.IN_PROGRESS, OrderStatus.ON_THE_WAY))));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TaxiOrder> getOrder(@PathVariable("id") Long id) {
        return orderRepository.findById(id)
                .map(order -> {
                    if (hydrateDriverDetails(order)) order = orderRepository.save(order);
                    hydrateParticipants(order);
                    return ResponseEntity.ok(order);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{orderId}/chat")
    public ResponseEntity<?> getChatMessages(@PathVariable("orderId") Long orderId, @RequestParam("phone") String phone) {
        var orderOptional = orderRepository.findById(orderId);
        if (orderOptional.isEmpty()) return ResponseEntity.notFound().build();
        TaxiOrder order = orderOptional.get();
        if (!isOrderParticipant(order, phone)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Чат доступен участникам этого заказа"));
        }
        return ResponseEntity.ok(chatMessageRepository.findByOrderIdOrderByCreatedAtAscIdAsc(orderId));
    }

    @PostMapping("/{orderId}/chat")
    public ResponseEntity<?> sendChatMessage(@PathVariable("orderId") Long orderId, @RequestBody Map<String, String> payload) {
        var orderOptional = orderRepository.findById(orderId);
        if (orderOptional.isEmpty()) return ResponseEntity.notFound().build();
        TaxiOrder order = orderOptional.get();
        if (!isChatStatus(order.getStatus())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Чат доступен только во время активной поездки"));
        }

        String phone = payload.getOrDefault("phone", "").trim();
        String senderRole = payload.getOrDefault("senderRole", "").trim().toUpperCase();
        String messageText = payload.getOrDefault("text", "").trim();
        if (!senderRole.equals("PASSENGER") && !senderRole.equals("DRIVER")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Укажите роль отправителя"));
        }
        if (!isOrderParticipant(order, phone) || !isExpectedParticipant(order, phone, senderRole)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Отправлять сообщения могут только пассажир и водитель этого заказа"));
        }
        if (messageText.isBlank() || messageText.length() > 1000) {
            return ResponseEntity.badRequest().body(Map.of("error", "Сообщение должно содержать от 1 до 1000 символов"));
        }

        ChatMessage message = new ChatMessage();
        message.setOrderId(orderId);
        message.setSenderRole(senderRole);
        message.setSenderName(resolveSenderName(order, phone, senderRole));
        message.setText(messageText);
        return ResponseEntity.status(HttpStatus.CREATED).body(chatMessageRepository.save(message));
    }

    @GetMapping("/history")
    public List<TaxiOrder> getOrderHistory(@RequestParam("phone") String phone) {
        String trimmedPhone = phone == null ? "" : phone.trim();
        return hydrateParticipants(orderRepository.findByPassengerPhoneOrDriverPhoneOrderByCreatedAtDesc(trimmedPhone, trimmedPhone));
    }

    private List<TaxiOrder> hydrateParticipants(List<TaxiOrder> orders) {
        orders.forEach(this::hydrateParticipants);
        return orders;
    }

    private void hydrateParticipants(TaxiOrder order) {
        if (order.getPassengerPhone() != null && !order.getPassengerPhone().isBlank()) {
            userRepository.findByPhone(order.getPassengerPhone()).ifPresent(passenger -> {
                order.setPassengerPhone(passenger.getPhone());
                if (passenger.getName() != null && !passenger.getName().isBlank()) {
                    order.setPassengerName(passenger.getName());
                }
            });
        }
        if (order.getDriverPhone() != null && !order.getDriverPhone().isBlank()) {
            userRepository.findByPhone(order.getDriverPhone()).ifPresent(driver -> {
                order.setDriverPhone(driver.getPhone());
                DriverAccountProfile profile = driverProfileRepository.findByAccountPhone(driver.getPhone()).orElse(null);
                String driverName = profile != null && profile.getDriverName() != null && !profile.getDriverName().isBlank()
                        ? profile.getDriverName() : driver.getName();
                if (driverName != null && !driverName.isBlank()) order.setDriverName(driverName);
            });
        }
    }

    @PostMapping
    public ResponseEntity<?> createOrder(@RequestBody TaxiOrder order) {
        try {
            if (order.getPassengerPhone() == null || order.getPassengerPhone().isBlank()
                    || order.getPassengerName() == null || order.getPassengerName().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Для заказа нужны имя и телефон пассажира"));
            }
            kg.bishkek.taxi.model.User passenger = userRepository.findByPhone(order.getPassengerPhone().trim()).orElse(null);
            String banMessage = passenger == null ? null : accountManagementService.activeBanMessage(passenger);
            if (banMessage != null) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(accountManagementService.activeBanResponse(passenger, banMessage));
            }
            String vehicleType = order.getVehicleType() == null ? "CAR" : order.getVehicleType().trim().toUpperCase();
            if (!List.of("CAR", "MINIVAN", "TRUCK").contains(vehicleType)) vehicleType = "CAR";
            String tariffCode = vehicleType.equals("CAR") && order.getTariff() != null
                    ? order.getTariff().trim().toUpperCase() : "ECONOMY";
            if (tariffCode.equals("КОМФОРТ")) tariffCode = "COMFORT";
            else if (tariffCode.equals("БИЗНЕС")) tariffCode = "BUSINESS";
            else if (tariffCode.equals("ЭКОНОМ")) tariffCode = "ECONOMY";
            if (order.getFromAddress() == null || order.getFromAddress().isBlank()) {
                order.setFromAddress("Координаты: " + order.getFromLat() + ", " + order.getFromLng());
            }
            if (order.getToAddress() == null || order.getToAddress().isBlank()) {
                order.setToAddress("Координаты: " + order.getToLat() + ", " + order.getToLng());
            }
            String fromZone = IntercityPricing.resolveZone(order.getFromLat(), order.getFromLng(), order.getFromAddress());
            String toZone = IntercityPricing.resolveZone(order.getToLat(), order.getToLng(), order.getToAddress());
            order.setFromZone(fromZone);
            order.setToZone(toZone);
            order.setZoneDirection(IntercityPricing.direction(fromZone, toZone));
            boolean intercity = !fromZone.equals(toZone)
                    || (fromZone.equals(IntercityPricing.OTHER) && order.getDistanceKm() > 25);
            String tripType = intercity ? "INTERCITY" : "CITY";
            Fare fare = FARES.getOrDefault(tariffCode, FARES.get("ECONOMY"));
            order.setPassengerName(order.getPassengerName().trim());
            order.setPassengerPhone(order.getPassengerPhone().trim());
            String capacity = order.getCargoCapacity() == null ? "" : order.getCargoCapacity().trim();
            if (vehicleType.equals("TRUCK") && !List.of("500 кг", "1 т", "1.5 т", "2 т", "3 т").contains(capacity)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Выберите грузоподъёмность"));
            }
            order.setVehicleType(vehicleType);
            order.setCargoCapacity(vehicleType.equals("TRUCK") ? capacity : null);
            order.setCargoLoader(vehicleType.equals("TRUCK") && order.isCargoLoader());
            order.setStatus(OrderStatus.SEARCHING);
            order.setTripType(tripType);
            int billedSeats = 1;
            if (tripType.equals("INTERCITY")) {
                String bookingFormat = "WHOLE_CAR".equalsIgnoreCase(order.getBookingFormat()) ? "WHOLE_CAR" : "PER_SEAT";
                int seats = order.getSeatCount();
                if (bookingFormat.equals("PER_SEAT") && (seats < 1 || seats > 4)) {
                    return ResponseEntity.badRequest().body(Map.of("error", "Количество мест должно быть от 1 до 4"));
                }
                billedSeats = bookingFormat.equals("WHOLE_CAR") ? 4 : seats;
                order.setBookingFormat(bookingFormat);
                order.setSeatCount(billedSeats);
            } else {
                order.setBookingFormat("STANDARD");
                order.setSeatCount(1);
            }
            if (order.getCreatedAt() == null) {
                order.setCreatedAt(LocalDateTime.now());
            }
            order.setTariff(vehicleType.equals("CAR") ? fare.name() : "Обычный");
            double distanceKm = Math.max(0, order.getDistanceKm());
            double vehicleMultiplier = vehicleType.equals("MINIVAN") ? 1.25 : vehicleType.equals("TRUCK")
                    ? switch (capacity) { case "500 кг" -> 1.4 * 1.3; case "1 т" -> 1.6 * 1.3; case "1.5 т" -> 1.8 * 1.3; case "2 т" -> 2.0 * 1.3; case "3 т" -> 2.4 * 1.3; default -> 1.4 * 1.3; }
                    : 1.0;
            int loaderFee = order.isCargoLoader() ? 200 : 0;
            double basePrice = intercity
                    ? IntercityPricing.baseFarePerSeat(fromZone, toZone, distanceKm)
                    * IntercityPricing.tariffMultiplier(tariffCode)
                    : fare.baseSom() + fare.perKmSom() * distanceKm;
            order.setPriceSom((int) Math.ceil(basePrice * billedSeats * vehicleMultiplier) + loaderFee);
            TaxiOrder saved = orderRepository.save(order);
            return ResponseEntity.status(HttpStatus.CREATED).body(saved);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Ошибка сохранения заказа"));
        }
    }

    private record Fare(String name, int baseSom, int perKmSom) {}

    @PostMapping("/{id}/accept")
    public ResponseEntity<?> acceptOrder(
            @PathVariable("id") Long id,
            @RequestParam(value = "driverPhone", required = false) String driverPhone,
            @RequestBody(required = false) Map<String, String> body
    ) {
        var optionalOrder = orderRepository.findById(id);
        if (optionalOrder.isEmpty()) return ResponseEntity.notFound().build();
        TaxiOrder order = optionalOrder.get();
        if (order.getStatus() != OrderStatus.SEARCHING) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Заказ уже принят или закрыт"));
        }
        String phone = driverPhone;
        if ((phone == null || phone.isBlank()) && body != null) phone = body.get("driverPhone");
        if (phone != null && !phone.isBlank()) {
            String cleanPhone = phone.trim();
            var driver = userRepository.findByPhone(cleanPhone).filter(kg.bishkek.taxi.model.User::isDriverEnabled);
            if (driver.isEmpty()) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Водитель должен войти и выйти на линию"));
            }
            String banMessage = accountManagementService.activeBanMessage(driver.get());
            if (banMessage != null) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(accountManagementService.activeBanResponse(driver.get(), banMessage));
            }
            if (!driver.get().isDriverOnline()) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Водитель должен войти и выйти на линию"));
            }
            order.setDriverPhone(cleanPhone);
            populateDriverDetails(order, driver.get());
            DriverAccountProfile profile = driverProfileRepository.findByAccountPhone(cleanPhone).orElse(null);
            if (profile == null || !order.getVehicleType().equals(profile.getShiftVehicleType())
                    || ("TRUCK".equals(order.getVehicleType()) && !java.util.Objects.equals(order.getCargoCapacity(), profile.getShiftCargoCapacity()))) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Этот заказ не подходит для выбранного транспорта на смене"));
            }
            if (profile == null || profile.getLocationLat() == null || profile.getLocationLng() == null
                    || profile.getLocationName() == null || profile.getLocationName().isBlank()) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Водитель должен отметить свою позицию перед приёмом заказов"));
            }
            order.setDriverLat(profile.getLocationLat());
            order.setDriverLng(profile.getLocationLng());
            order.setDriverLocationName(profile.getLocationName());
            order.setDriverLocationSource("PROFILE");
            order.setDriverLocationUpdatedAt(LocalDateTime.now());
            order.setEstimatedPickupMinutes(estimatePickupMinutes(order, profile));
        } else {
            return ResponseEntity.badRequest().body(Map.of("error", "Для принятия заказа нужен аккаунт водителя и текущая позиция на линии"));
        }
        order.setStatus(OrderStatus.ACCEPTED);
        return ResponseEntity.ok(orderRepository.save(order));
    }

    @PostMapping("/{id}/location")
    public ResponseEntity<?> updateDriverLocation(
            @PathVariable("id") Long id,
            @RequestBody Map<String, String> payload
    ) {
        var optionalOrder = orderRepository.findById(id);
        if (optionalOrder.isEmpty()) return ResponseEntity.notFound().build();
        TaxiOrder order = optionalOrder.get();
        String phone = payload.getOrDefault("phone", "").trim();
        if (phone.isBlank() || !phone.equals(order.getDriverPhone())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Обновлять позицию может только водитель этого заказа"));
        }
        if (order.getStatus() != OrderStatus.ACCEPTED && order.getStatus() != OrderStatus.ARRIVED
                && order.getStatus() != OrderStatus.IN_PROGRESS && order.getStatus() != OrderStatus.ON_THE_WAY) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Заказ не находится в активной поездке"));
        }
        Double latitude = parseLocationCoordinate(payload.get("latitude"), -90, 90);
        Double longitude = parseLocationCoordinate(payload.get("longitude"), -180, 180);
        if (latitude == null || longitude == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Укажите корректные координаты водителя"));
        }

        order.setDriverLat(latitude);
        order.setDriverLng(longitude);
        order.setDriverLocationSource("GPS");
        order.setDriverLocationUpdatedAt(LocalDateTime.now());
        String locationName = payload.getOrDefault("locationName", "").trim();
        if (!locationName.isBlank()) order.setDriverLocationName(locationName);
        if (order.getStatus() == OrderStatus.ACCEPTED) {
            order.setEstimatedPickupMinutes(estimatePickupMinutes(order, latitude, longitude));
        } else if (order.getStatus() == OrderStatus.ARRIVED) {
            order.setEstimatedPickupMinutes(0);
        }
        return ResponseEntity.ok(orderRepository.save(order));
    }

    @PostMapping("/{id}/complete")
    @Transactional
    public ResponseEntity<?> completeOrder(@PathVariable("id") Long id) {
        var optionalOrder = orderRepository.findByIdForUpdate(id);
        if (optionalOrder.isEmpty()) return ResponseEntity.notFound().build();
        TaxiOrder order = optionalOrder.get();
        if (order.getStatus() == OrderStatus.COMPLETED) return ResponseEntity.ok(order);
        if (order.getStatus() != OrderStatus.IN_PROGRESS && order.getStatus() != OrderStatus.ON_THE_WAY) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                    "error", "Завершить можно только начатую поездку",
                    "status", order.getStatus().name()
            ));
        }
        if (!commissionService.accrueForCompletedOrder(order)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                    "error", "Не удалось начислить комиссию: профиль назначенного водителя не найден"
            ));
        }
        order.setStatus(OrderStatus.COMPLETED);
        return ResponseEntity.ok(orderRepository.save(order));
    }

    @PostMapping("/{id}/rating")
    @Transactional
    public ResponseEntity<?> rateDriver(@PathVariable("id") Long id, @RequestBody Map<String, Object> payload) {
        var optionalOrder = orderRepository.findByIdForUpdate(id);
        if (optionalOrder.isEmpty()) return ResponseEntity.notFound().build();
        TaxiOrder order = optionalOrder.get();
        String phone = String.valueOf(payload.getOrDefault("phone", "")).trim();
        if (phone.isBlank() || !phone.equals(order.getPassengerPhone())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Оценить поездку может только пассажир этого заказа"));
        }
        if (order.getStatus() != OrderStatus.COMPLETED) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Оценить водителя можно после завершения поездки"));
        }
        if (order.getPassengerDriverRating() != null) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Оценка для этого заказа уже отправлена"));
        }
        int rating = parseRating(payload.get("rating"));
        if (rating < 1 || rating > 5) {
            return ResponseEntity.badRequest().body(Map.of("error", "Оценка должна быть от 1 до 5 звёзд"));
        }
        if (order.getDriverPhone() == null || order.getDriverPhone().isBlank()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "У заказа нет назначенного водителя"));
        }
        Object rawTags = payload.get("tags");
        LinkedHashSet<String> tags = new LinkedHashSet<>();
        List<String> allowedTags = List.of(
                "Хорошее вождение", "Уютный и чистый салон", "Общительный водитель",
                "Аккуратная езда", "Быстрая подача"
        );
        if (rawTags instanceof List<?> values) {
            for (Object value : values) {
                if (value instanceof String tag && allowedTags.contains(tag)) tags.add(tag);
            }
        }
        String comment = payload.get("comment") instanceof String value ? value.trim() : "";
        if (comment.length() > 500) {
            return ResponseEntity.badRequest().body(Map.of("error", "Комментарий не должен превышать 500 символов"));
        }
        var profileOptional = driverProfileRepository.findByAccountPhoneForUpdate(order.getDriverPhone());
        if (profileOptional.isEmpty()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Профиль водителя не найден"));
        }
        DriverAccountProfile profile = profileOptional.get();
        long previousCount = profile.getRatingCount();
        double averageRating = previousCount == 0 ? rating
                : ((profile.getRating() * previousCount) + rating) / (previousCount + 1);
        averageRating = Math.round(averageRating * 100.0) / 100.0;
        profile.setRating(averageRating);
        profile.setRatingCount(previousCount + 1);
        driverProfileRepository.save(profile);

        kg.bishkek.taxi.model.User driver = profile.getAccount();
        driver.setDriverRating(averageRating);
        userRepository.save(driver);

        order.setPassengerDriverRating(rating);
        order.setPassengerDriverRatingTags(String.join(" · ", tags));
        order.setPassengerDriverRatingComment(comment);
        order.setPassengerDriverRatedAt(LocalDateTime.now());
        order.setDriverRating(averageRating);
        order.setDriverRatingCount(profile.getRatingCount());
        orderRepository.save(order);

        return ResponseEntity.ok(Map.of(
                "orderId", id,
                "rating", rating,
                "driverRating", averageRating,
                "driverRatingCount", profile.getRatingCount(),
                "tags", order.getPassengerDriverRatingTags(),
                "comment", comment
        ));
    }

    @PostMapping("/{id}/arrived")
    @Transactional
    public ResponseEntity<?> arriveAtPickup(@PathVariable("id") Long id) {
        return transitionStatus(id, OrderStatus.ACCEPTED, OrderStatus.ARRIVED,
                "Отметить прибытие можно после принятия заказа");
    }

    @PostMapping("/{id}/start")
    @Transactional
    public ResponseEntity<?> startTrip(@PathVariable("id") Long id) {
        return transitionStatus(id, OrderStatus.ARRIVED, OrderStatus.IN_PROGRESS,
                "Начать поездку можно после отметки о прибытии");
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public ResponseEntity<?> cancelOrder(@PathVariable("id") Long id,
                                         @RequestBody(required = false) Map<String, String> payload) {
        var optionalOrder = orderRepository.findByIdForUpdate(id);
        if (optionalOrder.isEmpty()) return ResponseEntity.notFound().build();
        TaxiOrder order = optionalOrder.get();
        if (order.getStatus() == OrderStatus.COMPLETED || order.getStatus() == OrderStatus.CANCELLED) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Этот заказ уже закрыт"));
        }
        String phone = payload == null ? "" : payload.getOrDefault("phone", "").trim();
        String reason = payload == null ? "" : payload.getOrDefault("cancelReason", "").trim();
        boolean passenger = !phone.isBlank() && phone.equals(order.getPassengerPhone());
        boolean driver = !phone.isBlank() && phone.equals(order.getDriverPhone());
        if (!passenger && !driver) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Отменить заказ может только его пассажир или водитель"));
        }
        OrderStatus status = order.getStatus();
        if (status == OrderStatus.SEARCHING && !passenger) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Водитель не может отменить заказ до его принятия"));
        }
        if (status != OrderStatus.SEARCHING && passenger
                && status != OrderStatus.IN_PROGRESS && status != OrderStatus.ON_THE_WAY) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Водитель уже назначен — отмена без причины недоступна; дождитесь начала поездки"));
        }
        if (status != OrderStatus.SEARCHING && (reason.isBlank() || reason.length() > 500)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", reason.isBlank() ? "Укажите причину отмены" : "Причина отмены не должна превышать 500 символов"
            ));
        }
        order.setCancelledBy(passenger ? "PASSENGER" : "DRIVER");
        order.setCancelReason(reason.isBlank() ? null : reason);
        order.setStatus(OrderStatus.CANCELLED);
        return ResponseEntity.ok(orderRepository.save(order));
    }

    private boolean isOrderParticipant(TaxiOrder order, String phone) {
        String cleanPhone = phone == null ? "" : phone.trim();
        return !cleanPhone.isBlank() && (cleanPhone.equals(order.getPassengerPhone())
                || cleanPhone.equals(order.getDriverPhone()));
    }

    private ResponseEntity<?> transitionStatus(Long id, OrderStatus expected, OrderStatus next, String errorMessage) {
        var optionalOrder = orderRepository.findByIdForUpdate(id);
        if (optionalOrder.isEmpty()) return ResponseEntity.notFound().build();
        TaxiOrder order = optionalOrder.get();
        if (order.getStatus() != expected) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", errorMessage));
        }
        if (next == OrderStatus.IN_PROGRESS && order.getTripStartedAtEpochMs() == null) {
            waitingChargeService.settleWaitingCharge(order);
            order.setTripStartedAtEpochMs(System.currentTimeMillis());
        }
        if (next == OrderStatus.ARRIVED) waitingChargeService.recordArrival(order);
        order.setStatus(next);
        return ResponseEntity.ok(orderRepository.save(order));
    }

    private boolean isChatStatus(OrderStatus status) {
        return status == OrderStatus.ACCEPTED || status == OrderStatus.ARRIVED
                || status == OrderStatus.IN_PROGRESS || status == OrderStatus.ON_THE_WAY;
    }

    private int estimatePickupMinutes(TaxiOrder order, DriverAccountProfile profile) {
        return estimatePickupMinutes(order, profile.getLocationLat(), profile.getLocationLng());
    }

    private int estimatePickupMinutes(TaxiOrder order, double latitude, double longitude) {
        double straightLineKm = haversineKm(latitude, longitude, order.getFromLat(), order.getFromLng());
        double cityRoadFactor = "INTERCITY".equalsIgnoreCase(order.getTripType()) ? 1.2 : 1.35;
        double averageSpeedKmPerHour = "INTERCITY".equalsIgnoreCase(order.getTripType()) ? 38 : 22;
        return Math.max(2, (int) Math.ceil(straightLineKm * cityRoadFactor / averageSpeedKmPerHour * 60));
    }

    private Double parseLocationCoordinate(String value, double min, double max) {
        if (value == null || value.isBlank()) return null;
        try {
            double coordinate = Double.parseDouble(value.trim());
            return Double.isFinite(coordinate) && coordinate >= min && coordinate <= max ? coordinate : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double earthRadiusKm = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return earthRadiusKm * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private int parseRating(Object value) {
        if (value instanceof Number number) {
            double rating = number.doubleValue();
            return Double.isFinite(rating) && rating == Math.rint(rating) ? (int) rating : 0;
        }
        return 0;
    }

    private boolean isExpectedParticipant(TaxiOrder order, String phone, String role) {
        return role.equals("PASSENGER") ? phone.equals(order.getPassengerPhone()) : phone.equals(order.getDriverPhone());
    }

    private String resolveSenderName(TaxiOrder order, String phone, String role) {
        if (role.equals("PASSENGER")) return fallbackName(order.getPassengerName(), "Пассажир");
        return driverProfileRepository.findByAccountPhone(phone)
                .map(DriverAccountProfile::getDriverName)
                .filter(name -> name != null && !name.isBlank())
                .orElseGet(() -> fallbackName(order.getDriverName(), "Водитель"));
    }

    private String driverCarModel(DriverAccountProfile profile, String fallback) {
        if (profile == null) return fallback;
        String make = profile.getCarMake() == null ? "" : profile.getCarMake().trim();
        String model = profile.getCarModel() == null ? "" : profile.getCarModel().trim();
        if (model.isBlank()) return fallback;
        String result = make.isBlank() || model.startsWith(make) ? model : make + " " + model;
        if (profile.getCarYear() != null && !result.contains(String.valueOf(profile.getCarYear()))) {
            result += " · " + profile.getCarYear();
        }
        return result;
    }

    private String fallbackName(String name, String fallback) {
        return name == null || name.isBlank() ? fallback : name.trim();
    }

    private boolean hydrateDriverDetails(TaxiOrder order) {
        if (order.getDriverPhone() == null || order.getDriverPhone().isBlank()
                || (order.getDriverCarModel() != null && order.getDriverCarPlate() != null)) return false;
        return userRepository.findByPhone(order.getDriverPhone()).map(driver -> populateDriverDetails(order, driver)).orElse(false);
    }

    private boolean populateDriverDetails(TaxiOrder order, kg.bishkek.taxi.model.User driver) {
        DriverAccountProfile profile = driverProfileRepository.findByAccountPhone(driver.getPhone()).orElse(null);
        order.setDriverName(profile != null && profile.getDriverName() != null && !profile.getDriverName().isBlank()
                ? profile.getDriverName() : driver.getName());
        order.setDriverCarModel(driverCarModel(profile, driver.getCarModel()));
        order.setDriverCarPlate(profile != null && profile.getCarPlate() != null && !profile.getCarPlate().isBlank()
                ? profile.getCarPlate() : driver.getCarPlate());
        order.setDriverRating(profile == null ? driver.getDriverRating() : profile.getRating());
        order.setDriverRatingCount(profile == null ? 0 : profile.getRatingCount());
        return true;
    }
}
