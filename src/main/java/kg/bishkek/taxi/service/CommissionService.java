package kg.bishkek.taxi.service;

import kg.bishkek.taxi.model.DriverAccountProfile;
import kg.bishkek.taxi.model.TaxiOrder;
import kg.bishkek.taxi.repository.DriverProfileRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

@Service
public class CommissionService {
    private static final BigDecimal COMMISSION_RATE = new BigDecimal("0.10");
    private static final int SCALE = 2;

    private final DriverProfileRepository driverProfileRepository;

    public CommissionService(DriverProfileRepository driverProfileRepository) {
        this.driverProfileRepository = driverProfileRepository;
    }

    public boolean accrueForCompletedOrder(TaxiOrder order) {
        if (order.getCommissionAmount() != null) return true;
        if (order.getDriverPhone() == null || order.getDriverPhone().isBlank()) return false;

        DriverAccountProfile profile = driverProfileRepository
                .findByAccountPhoneForUpdate(order.getDriverPhone())
                .orElse(null);
        if (profile == null) return false;

        BigDecimal commission = BigDecimal.valueOf(Math.max(order.getPriceSom(), 0))
                .multiply(COMMISSION_RATE)
                .setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal currentDebt = profile.getCommissionDebt().setScale(SCALE, RoundingMode.HALF_UP);
        if (commission.signum() > 0) {
            if (currentDebt.signum() == 0) profile.setDebtStartedAt(LocalDateTime.now());
            profile.setCommissionDebt(currentDebt.add(commission).setScale(SCALE, RoundingMode.HALF_UP));
            driverProfileRepository.save(profile);
        }
        order.setCommissionAmount(commission);
        return true;
    }

    public static boolean isOverdue(DriverAccountProfile profile, LocalDateTime now) {
        return profile.getCommissionDebt().signum() > 0
                && profile.getDebtStartedAt() != null
                && now.isAfter(profile.getDebtStartedAt().plusHours(168));
    }
}
