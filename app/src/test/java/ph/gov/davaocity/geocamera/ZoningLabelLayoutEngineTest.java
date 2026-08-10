package ph.gov.davaocity.geocamera;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class ZoningLabelLayoutEngineTest {
    @Test public void higherPriorityLabelWinsCollision() {
        ZoningLabelCandidate low = candidate(1, 100, false, false, false, false,
                rect(10, 10, 90, 40));
        ZoningLabelCandidate high = candidate(2, 1000, false, true, false, false,
                rect(12, 12, 92, 42));
        List<ZoningLabelCandidate> labels = ZoningLabelLayoutEngine.layout(
                Arrays.asList(low, high), Collections.emptyList(), 16, Collections.emptySet(),
                300, 300);
        assertEquals(1, labels.size());
        assertEquals(2, labels.get(0).id);
    }

    @Test public void selectedFacingAndCurrentOutrankOrdinaryZoning() {
        assertTrue(candidate(1, 100, true, false, false, false, rect(0, 0, 1, 1)).priority
                > candidate(2, 10_000, false, false, false, false, rect(0, 0, 1, 1)).priority);
        assertTrue(candidate(3, 100, false, true, false, false, rect(0, 0, 1, 1)).priority
                > candidate(4, 10_000, false, false, false, false, rect(0, 0, 1, 1)).priority);
        assertTrue(candidate(5, 100, false, false, true, false, rect(0, 0, 1, 1)).priority
                > candidate(6, 10_000, false, false, false, false, rect(0, 0, 1, 1)).priority);
    }

    @Test public void nonOverlappingLabelsAreBothAccepted() {
        List<ZoningLabelCandidate> labels = ZoningLabelLayoutEngine.layout(
                Arrays.asList(
                        candidate(1, 100, false, false, false, false, rect(10, 10, 80, 40)),
                        candidate(2, 100, false, false, false, false, rect(100, 10, 170, 40))),
                Collections.emptyList(), 16, Collections.emptySet(), 300, 300);
        assertEquals(2, labels.size());
    }

    @Test public void labelsBelowMinimumZoomAreRejectedWithHysteresis() {
        ZoningLabelCandidate label = ordinary(1, 13.0, rect(10, 10, 80, 40));
        assertFalse(ZoningLabelLayoutEngine.passesZoomRule(label, 12.9, false));
        assertTrue(ZoningLabelLayoutEngine.passesZoomRule(label, 12.9,
                new HashSet<>(Collections.singletonList(1L)).contains(1L)));
        assertFalse(ZoningLabelLayoutEngine.passesZoomRule(label, 12.7, true));
    }

    @Test public void stableSortingUsesFeatureIdTieBreaker() {
        List<ZoningLabelCandidate> labels = ZoningLabelLayoutEngine.layout(
                Arrays.asList(ordinary(9, 11, rect(120, 10, 180, 40)),
                        ordinary(4, 11, rect(10, 10, 80, 40))),
                Collections.emptyList(), 16, Collections.emptySet(), 300, 300);
        assertEquals(4, labels.get(0).id);
        assertEquals(9, labels.get(1).id);
    }

    @Test public void previousVisibleLabelGetsStickinessBonus() {
        ZoningLabelCandidate previous = candidate(1, 100, false, false, false, true,
                rect(10, 10, 80, 40));
        ZoningLabelCandidate fresh = candidate(2, 100, false, false, false, false,
                rect(12, 12, 82, 42));
        List<ZoningLabelCandidate> labels = ZoningLabelLayoutEngine.layout(
                Arrays.asList(fresh, previous), Collections.emptyList(), 16,
                Collections.singleton(1L), 300, 300);
        assertEquals(1, labels.get(0).id);
    }

    @Test public void outsideViewportAndExclusionRectsRejectLabels() {
        ZoningLabelCandidate outside = ordinary(1, 11, rect(400, 400, 450, 430));
        ZoningLabelCandidate excluded = ordinary(2, 11, rect(10, 10, 70, 35));
        assertEquals(0, ZoningLabelLayoutEngine.layout(
                Arrays.asList(outside, excluded),
                Collections.singletonList(rect(0, 0, 100, 60)),
                16, Collections.emptySet(), 300, 300).size());
    }

    @Test public void geometryLabelPointUsesInteriorLargestPartAndSkipsInvalidGeometry() {
        List<double[]> rings = Collections.singletonList(
                new double[]{0, 0, 100, 0, 100, 100, 0, 100});
        double[] point = ZoningGeometry.labelPoint(rings, ZoningGeometry.bounds(rings));
        assertTrue(point != null);
        assertTrue(ZoningGeometry.contains(rings, point[0], point[1]));
        assertEquals(10_000.0, ZoningGeometry.area(rings), 0.0001);
        assertEquals(null, ZoningGeometry.labelPoint(Collections.emptyList(), null));
    }

    private static ZoningLabelCandidate ordinary(long id, double minZoom,
                                                 ScreenCollisionRect rect) {
        return new ZoningLabelCandidate(id, "Residential Zone",
                new String[]{"Residential Zone"}, "Residential Zone",
                0, 0, 100_000, minZoom, null,
                (rect.left + rect.right) / 2f, (rect.top + rect.bottom) / 2f,
                rect, 12f, false, false, false, false,
                1000, 20, false);
    }

    private static ZoningLabelCandidate candidate(long id, double area,
                                                  boolean selected,
                                                  boolean facing,
                                                  boolean current,
                                                  boolean previous,
                                                  ScreenCollisionRect rect) {
        return new ZoningLabelCandidate(id, "Zone " + id, new String[]{"Zone " + id},
                "Zone", 0, 0, area, 11, null,
                (rect.left + rect.right) / 2f, (rect.top + rect.bottom) / 2f,
                rect, 12f, selected, facing, current, false,
                100, 20, previous);
    }

    private static ScreenCollisionRect rect(float left, float top, float right, float bottom) {
        return new ScreenCollisionRect(left, top, right, bottom);
    }
}
