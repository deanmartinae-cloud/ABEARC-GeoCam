package ph.gov.davaocity.geocamera;

import java.util.Locale;

public final class ZoningNameFormatter {
    private ZoningNameFormatter() {}

    public static String format(String rawValue) {
        String value = rawValue == null ? "" : rawValue.trim().replaceAll("\\s+", " ");
        if (value.isEmpty() || value.equalsIgnoreCase("null")) return ZoningLookup.UNAVAILABLE;
        String normalized = value.toLowerCase(Locale.US);
        normalized = normalized.replaceAll("[_\\-/]", " ").replaceAll("\\s+", " ").trim();
        if (normalized.equals("utsz")
                || normalized.equals("ut sz")
                || normalized.equals("utilities transportation services zone")
                || normalized.equals("utilities transportation and services zone")
                || normalized.contains("utilities, transportation")) {
            return DirectionalZoningDetector.TRANSPORTATION_ZONE;
        }
        if (normalized.contains(" - ")) {
            String[] parts = value.split("\\s+-\\s+", 2);
            if (parts.length == 2 && parts[0].trim().equalsIgnoreCase("UTSZ")) return format(parts[1]);
        }
        return value;
    }
}
