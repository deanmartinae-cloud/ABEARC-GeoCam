package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatImageView;

public class RoundedThumbnailImageView extends AppCompatImageView {
    private final Path clipPath = new Path();
    private final RectF bounds = new RectF();
    private float cornerRadius;

    public RoundedThumbnailImageView(Context context) {
        super(context);
        init();
    }

    public RoundedThumbnailImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public RoundedThumbnailImageView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        cornerRadius = dp(7);
    }

    public void setCornerRadiusDp(float radiusDp) {
        cornerRadius = dp(radiusDp);
        rebuildClipPath(getWidth(), getHeight());
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildClipPath(w, h);
    }

    @Override public void draw(Canvas canvas) {
        int save = canvas.save();
        canvas.clipPath(clipPath);
        super.draw(canvas);
        canvas.restoreToCount(save);
    }

    private void rebuildClipPath(int width, int height) {
        clipPath.reset();
        if (width <= 0 || height <= 0) return;
        bounds.set(0f, 0f, width, height);
        clipPath.addRoundRect(bounds, cornerRadius, cornerRadius, Path.Direction.CW);
        clipPath.close();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
