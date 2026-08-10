package ph.gov.davaocity.geocamera;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.ArrayDeque;
import java.util.Calendar;

public class DirectionalZoningDetectorTest {
    @Test public void mapCompassUsesCircularTouchTarget() {
        assertTrue(ZoningMapView.isCompassTap(100, 100, 100, 100, 24));
        assertTrue(ZoningMapView.isCompassTap(124, 100, 100, 100, 24));
        assertFalse(ZoningMapView.isCompassTap(125, 100, 100, 100, 24));
    }

    @Test public void simulationJoystickAdaptsToVisibleMapDirection() {
        double[] northUp = MainActivity.joystickMovementMetres(0, 1, 0, 2);
        assertEquals(2.0, northUp[0], 0.0001);
        assertEquals(0.0, northUp[1], 0.0001);
        double[] headingEast = MainActivity.joystickMovementMetres(0, 1, 90, 2);
        assertEquals(0.0, headingEast[0], 0.0001);
        assertEquals(2.0, headingEast[1], 0.0001);
    }

    @Test public void emptyQrMetadataRowCollapses() {
        assertFalse(MainActivity.shouldShowMapPinDetails("", false, false, null));
        assertTrue(MainActivity.shouldShowMapPinDetails("Searched location", false, false, null));
        assertTrue(MainActivity.shouldShowMapPinDetails("", true, false, null));
        assertTrue(MainActivity.shouldShowMapPinDetails("", false, true, null));
        assertTrue(MainActivity.shouldShowMapPinDetails("", false, false, 90.0));
    }

    @Test public void cameraRecoveryOnlyRetriesCurrentIdleCaptureSessionOnce() {
        assertTrue(MainActivity.shouldRecoverCamera(true, true, false, 0));
        assertFalse(MainActivity.shouldRecoverCamera(false, true, false, 0));
        assertFalse(MainActivity.shouldRecoverCamera(true, false, false, 0));
        assertFalse(MainActivity.shouldRecoverCamera(true, true, true, 0));
        assertFalse(MainActivity.shouldRecoverCamera(true, true, false, 1));
    }

    @Test public void administrativeSearchToleratesMisspelledNames() {
        assertEquals(1, AdminBoundaryLookup.editDistance("talmo", "talomo"));
        assertTrue(AdminBoundaryLookup.fuzzyScore("talmo", "talomo")
                < AdminBoundaryLookup.fuzzyScore("talmo", "tugbok"));
        assertTrue(AdminBoundaryLookup.fuzzyScore("buhangin", "buhangin")
                < AdminBoundaryLookup.fuzzyScore("buhangin", "bunawan"));
    }

    @Test public void administrativeSearchPinProjectionRoundTrips() {
        double[] projected = ZoningLookup.project(7.0633989, 125.6085082);
        double[] latLon = AdminBoundaryLookup.prs92ToWgs84(projected[0], projected[1]);
        assertEquals(7.0633989, latLon[0], 0.0000001);
        assertEquals(125.6085082, latLon[1], 0.0000001);
    }

    @Test public void liveAddressCanStayStableDuringBackgroundLookup() {
        AdminBoundaryLookup.Result checking = AdminBoundaryLookup.Result.checking();
        AdminBoundaryLookup.Result first = AdminBoundaryLookup.Result.found("Talomo", "Talomo District");
        AdminBoundaryLookup.Result same = AdminBoundaryLookup.Result.found("talomo", "talomo district");
        AdminBoundaryLookup.Result changed = AdminBoundaryLookup.Result.found("Buhangin", "Buhangin District");

        assertFalse(MainActivity.hasDisplayableAddress(checking));
        assertTrue(MainActivity.hasDisplayableAddress(first));
        assertTrue(MainActivity.sameAddress(first, same));
        assertFalse(MainActivity.sameAddress(first, changed));
    }

    @Test public void geoCameraQrKeepsCoordinatesAndCaptureBearing() {
        String qr = GeoUtils.buildGeoMapUriFromStamp(
                "Coordinates: 7.0633989, 125.6085082\n"
                        + "Accuracy: 6.8 m\nElevation: 85 m ±1\nBearing: 34 degrees NE");
        GeoUtils.MapPinData data = GeoUtils.parseMapPinData(qr);
        assertTrue(qr.contains("&v=1.0"));
        assertTrue(data != null && data.geoCamera);
        assertEquals(7.0633989, data.latitude, 0.00000001);
        assertEquals(125.6085082, data.longitude, 0.00000001);
        assertEquals(34.0, data.bearing, 0.0001);
        assertEquals(6.8, data.accuracy, 0.0001);
        assertEquals(85.0, data.elevation, 0.0001);
        assertEquals(1.0, data.verticalAccuracy, 0.0001);
        GeoUtils.MapPinData legacy = GeoUtils.parseMapPinData(
                "geo:7.1,125.6?q=GeoCamera&verticalAccuracy=2.0");
        assertTrue(legacy != null);
        assertEquals(2.0, legacy.verticalAccuracy, 0.0001);

        GeoUtils.MapPinData plain = GeoUtils.parseMapPinData("7.1, 125.6, 370");
        assertTrue(plain != null);
        assertEquals(10.0, plain.bearing, 0.0001);
        assertEquals(null, plain.accuracy);
        assertEquals(null, plain.elevation);
    }

    @Test public void simulatedDateKeepsPhoneTime() {
        Calendar phone = Calendar.getInstance();
        phone.set(2026, Calendar.JULY, 22, 14, 35, 41);
        phone.set(Calendar.MILLISECOND, 321);
        Calendar simulated = Calendar.getInstance();
        simulated.setTimeInMillis(GeoUtils.combineDateAndTime(
                phone.getTimeInMillis(), 2025, Calendar.DECEMBER, 31));
        assertEquals(2025, simulated.get(Calendar.YEAR));
        assertEquals(Calendar.DECEMBER, simulated.get(Calendar.MONTH));
        assertEquals(31, simulated.get(Calendar.DAY_OF_MONTH));
        assertEquals(14, simulated.get(Calendar.HOUR_OF_DAY));
        assertEquals(35, simulated.get(Calendar.MINUTE));
        assertEquals(41, simulated.get(Calendar.SECOND));
        assertEquals(321, simulated.get(Calendar.MILLISECOND));
    }

    @Test public void directionalTestMovementUsesMetresAtAnyLatitude() {
        assertEquals(2.0 / 111320.0, MainActivity.latitudeDegreesForMetres(2.0), 0.000000001);
        assertEquals(2.0 / 111320.0,
                MainActivity.longitudeDegreesForMetres(2.0, 0.0), 0.000000001);
        assertEquals(4.0 / 111320.0,
                MainActivity.longitudeDegreesForMetres(2.0, 60.0), 0.000000001);
    }

    @Test public void smallestAngleDifferenceWrapsAroundZero() {
        assertEquals(1.0, DirectionalZoningDetector.smallestAngleDifference(0, 359), 0.0001);
        assertEquals(20.0, DirectionalZoningDetector.smallestAngleDifference(10, 350), 0.0001);
        assertEquals(90.0, DirectionalZoningDetector.smallestAngleDifference(90, 0), 0.0001);
        assertEquals(90.0, DirectionalZoningDetector.smallestAngleDifference(270, 0), 0.0001);
        assertEquals(180.0, DirectionalZoningDetector.smallestAngleDifference(180, 0), 0.0001);
    }

    @Test public void perpendicularToleranceUsesSixtyToOneTwentyDegrees() {
        assertTrue(isPerpendicular(90));
        assertTrue(isPerpendicular(270));
        assertTrue(isPerpendicular(60));
        assertTrue(isPerpendicular(120));
        assertFalse(isPerpendicular(59));
        assertFalse(isPerpendicular(121));
        assertFalse(isPerpendicular(5));
        assertFalse(isPerpendicular(175));
    }

    @Test public void zoningFormatterExpandsTransportationZone() {
        assertEquals(DirectionalZoningDetector.TRANSPORTATION_ZONE,
                ZoningNameFormatter.format("UTSZ"));
        assertEquals(DirectionalZoningDetector.TRANSPORTATION_ZONE,
                ZoningNameFormatter.format(" utsz "));
        assertEquals(DirectionalZoningDetector.TRANSPORTATION_ZONE,
                ZoningNameFormatter.format("Utilities, Transportation, and Services Zone"));
        assertEquals("Residential Zone", ZoningNameFormatter.format("Residential Zone"));
    }

    @Test public void rearCameraHeadingUsesOpticalAxisAndPhoneTopWhenFacingDown() {
        float[] uprightFacingNorth = {
                1, 0, 0,
                0, 0, -1,
                0, 1, 0
        };
        assertEquals(0.0, CameraHeading.rearCameraBearing(uprightFacingNorth, 0f), 0.0001);
        assertEquals(5.0, CameraHeading.rearCameraBearing(uprightFacingNorth, 5f), 0.0001);

        float[] flatFaceUp = {
                1, 0, 0,
                0, 1, 0,
                0, 0, 1
        };
        assertEquals(0.0, CameraHeading.rearCameraBearing(flatFaceUp, 0f), 0.0001);

        float[] flatFaceDown = {
                1, 0, 0,
                0, -1, 0,
                0, 0, -1
        };
        assertEquals(180.0, CameraHeading.rearCameraBearing(flatFaceDown, 0f), 0.0001);
    }

    @Test public void rearCameraHeadingIsCorrectInBothLandscapeOrientations() {
        float[] landscapeLeftFacingNorth = {
                0, -1, 0,
                0, 0, -1,
                1, 0, 0
        };
        float[] landscapeRightFacingNorth = {
                0, 1, 0,
                0, 0, -1,
                -1, 0, 0
        };
        assertEquals(0.0, CameraHeading.rearCameraBearing(landscapeLeftFacingNorth, 0f), 0.0001);
        assertEquals(0.0, CameraHeading.rearCameraBearing(landscapeRightFacingNorth, 0f), 0.0001);
    }

    @Test public void stableHeadingRequiresFiveSamplesAcrossHalfASecond() {
        ArrayDeque<CameraHeading.Sample> samples = new ArrayDeque<>();
        assertEquals(null, CameraHeading.addSample(samples, 0, 359));
        assertEquals(null, CameraHeading.addSample(samples, 125, 0));
        assertEquals(null, CameraHeading.addSample(samples, 250, 1));
        assertEquals(null, CameraHeading.addSample(samples, 375, 0));
        Double stable = CameraHeading.addSample(samples, 500, 359);
        assertTrue(stable != null && (stable < 1 || stable > 359));
    }

    @Test public void rapidHeadingChangeIsRejected() {
        ArrayDeque<CameraHeading.Sample> samples = new ArrayDeque<>();
        CameraHeading.addSample(samples, 0, 0);
        CameraHeading.addSample(samples, 125, 1);
        CameraHeading.addSample(samples, 250, 2);
        CameraHeading.addSample(samples, 375, 70);
        assertEquals(null, CameraHeading.addSample(samples, 500, 90));
    }

    @Test public void displayedHeadingRemainsSmoothAcrossFastTurnsAndNorth() {
        assertEquals(356.4, CameraHeading.smoothBearing(350.0, 10.0, 0.32), 0.0001);
        assertEquals(37.4, CameraHeading.smoothBearing(10.0, 95.625, 0.32), 0.0001);
    }

    @Test public void overviewGeometryDropsNearbyPointsAndKeepsRingEnds() {
        double[] ring = {0, 0, 0.2, 0, 10, 0, 10, 10, 0, 10, 0, 0};
        assertEquals(10, ZoningGeometry.simplifyRing(ring, 1).length);
        assertEquals(0.0, ZoningGeometry.simplifyRing(ring, 1)[0], 0.0001);
        assertEquals(0.0, ZoningGeometry.simplifyRing(ring, 1)[9], 0.0001);
    }

    @Test public void mapScaleUsesReadableMetricSteps() {
        assertEquals(5.0, ZoningMapView.scaleDistanceMetres(0.02, 330), 0.0001);
        assertEquals(10000.0, ZoningMapView.scaleDistanceMetres(32.0, 330), 0.0001);
        assertEquals(10.0, ZoningMapView.scaleDistanceMetres(0.15, 100), 0.0001);
        assertEquals(100.0, ZoningMapView.scaleDistanceMetres(0.5, 200), 0.0001);
        assertEquals(1000.0, ZoningMapView.scaleDistanceMetres(8, 125), 0.0001);
    }

    @Test public void mapBoundaryLinesThinAtKilometreZoom() {
        assertEquals(2.0f, ZoningMapView.boundaryStrokeDensity(7.9, 2.0f), 0.0001f);
        assertEquals(0.9f, ZoningMapView.boundaryStrokeDensity(8.0, 2.0f), 0.0001f);
    }

    @Test public void predictiveMapLoadingShiftsAheadOfTravelDirection() {
        double[] north = ZoningMapView.predictivePreloadOffset(100, 80, 0, 0.25);
        assertEquals(0.0, north[0], 0.0001);
        assertEquals(20.0, north[1], 0.0001);
        double[] east = ZoningMapView.predictivePreloadOffset(100, 80, 90, 0.25);
        assertEquals(20.0, east[0], 0.0001);
        assertEquals(0.0, east[1], 0.0001);
        double[] unknown = ZoningMapView.predictivePreloadOffset(100, 80, Double.NaN, 0.25);
        assertEquals(0.0, unknown[0], 0.0001);
        assertEquals(0.0, unknown[1], 0.0001);
    }

    @Test public void mapRulerComputesPolylineDistanceAndArea() {
        java.util.List<double[]> points = Arrays.asList(
                new double[]{0, 0}, new double[]{3, 0}, new double[]{3, 4});
        assertEquals(7.0, ZoningMapView.polylineDistance(points), 0.0001);
        assertEquals(6.0, ZoningMapView.polygonArea(points), 0.0001);
        assertEquals("7.0 m", ZoningMapView.formatDistance(7.0));
        assertEquals("0.04 ha", ZoningMapView.formatArea(400.0));
        assertEquals("1.50 ha", ZoningMapView.formatArea(15000.0));
    }

    @Test public void administrativeBoundaryFitsWithinMapViewportLimits() {
        assertEquals(1.0, ZoningMapView.fitMetresPerPixel(800, 720, 1000, 1000), 0.0001);
        assertEquals(64.0, ZoningMapView.fitMetresPerPixel(50000, 50000, 1000, 1000), 0.0001);
        assertEquals(64.0, ZoningMapView.fitMetresPerPixel(200000, 200000, 1000, 1000), 0.0001);
    }

    @Test public void mapRotationWrapsAndTransformsGestureCoordinates() {
        assertEquals(2.0, ZoningMapView.normalizeRotationDelta(-358.0), 0.0001);
        assertEquals(-2.0, ZoningMapView.normalizeRotationDelta(358.0), 0.0001);
        double[] northAtQuarterTurn = ZoningMapView.screenDeltaToWorld(10, 0, 1, 90);
        assertEquals(0.0, northAtQuarterTurn[0], 0.0001);
        assertEquals(10.0, northAtQuarterTurn[1], 0.0001);
    }

    @Test public void directionalResultSeparatesVisibleAndMetadataZoning() {
        DirectionalZoningDetector.Result result = DirectionalZoningDetector.Result.facing(
                "Residential Zone", "UTSZ", null, 90.0, null, null, 4.0, 0.8);
        assertEquals("Facing Zoning: Residential Zone", result.stampZoningText());
        assertEquals("Facing Zoning: Residential Zone\nLocation Zoning: "
                + DirectionalZoningDetector.TRANSPORTATION_ZONE, result.metadataZoningText());
        DirectionalZoningDetector.Result unstable = result.withoutFacing(
                DirectionalZoningDetector.Reason.UNSTABLE_DIRECTION);
        assertFalse(unstable.reliable);
        assertEquals(null, unstable.facingZoningName);
        assertEquals(DirectionalZoningDetector.TRANSPORTATION_ZONE,
                unstable.locationZoningName);

        DirectionalZoningDetector.Result normal = DirectionalZoningDetector.Result.location(
                "Residential Zone", null, DirectionalZoningDetector.Reason.NORMAL_LOCATION_ZONING);
        assertEquals("Zoning: Residential Zone", normal.stampZoningText());
        assertEquals(normal.stampZoningText(), normal.metadataZoningText());
    }

    @Test public void metadataParserKeepsFacingAndLocationZoningSeparate() {
        ZoningMetadata directional = ZoningMetadata.parse(
                "Bearing: 90 degrees\nFacing Zoning: Residential Zone\nLocation Zoning: UTSZ");
        assertEquals("", directional.zoning);
        assertEquals("Residential Zone", directional.facingZoning);
        assertEquals("UTSZ", directional.locationZoning);

        ZoningMetadata normal = ZoningMetadata.parse("Zoning: Agricultural Zone");
        assertEquals("Agricultural Zone", normal.zoning);
        assertEquals("", normal.facingZoning);
        assertEquals("", normal.locationZoning);
    }

    @Test public void sideFacingAllowsThirtyDegreesEitherSideOfPerpendicular() {
        assertFalse(DirectionalZoningDetector.isPerpendicular(59, false));
        assertTrue(DirectionalZoningDetector.isPerpendicular(60, false));
        assertTrue(DirectionalZoningDetector.isPerpendicular(120, false));
        assertFalse(DirectionalZoningDetector.isPerpendicular(121, false));
    }

    @Test public void staleDirectionalRequestsAreRejected() {
        assertTrue(DirectionalZoningDetector.isRequestCurrent(4, 4, 500, 1, 90.0, 95.0));
        assertFalse(DirectionalZoningDetector.isRequestCurrent(3, 4, 500, 1, 90.0, 90.0));
        assertFalse(DirectionalZoningDetector.isRequestCurrent(4, 4, 2500, 1, 90.0, 90.0));
        assertTrue(DirectionalZoningDetector.isRequestCurrent(4, 4, 500, 2, 90.0, 90.0));
        assertFalse(DirectionalZoningDetector.isRequestCurrent(4, 4, 500,
                DirectionalZoningDetector.MAX_REQUEST_MOVEMENT_METRES + 0.1, 90.0, 90.0));
        assertFalse(DirectionalZoningDetector.isRequestCurrent(4, 4, 500, 1, 90.0, 120.0));
        assertFalse(DirectionalZoningDetector.isRequestCurrent(4, 4, 500, 1, 90.0, null));
        assertTrue(DirectionalZoningDetector.isRequestCurrent(4, 4, 500, 1, null, null));
    }

    @Test public void straightRoadHasDominantAxis() {
        byte[] road = polygon(-5, -50, 5, -50, 5, 50, -5, 50);
        DirectionalZoningDetector.RoadAxis axis =
                DirectionalZoningDetector.localRoadAxis(road, 0, 0);
        assertTrue(axis != null);
        assertEquals(0.0, axis.directionDegrees, 0.0001);
        assertTrue(axis.confidence > 0.9);
    }

    @Test public void fourWayIntersectionAndRoundaboutAreAmbiguous() {
        byte[] intersection = polygon(
                -5, -50, 5, -50, 5, -5, 50, -5, 50, 5, 5, 5,
                5, 50, -5, 50, -5, 5, -50, 5, -50, -5, -5, -5);
        DirectionalZoningDetector.RoadAxis cross =
                DirectionalZoningDetector.localRoadAxis(intersection, 0, 0);
        assertTrue(cross != null && cross.confidence < 0.55);

        double[] circle = new double[32];
        for (int i = 0; i < 16; i++) {
            circle[i * 2] = Math.cos(Math.toRadians(i * 22.5)) * 20;
            circle[i * 2 + 1] = Math.sin(Math.toRadians(i * 22.5)) * 20;
        }
        DirectionalZoningDetector.RoadAxis roundabout =
                DirectionalZoningDetector.localRoadAxis(polygon(circle), 0, 0);
        assertTrue(roundabout != null && roundabout.confidence < 0.55);
    }

    @Test public void roadBoundaryDistanceIsMeasuredFromThePolygonEdge() {
        byte[] road = polygon(-5, -50, 5, -50, 5, 50, -5, 50);
        assertEquals(2.0, DirectionalZoningDetector.distanceToGeometry(road, 7, 0), 0.0001);
        assertEquals(5.0, DirectionalZoningDetector.distanceToGeometry(road, 10, 0), 0.0001);
    }

    @Test public void reusableMapGeometryDecodesBoundsAndBoundaryPoints() {
        byte[] encoded = polygon(10, 20, 30, 20, 30, 40, 10, 40);
        java.util.List<double[]> rings = ZoningGeometry.decode(encoded);
        assertEquals(1, rings.size());
        assertTrue(ZoningGeometry.contains(rings, 20, 30));
        assertTrue(ZoningGeometry.contains(rings, 10, 30));
        assertFalse(ZoningGeometry.contains(rings, 9, 30));
        assertTrue(java.util.Arrays.equals(
                new double[]{10, 20, 30, 40}, ZoningGeometry.bounds(rings)));
        double[] nearest = ZoningGeometry.nearestBoundaryPoint(rings, 0, 30);
        assertEquals(10.0, nearest[0], 0.0001);
        assertEquals(30.0, nearest[1], 0.0001);
        assertEquals(10.0, nearest[2], 0.0001);
    }

    @Test public void restoredDirectionalStateKeepsZoningSeparation() {
        DirectionalZoningDetector.Result result = DirectionalZoningDetector.Result.restored(
                "UTSZ", "Residential Zone", true, 0.8);
        assertTrue(result.reliable);
        assertEquals("Residential Zone", result.facingZoningName);
        assertEquals(DirectionalZoningDetector.TRANSPORTATION_ZONE, result.locationZoningName);
        assertEquals("Facing Zoning: Residential Zone", result.stampZoningText());
    }

    @Test public void rayConsensusSelectsTheFirstZoneEvenWhenItIsVeryThin() {
        ZoningLookup.Feature road = feature(1, "UTSZ", polygon(-5, -100, 5, -100, 5, 100, -5, 100));
        ZoningLookup.Feature sliver = feature(2, "Commercial Zone", polygon(8.13, -100, 8.23, -100, 8.23, 100, 8.13, 100));
        ZoningLookup.Feature residential = feature(3, "Residential Zone", polygon(10, -100, 80, -100, 80, 100, 10, 100));
        DirectionalZoningDetector.Candidate result = DirectionalZoningDetector.consensusAdjacentZone(
                Arrays.asList(road, sliver, residential), road.id, 0, 0, 90);
        assertTrue(result != null);
        assertEquals("Commercial Zone", result.zoneName);
        assertTrue(result.votes >= 3);
    }

    @Test public void centerRayKeepsNarrowRoadsideZoneFromBeingOutvoted() {
        ZoningLookup.Feature road = feature(1, "UTSZ",
                polygon(-5, -100, 5, -100, 5, 100, -5, 100));
        ZoningLookup.Feature narrow = feature(2, "Commercial Zone",
                polygon(8, -0.2, 9, -0.2, 9, 0.2, 8, 0.2));
        ZoningLookup.Feature residential = feature(3, "Residential Zone",
                polygon(10, -100, 80, -100, 80, 100, 10, 100));
        DirectionalZoningDetector.Candidate result = DirectionalZoningDetector.consensusAdjacentZone(
                Arrays.asList(road, narrow, residential), road.id, 0, 0, 90);
        assertTrue(result != null);
        assertEquals("Commercial Zone", result.zoneName);
        assertEquals(1, result.votes);
    }

    @Test public void facingZoneUsesFirstExitFromAConnectedRoadPolygon() {
        ZoningLookup.Feature connectedRoad = feature(1, "UTSZ", polygon(
                -5, -5, 5, -5, 5, 5, 20, 5, 20, -5, 30, -5, 30, 15, -5, 15));
        ZoningLookup.Feature betweenRoads = feature(2, "Residential Zone",
                polygon(6, -4, 19, -4, 19, 4, 6, 4));
        DirectionalZoningDetector.Candidate result = DirectionalZoningDetector.consensusAdjacentZone(
                Arrays.asList(connectedRoad, betweenRoads), connectedRoad.id, 0, 0, 90);
        assertTrue(result != null);
        assertEquals("Residential Zone", result.zoneName);
    }

    @Test public void facingZoneStopsTwentyMetresBeyondTheRoadEdge() {
        ZoningLookup.Feature road = feature(1, "UTSZ",
                polygon(-5, -100, 5, -100, 5, 100, -5, 100));
        ZoningLookup.Feature tooFar = feature(2, "Residential Zone",
                polygon(25.1, -100, 40, -100, 40, 100, 25.1, 100));
        DirectionalZoningDetector.Candidate result = DirectionalZoningDetector.consensusAdjacentZone(
                Arrays.asList(road, tooFar), road.id, 0, 0, 90);
        assertEquals(null, result);
    }

    @Test public void rayConsensusContinuesAcrossDividedRoadCarriageways() {
        ZoningLookup.Feature road = feature(1, "UTSZ", polygon(-5, -100, 5, -100, 5, 100, -5, 100));
        ZoningLookup.Feature secondCarriageway = feature(2, "UTSZ", polygon(9, -100, 15, -100, 15, 100, 9, 100));
        ZoningLookup.Feature residential = feature(3, "Residential Zone", polygon(16, -100, 80, -100, 80, 100, 16, 100));
        DirectionalZoningDetector.Candidate result = DirectionalZoningDetector.consensusAdjacentZone(
                Arrays.asList(road, secondCarriageway, residential), road.id, 0, 0, 90);
        assertTrue(result != null);
        assertEquals("Residential Zone", result.zoneName);
    }

    @Test public void rayConsensusUsesMajorityWhenCenterRayCrossesMapGap() {
        ZoningLookup.Feature road = feature(1, "UTSZ",
                polygon(-5, -100, 5, -100, 5, 100, -5, 100));
        ZoningLookup.Feature upper = feature(2, "Residential Zone",
                polygon(6, 1, 80, 1, 80, 100, 6, 100));
        ZoningLookup.Feature lower = feature(3, "Residential Zone",
                polygon(6, -100, 80, -100, 80, -1, 6, -1));
        DirectionalZoningDetector.Candidate result = DirectionalZoningDetector.consensusAdjacentZone(
                Arrays.asList(road, upper, lower), road.id, 0, 0, 90);
        assertTrue(result != null);
        assertEquals("Residential Zone", result.zoneName);
        assertTrue(result.votes >= 3);
    }

    private static ZoningLookup.Feature feature(long id, String name, byte[] geometry) {
        return new ZoningLookup.Feature(id, name, name, ZoningNameFormatter.format(name), geometry);
    }

    private static byte[] polygon(double... coordinates) {
        int points = coordinates.length / 2;
        ByteBuffer buffer = ByteBuffer.allocate(12 + points * 16).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(0x3142445A).putInt(1).putInt(points);
        for (double coordinate : coordinates) buffer.putDouble(coordinate);
        return buffer.array();
    }

    private static boolean isPerpendicular(double cameraBearing) {
        double angle = DirectionalZoningDetector.smallestAngleDifference(cameraBearing, 0);
        return angle >= DirectionalZoningDetector.PERPENDICULAR_MIN_DEGREES
                && angle <= DirectionalZoningDetector.PERPENDICULAR_MAX_DEGREES;
    }
}
