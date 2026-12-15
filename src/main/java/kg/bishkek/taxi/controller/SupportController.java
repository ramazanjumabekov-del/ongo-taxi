package kg.bishkek.taxi.controller;

import kg.bishkek.taxi.model.SupportSenderRole;
import kg.bishkek.taxi.model.SupportTicket;
import kg.bishkek.taxi.model.TaxiOrder;
import kg.bishkek.taxi.model.User;
import kg.bishkek.taxi.repository.OrderRepository;
import kg.bishkek.taxi.repository.SupportTicketRepository;
import kg.bishkek.taxi.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/support")
public class SupportController {

    private final SupportTicketRepository supportTicketRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;

    public SupportController(SupportTicketRepository supportTicketRepository,
                             UserRepository userRepository,
                             OrderRepository orderRepository) {
        this.supportTicketRepository = supportTicketRepository;
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
    }

    @PostMapping
    @Transactional
    public ResponseEntity<?> create(@RequestBody CreateSupportRequest request) {
        if (request == null || request.phone() == null || request.phone().isBlank()
                || request.role() == null || request.subject() == null || request.subject().isBlank()
                || request.message() == null || request.message().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Укажите тему и текст обращения"));
        }
        SupportSenderRole role;
        try {
            role = SupportSenderRole.valueOf(request.role().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Неизвестная роль отправителя"));
        }
        String phone = request.phone().trim();
        if (phone.length() > 32) {
            return ResponseEntity.badRequest().body(Map.of("error", "Некорректный номер телефона"));
        }
        if (request.subject().trim().length() > 80 || request.message().trim().length() > 3000
                || (request.orderDetails() != null && request.orderDetails().trim().length() > 1000)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Одно из полей обращения превышает допустимую длину"));
        }
        User user = userRepository.findByPhone(phone).orElse(null);
        if (user == null || (role == SupportSenderRole.DRIVER && !user.isDriverEnabled())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Войдите в аккаунт, чтобы обратиться в поддержку"));
        }

        Long orderId = request.orderId();
        TaxiOrder order = null;
        if (orderId != null) {
            order = orderRepository.findById(orderId).orElse(null);
            boolean belongsToSender = order != null && (role == SupportSenderRole.PASSENGER
                    ? phone.equals(order.getPassengerPhone())
                    : phone.equals(order.getDriverPhone()));
            if (!belongsToSender) {
                return ResponseEntity.badRequest().body(Map.of("error", "Заказ не найден или не относится к вашему аккаунту"));
            }
        }

        SupportTicket ticket = new SupportTicket();
        ticket.setSenderRole(role);
        ticket.setPhone(user.getPhone());
        ticket.setSenderName(user.getName() == null || user.getName().isBlank() ? user.getPhone() : user.getName().trim());
        ticket.setOrderId(orderId);
        if (orderId != null) {
            ticket.setOrderDetails(formatOrderDetails(order));
        } else {
            ticket.setOrderDetails(request.orderDetails() == null || request.orderDetails().isBlank()
                    ? null : request.orderDetails().trim());
        }
        ticket.setSubject(request.subject().trim());
        ticket.setMessage(request.message().trim());
        return ResponseEntity.status(HttpStatus.CREATED).body(supportTicketRepository.save(ticket));
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> getMyTickets(@RequestParam String phone, @RequestParam String role) {
        if (phone == null || phone.isBlank() || role == null || role.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Укажите телефон и роль"));
        }
        SupportSenderRole senderRole;
        try {
            senderRole = SupportSenderRole.valueOf(role.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Неизвестная роль отправителя"));
        }
        String cleanPhone = phone.trim();
        if (cleanPhone.length() > 32) return ResponseEntity.badRequest().body(Map.of("error", "Некорректный номер телефона"));
        User user = userRepository.findByPhone(cleanPhone).orElse(null);
        if (user == null || (senderRole == SupportSenderRole.DRIVER && !user.isDriverEnabled())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Войдите в аккаунт, чтобы просмотреть обращения"));
        }
        return ResponseEntity.ok(supportTicketRepository.findByPhoneAndSenderRoleOrderByCreatedAtDesc(cleanPhone, senderRole));
    }

    public record CreateSupportRequest(String role, String phone, Long orderId, String orderDetails,
                                       String subject, String message) {}

    private String formatOrderDetails(TaxiOrder order) {
        String from = order.getFromAddress() == null || order.getFromAddress().isBlank()
                ? order.getFromZone() : order.getFromAddress();
        String to = order.getToAddress() == null || order.getToAddress().isBlank()
                ? order.getToZone() : order.getToAddress();
        String vehicle = order.getVehicleType() == null ? "Транспорт не указан" : order.getVehicleType();
        String tariff = order.getTariff() == null ? null : order.getTariff();
        return String.format("%s → %s · %s%s · %d сом · %s",
                from == null ? "Точка А" : from,
                to == null ? "Точка Б" : to,
                vehicle,
                tariff == null || tariff.isBlank() ? "" : " · " + tariff,
                order.getPriceSom(),
                order.getStatus() == null ? "статус неизвестен" : order.getStatus().name());
    }
}
