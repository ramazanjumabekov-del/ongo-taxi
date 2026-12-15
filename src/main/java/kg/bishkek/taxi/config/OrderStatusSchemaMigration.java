package kg.bishkek.taxi.config;

import kg.bishkek.taxi.model.OrderStatus;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/** Keeps PostgreSQL's enum check constraint aligned with OrderStatus across upgrades. */
@Component
public class OrderStatusSchemaMigration {

    private final JdbcTemplate jdbcTemplate;

    public OrderStatusSchemaMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void synchronizeOrderStatusConstraint() {
        String database = jdbcTemplate.execute((ConnectionCallback<String>) connection ->
                connection.getMetaData().getDatabaseProductName());
        if (database == null || !database.equalsIgnoreCase("PostgreSQL")) return;

        List<String> constraints = jdbcTemplate.queryForList(
                "SELECT conname FROM pg_constraint " +
                        "WHERE conrelid = to_regclass('taxi_orders') AND contype = 'c' " +
                        "AND pg_get_constraintdef(oid) ILIKE '%status%'",
                String.class
        );
        for (String constraint : constraints) {
            String escapedName = constraint.replace("\"", "\"\"");
            jdbcTemplate.execute("ALTER TABLE taxi_orders DROP CONSTRAINT \"" + escapedName + "\"");
        }

        String allowedStatuses = List.of(OrderStatus.values()).stream()
                .map(status -> "'" + status.name() + "'")
                .collect(Collectors.joining(", "));
        jdbcTemplate.execute("ALTER TABLE taxi_orders ADD CONSTRAINT taxi_orders_status_check " +
                "CHECK (status IN (" + allowedStatuses + "))");
    }
}
