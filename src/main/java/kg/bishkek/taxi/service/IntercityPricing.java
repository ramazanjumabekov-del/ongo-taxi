package kg.bishkek.taxi.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;

public final class IntercityPricing {

    public static final String BISHKEK = "Бишкек";
    public static final String TOKMOK = "Токмок";
    public static final String KARA_BALTA = "Кара-Балта";
    public static final String KARAKOL = "Каракол";
    public static final String OTHER = "Другой город / Пригород";

    private static final double EARTH_RADIUS_KM = 6371.0;
    private static final Map<String, Double> CITY_RADII_KM = Map.of(
            BISHKEK, 16.0,
            TOKMOK, 8.0,
            KARA_BALTA, 8.0,
            KARAKOL, 10.0
    );
    private static final Map<String, Map<String, Integer>> ROUTE_FARES_PER_SEAT = Map.of(
            BISHKEK, Map.of(TOKMOK, 350, KARA_BALTA, 400, KARAKOL, 1500),
            TOKMOK, Map.of(BISHKEK, 350),
            KARA_BALTA, Map.of(BISHKEK, 400),
            KARAKOL, Map.of(BISHKEK, 1500)
    );

    private IntercityPricing() {}

    public static String resolveZone(double latitude, double longitude, String address) {
        String text = normalize(address);
        if (containsAny(text, "бишкек", "bishkek", "frunze")) return BISHKEK;
        if (containsAny(text, "токмок", "tokmok")) return TOKMOK;
        if (containsAny(text, "кара-балта", "кара балта", "карабалта", "kara-balta", "karabalta")) {
            return KARA_BALTA;
        }
        if (containsAny(text, "каракол", "karakol")) return KARAKOL;

        if (!Double.isFinite(latitude) || !Double.isFinite(longitude)
                || latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
            return OTHER;
        }
        String closestCity = null;
        double closestDistance = Double.POSITIVE_INFINITY;
        for (String city : CITY_RADII_KM.keySet()) {
            double[] center = cityCenter(city);
            double distance = distanceKm(latitude, longitude, center[0], center[1]);
            if (distance <= CITY_RADII_KM.get(city) && distance < closestDistance) {
                closestCity = city;
                closestDistance = distance;
            }
        }
        return closestCity == null ? OTHER : closestCity;
    }

    public static String direction(String fromZone, String toZone) {
        return fromZone + " → " + toZone;
    }

    public static int baseFarePerSeat(String fromZone, String toZone, double distanceKm) {
        Integer routeFare = ROUTE_FARES_PER_SEAT.getOrDefault(fromZone, Map.of()).get(toZone);
        if (routeFare != null) return routeFare;
        if (fromZone.equals(OTHER) && toZone.equals(OTHER)) {
            return (int) Math.ceil(300 + Math.min(Math.max(0, distanceKm) * 4, 1800));
        }
        return (int) Math.ceil(450 + Math.min(Math.max(0, distanceKm) * 3, 1800));
    }

    public static double tariffMultiplier(String tariffCode) {
        return switch (tariffCode) {
            case "COMFORT" -> 1.3;
            case "BUSINESS" -> 1.7;
            default -> 1.0;
        };
    }

    private static double[] cityCenter(String city) {
        return switch (city) {
            case BISHKEK -> new double[]{42.8746, 74.5698};
            case TOKMOK -> new double[]{42.8419, 75.3015};
            case KARA_BALTA -> new double[]{42.8142, 73.8481};
            case KARAKOL -> new double[]{42.4907, 78.3936};
            default -> throw new IllegalArgumentException("Unknown city zone: " + city);
        };
    }

    private static double distanceKm(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return EARTH_RADIUS_KM * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static boolean containsAny(String text, String... values) {
        for (String value : values) {
            if (text.contains(value)) return true;
        }
        return false;
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replace('ё', 'е');
    }
}
