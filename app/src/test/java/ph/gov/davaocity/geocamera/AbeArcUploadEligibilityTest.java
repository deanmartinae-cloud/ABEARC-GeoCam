package ph.gov.davaocity.geocamera;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AbeArcUploadEligibilityTest {
    private static final String VALID_STAMP =
            "Date/Time: Jul 29, 2026 10:30:00 AM\n"
                    + "Address: Davao City\n"
                    + "Coordinates: 7.056633, 125.5928144\n"
                    + "Accuracy: 4.0 m";

    @Test
    public void acceptsStampedGeoCamPhoto() {
        assertTrue(AbeArcUploadEligibility.canUpload("ABED_20260729_103000.jpg", VALID_STAMP));
    }

    @Test
    public void rejectsRawCopyEvenWhenExifContainsStampMetadata() {
        assertFalse(AbeArcUploadEligibility.canUpload("ABED_RAW_20260729_103000.jpg", VALID_STAMP));
    }

    @Test
    public void rejectsMissingStampMetadata() {
        assertFalse(AbeArcUploadEligibility.canUpload("IMG_20260729.jpg", null));
        assertFalse(AbeArcUploadEligibility.canUpload(
                "IMG_20260729.jpg",
                "Date/Time: Jul 29, 2026\nCoordinates: 7.0, 125.0"));
    }

    @Test
    public void rejectsInvalidStampCoordinates() {
        assertFalse(AbeArcUploadEligibility.canUpload(
                "ABED_20260729_103000.jpg",
                "Date/Time: Jul 29, 2026\nAddress: Davao City\nCoordinates: 97.0, 125.0"));
    }

    @Test
    public void acceptsLegacyGeoCamPhotoWithMissingDescription() {
        assertTrue(AbeArcUploadEligibility.canUpload(
                "ABED_20260729_103000.jpg",
                null,
                "DCIM/ABED/Talomo/Matina/General/2026-07-29/",
                new double[]{7.056633, 125.5928144}));
    }

    @Test
    public void rejectsRawOrUntrustedLegacyPhoto() {
        assertFalse(AbeArcUploadEligibility.canUpload(
                "ABED_RAW_20260729_103000.jpg",
                null,
                "DCIM/ABED/Talomo/Matina/General/2026-07-29/",
                new double[]{7.056633, 125.5928144}));
        assertFalse(AbeArcUploadEligibility.canUpload(
                "ABED_20260729_103000.jpg",
                null,
                "DCIM/Camera/",
                new double[]{7.056633, 125.5928144}));
        assertFalse(AbeArcUploadEligibility.canUpload(
                "ABED_20260729_103000.jpg",
                null,
                "DCIM/ABED/Talomo/Matina/General/2026-07-29/",
                null));
    }
}
