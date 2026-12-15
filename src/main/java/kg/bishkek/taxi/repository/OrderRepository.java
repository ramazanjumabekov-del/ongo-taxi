package kg.bishkek.taxi.repository;

import kg.bishkek.taxi.model.OrderStatus;
import kg.bishkek.taxi.model.TaxiOrder;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface OrderRepository extends JpaRepository<TaxiOrder, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from TaxiOrder o where o.id = :id")
    java.util.Optional<TaxiOrder> findByIdForUpdate(@Param("id") Long id);

    List<TaxiOrder> findAllByOrderByCreatedAtDesc();

    List<TaxiOrder> findByStatusOrderByCreatedAtDesc(OrderStatus status);

    long countByStatus(OrderStatus status);

    long countByStatusIn(List<OrderStatus> statuses);

    List<TaxiOrder> findByPassengerPhoneOrDriverPhoneOrderByCreatedAtDesc(String passengerPhone, String driverPhone);

    long countByDriverPhoneAndStatus(String driverPhone, OrderStatus status);

    List<TaxiOrder> findByDriverPhoneAndStatusInOrderByCreatedAtDesc(String driverPhone, List<OrderStatus> statuses);
}
