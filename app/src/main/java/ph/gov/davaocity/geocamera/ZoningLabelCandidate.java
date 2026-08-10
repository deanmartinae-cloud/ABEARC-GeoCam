package ph.gov.davaocity.geocamera;

final class ZoningLabelCandidate {
    final long id;
    final String label;
    final String[] lines;
    final String category;
    final double labelX;
    final double labelY;
    final double areaSquareMetres;
    final double minZoom;
    final Double maxZoom;
    final float screenX;
    final float screenY;
    final ScreenCollisionRect collisionRect;
    final float textSize;
    final boolean selected;
    final boolean facing;
    final boolean currentLocation;
    final boolean centerFeature;
    final float visibleAreaScore;
    final float distanceToCenter;
    final boolean previousVisible;
    final float priority;

    ZoningLabelCandidate(long id, String label, String[] lines, String category,
                         double labelX, double labelY,
                         double areaSquareMetres, double minZoom, Double maxZoom,
                         float screenX, float screenY, ScreenCollisionRect collisionRect,
                         float textSize,
                         boolean selected, boolean facing, boolean currentLocation,
                         boolean centerFeature, float visibleAreaScore, float distanceToCenter,
                         boolean previousVisible) {
        this.id = id;
        this.label = label;
        this.lines = lines;
        this.category = category;
        this.labelX = labelX;
        this.labelY = labelY;
        this.areaSquareMetres = areaSquareMetres;
        this.minZoom = minZoom;
        this.maxZoom = maxZoom;
        this.screenX = screenX;
        this.screenY = screenY;
        this.collisionRect = collisionRect;
        this.textSize = textSize;
        this.selected = selected;
        this.facing = facing;
        this.currentLocation = currentLocation;
        this.centerFeature = centerFeature;
        this.visibleAreaScore = visibleAreaScore;
        this.distanceToCenter = distanceToCenter;
        this.previousVisible = previousVisible;
        this.priority = ZoningLabelPriorityCalculator.priority(this);
    }

    boolean highPriority() {
        return selected || facing || currentLocation;
    }
}
