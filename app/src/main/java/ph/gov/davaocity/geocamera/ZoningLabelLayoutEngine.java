package ph.gov.davaocity.geocamera;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class ZoningLabelLayoutEngine {
    private ZoningLabelLayoutEngine() {}

    static List<ZoningLabelCandidate> layout(List<ZoningLabelCandidate> candidates,
                                             List<ScreenCollisionRect> exclusions,
                                             double zoom,
                                             Set<Long> previouslyVisible,
                                             float width,
                                             float height) {
        if (candidates == null || candidates.isEmpty()) return Collections.emptyList();
        Set<Long> previous = previouslyVisible == null
                ? Collections.emptySet() : previouslyVisible;
        List<ZoningLabelCandidate> eligible = new ArrayList<>();
        for (ZoningLabelCandidate candidate : candidates) {
            if (candidate == null || candidate.collisionRect == null) continue;
            if (candidate.collisionRect.isOutside(width, height)) continue;
            if (!passesZoomRule(candidate, zoom, previous.contains(candidate.id))) continue;
            if (candidate.collisionRect.intersectsAny(exclusions)) continue;
            eligible.add(candidate);
        }
        Collections.sort(eligible, ORDER);
        List<ZoningLabelCandidate> accepted = new ArrayList<>();
        List<ScreenCollisionRect> occupied = new ArrayList<>();
        int ordinaryCount = 0;
        for (ZoningLabelCandidate candidate : eligible) {
            if (!candidate.highPriority()
                    && ordinaryCount >= ZoningLabelConfig.MAX_ORDINARY_LABELS) continue;
            if (candidate.collisionRect.intersectsAny(occupied)) continue;
            accepted.add(candidate);
            occupied.add(candidate.collisionRect);
            if (!candidate.highPriority()) ordinaryCount++;
        }
        return accepted;
    }

    static boolean passesZoomRule(ZoningLabelCandidate candidate, double zoom,
                                  boolean previouslyVisible) {
        if (candidate.highPriority()) {
            return candidate.maxZoom == null || zoom <= candidate.maxZoom + ZoningLabelConfig.HYSTERESIS_ZOOM;
        }
        double enter = candidate.minZoom + (previouslyVisible ? -ZoningLabelConfig.HYSTERESIS_ZOOM : 0.0);
        if (zoom < enter) return false;
        return candidate.maxZoom == null || zoom <= candidate.maxZoom + ZoningLabelConfig.HYSTERESIS_ZOOM;
    }

    private static final Comparator<ZoningLabelCandidate> ORDER = (a, b) -> {
        int byPriority = Float.compare(b.priority, a.priority);
        if (byPriority != 0) return byPriority;
        int byName = String.valueOf(a.label).compareTo(String.valueOf(b.label));
        if (byName != 0) return byName;
        return Long.compare(a.id, b.id);
    };

    static Set<Long> idsOf(List<ZoningLabelCandidate> labels) {
        Set<Long> ids = new HashSet<>();
        if (labels != null) for (ZoningLabelCandidate label : labels) ids.add(label.id);
        return ids;
    }
}
