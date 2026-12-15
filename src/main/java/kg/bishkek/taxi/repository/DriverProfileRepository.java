package kg.bishkek.taxi.repository;

import kg.bishkek.taxi.model.DriverAccountProfile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface DriverProfileRepository extends JpaRepository<DriverAccountProfile, Long> {
    Optional<DriverAccountProfile> findByAccountPhone(String phone);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select profile from DriverAccountProfile profile where profile.account.phone = :phone")
    Optional<DriverAccountProfile> findByAccountPhoneForUpdate(@Param("phone") String phone);
}
