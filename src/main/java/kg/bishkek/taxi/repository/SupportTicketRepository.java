package kg.bishkek.taxi.repository;

import kg.bishkek.taxi.model.SupportStatus;
import kg.bishkek.taxi.model.SupportSenderRole;
import kg.bishkek.taxi.model.SupportTicket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SupportTicketRepository extends JpaRepository<SupportTicket, Long> {
    List<SupportTicket> findByPhoneAndSenderRoleOrderByCreatedAtDesc(String phone, SupportSenderRole senderRole);
    List<SupportTicket> findAllByOrderByCreatedAtDesc();
    List<SupportTicket> findByStatusOrderByCreatedAtDesc(SupportStatus status);
    long deleteByPhone(String phone);
}
