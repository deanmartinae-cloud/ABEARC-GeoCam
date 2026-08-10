package ph.gov.davaocity.geocamera;

final class ScreenCollisionRect {
    final float left;
    final float top;
    final float right;
    final float bottom;

    ScreenCollisionRect(float left, float top, float right, float bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    boolean intersects(ScreenCollisionRect other) {
        return other != null
                && left < other.right
                && right > other.left
                && top < other.bottom
                && bottom > other.top;
    }

    boolean intersectsAny(Iterable<ScreenCollisionRect> others) {
        for (ScreenCollisionRect other : others) if (intersects(other)) return true;
        return false;
    }

    boolean isOutside(float width, float height) {
        return right < 0f || bottom < 0f || left > width || top > height;
    }
}
