package ph.gov.davaocity.geocamera;

import java.util.Locale;

final class AbeArcUploadEligibility {
    private static final String RAW_NAME_PREFIX = "abed_raw_";

    private AbeArcUploadEligibility() {}

    static boolean canUpload(String fileName, String imageDescription) {
        return canUpload(fileName, imageDescription, "", null);
    }

    static boolean canUpload(
            String fileName,
            String imageDescription,
            String photoPath,
            double[] latitudeLongitude) {
        String normalizedName = String.valueOf(fileName == null ? "" : fileName)
                .trim()
                .toLowerCase(Locale.US);
        if (normalizedName.startsWith(RAW_NAME_PREFIX)) return false;

        String description = String.valueOf(imageDescription == null ? "" : imageDescription);
        if (hasValueAfterLabel(description, "Date/Time:")
                && hasValueAfterLabel(description, "Address:")
                && hasValidCoordinates(description)) {
            return true;
        }
        String normalizedPath = String.valueOf(photoPath == null ? "" : photoPath)
                .trim()
                .replace('\\', '/')
                .toLowerCase(Locale.US);
        boolean geoCamName = normalizedName.startsWith("abed_");
        boolean geoCamFolder = normalizedPath.startsWith("dcim/abed/")
                || normalizedPath.contains("/dcim/abed/");
        return geoCamName && geoCamFolder && hasValidCoordinates(latitudeLongitude);
    }

    private static boolean hasValueAfterLabel(String text, String label) {
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith(label)
                    && !trimmed.substring(label.length()).trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasValidCoordinates(String text) {
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("Coordinates:")) continue;
            String[] values = trimmed.substring("Coordinates:".length()).trim().split(",");
            if (values.length != 2) return false;
            try {
                double latitude = Double.parseDouble(values[0].trim());
                double longitude = Double.parseDouble(values[1].trim());
                return Double.isFinite(latitude)
                        && Double.isFinite(longitude)
                        && latitude >= -90d
                        && latitude <= 90d
                        && longitude >= -180d
                        && longitude <= 180d;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private static boolean hasValidCoordinates(double[] latitudeLongitude) {
        if (latitudeLongitude == null || latitudeLongitude.length < 2) return false;
        double latitude = latitudeLongitude[0];
        double longitude = latitudeLongitude[1];
        return Double.isFinite(latitude)
                && Double.isFinite(longitude)
                && latitude >= -90d
                && latitude <= 90d
                && longitude >= -180d
                && longitude <= 180d;
    }
}
