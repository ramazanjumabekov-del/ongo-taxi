package kg.bishkek.taxi.service;

import kg.bishkek.taxi.model.OrderStatus;
import kg.bishkek.taxi.model.TaxiOrder;
import kg.bishkek.taxi.model.User;
import kg.bishkek.taxi.repository.ChatMessageRepository;
import kg.bishkek.taxi.repository.DriverProfileRepository;
import kg.bishkek.taxi.repository.OrderRepository;
import kg.bishkek.taxi.repository.PassengerProfileRepository;
import kg.bishkek.taxi.repository.SupportTicketRepository;
import kg.bishkek.taxi.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AccountManagementService {
    private static final DateTimeFormatter BAN_DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final List<OrderStatus> ACTIVE_STATUSES = List.of(
            OrderStatus.SEARCHING, OrderStatus.ACCEPTED, OrderStatus.ARRIVED,
            OrderStatus.IN_PROGRESS, OrderStatus.ON_THE_WAY
    );

    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final PassengerProfileRepository passengerProfileRepository;
    private final DriverProfileRepository driverProfileRepository;
    private final SupportTicketRepository supportTicketRepository;
    private final ChatMessageRepository chatMessageRepository;

    public AccountManagementService(UserRepository userRepository,
                                    OrderRepository orderRepository,
                                    PassengerProfileRepository passengerProfileRepository,
                                    DriverProfileRepository driverProfileRepository,
                                    SupportTicketRepository supportTicketRepository,
                                    ChatMessageRepository chatMessageRepository) {
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.passengerProfileRepository = passengerProfileRepository;
        this.driverProfileRepository = driverProfileRepository;
        this.supportTicketRepository = supportTicketRepository;
        this.chatMessageRepository = chatMessageRepository;
    }

    @Transactional(readOnly = true)
    public boolean hasActiveOrders(String phone) {
        return orderRepository.findByPassengerPhoneOrDriverPhoneOrderByCreatedAtDesc(phone, phone)
                .stream().anyMatch(order -> ACTIVE_STATUSES.contains(order.getStatus()));
    }

    @Transactional
    public String activeBanMessage(User user) {
        if (!user.isBanned()) {
            if (user.getBannedUntil() != null) {
                user.setBannedUntil(null);
                userRepository.save(user);
            }
            return null;
        }
        LocalDateTime bannedUntil = user.getBannedUntil();
        if (bannedUntil == null) return "Аккаунт заблокирован администратором навсегда";
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(bannedUntil)) {
            return "Аккаунт временно заблокирован до " + bannedUntil.format(BAN_DATE_FORMAT);
        }
        user.setBanned(false);
        user.setBannedUntil(null);
        userRepository.save(user);
        return null;
    }

    public Map<String, Object> banStatus(User user) {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("banned", user.isBanned());
        status.put("bannedUntil", user.getBannedUntil() == null ? null
                : user.getBannedUntil().atZone(ZoneId.systemDefault()).toOffsetDateTime());
        status.put("serverTime", OffsetDateTime.now(ZoneId.systemDefault()));
        return status;
    }

    public Map<String, Object> activeBanResponse(User user, String message) {
        Map<String, Object> response = new LinkedHashMap<>(banStatus(user));
        response.put("error", message);
        return response;
    }

    @Transactional
    public void deleteAccount(User user) {
        String phone = user.getPhone();
        List<TaxiOrder> linkedOrders = orderRepository.findByPassengerPhoneOrDriverPhoneOrderByCreatedAtDesc(phone, phone);
        if (linkedOrders.stream().anyMatch(order -> ACTIVE_STATUSES.contains(order.getStatus()))) {
            throw new IllegalStateException("Нельзя удалить аккаунт до завершения или отмены активной поездки");
        }

        List<Long> orderIds = linkedOrders.stream().map(TaxiOrder::getId).toList();
        if (!orderIds.isEmpty()) chatMessageRepository.deleteByOrderIdIn(orderIds);

        for (TaxiOrder order : linkedOrders) {
            if (phone.equals(order.getPassengerPhone())) {
                order.setPassengerPhone(null);
                order.setPassengerName(null);
                order.setPassengerDriverRating(null);
                order.setPassengerDriverRatingTags(null);
                order.setPassengerDriverRatingComment(null);
                order.setPassengerDriverRatedAt(null);
            }
            if (phone.equals(order.getDriverPhone())) {
                order.setDriverPhone(null);
                order.setDriverName(null);
                order.setDriverCarModel(null);
                order.setDriverCarPlate(null);
                order.setDriverLat(null);
                order.setDriverLng(null);
                order.setDriverLocationName(null);
                order.setDriverLocationSource(null);
                order.setDriverLocationUpdatedAt(null);
                order.setEstimatedPickupMinutes(null);
                order.setDriverRating(null);
                order.setDriverRatingCount(0);
                order.setCommissionAmount(null);
            }
        }
        orderRepository.saveAll(linkedOrders);
        supportTicketRepository.deleteByPhone(phone);
        driverProfileRepository.findByAccountPhone(phone).ifPresent(driverProfileRepository::delete);
        passengerProfileRepository.findByAccountPhone(phone).ifPresent(passengerProfileRepository::delete);
        userRepository.delete(user);
    }
}
