package kg.bishkek.taxi.repository;

import kg.bishkek.taxi.model.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    List<ChatMessage> findByOrderIdOrderByCreatedAtAscIdAsc(Long orderId);
    long deleteByOrderIdIn(List<Long> orderIds);
}
