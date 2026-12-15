package kg.bishkek.taxi.repository;

import kg.bishkek.taxi.model.PassengerAccountProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PassengerProfileRepository extends JpaRepository<PassengerAccountProfile, Long> {
    Optional<PassengerAccountProfile> findByAccountPhone(String phone);
}
