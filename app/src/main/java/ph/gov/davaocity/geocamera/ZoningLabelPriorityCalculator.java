package ph.gov.davaocity.geocamera;

final class ZoningLabelPriorityCalculator {
    private ZoningLabelPriorityCalculator() {}

    static float priority(ZoningLabelCandidate candidate) {
        float score = 100f;
        if (candidate.selected) score += 10_000f;
        if (candidate.facing) score += 8_000f;
        if (candidate.currentLocation) score += 6_000f;
        if (candidate.centerFeature) score += 900f;
        score += Math.min(900f, (float) Math.sqrt(Math.max(0d, candidate.areaSquareMetres)) * 0.18f);
        score += Math.min(600f, candidate.visibleAreaScore * 0.06f);
        score += Math.max(0f, 360f - candidate.distanceToCenter * 0.35f);
        if (candidate.previousVisible) score += ZoningLabelConfig.REPLACEMENT_PRIORITY_MARGIN;
        return score;
    }
}
