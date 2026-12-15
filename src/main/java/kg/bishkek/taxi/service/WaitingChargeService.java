package kg.bishkek.taxi.service;

import kg.bishkek.taxi.model.TaxiOrder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;

@Service
public class WaitingChargeService {
    private static final long FREE_WAITING_SECONDS = 180;
    private static final long CHARGE_PER_FULL_MINUTE_SOM = 5;

    public void recordArrival(TaxiOrder order) {
        if (order.getArrivedAt() == null) {
            order.setArrivedAt(LocalDateTime.now());
        }
    }

    public void settleWaitingCharge(TaxiOrder order) {
        if (order.getArrivedAt() == null || order.getWaitingCharge() > 0) return;
        long elapsedSeconds = Math.max(0, Duration.between(order.getArrivedAt(), LocalDateTime.now()).getSeconds());
        long paidMinutes = Math.max(0, elapsedSeconds - FREE_WAITING_SECONDS) / 60;
        int charge = Math.toIntExact(paidMinutes * CHARGE_PER_FULL_MINUTE_SOM);
        if (charge > 0) {
            order.setWaitingCharge(charge);
            order.setPriceSom(Math.addExact(order.getPriceSom(), charge));
        }
    }
}
