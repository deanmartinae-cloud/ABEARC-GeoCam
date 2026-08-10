package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

import androidx.appcompat.widget.AppCompatImageView;

public class ZoomableImageView extends AppCompatImageView {
    public interface SwipeListener { void onSwipeLeft(); void onSwipeRight(); }
    private SwipeListener swipeListener;
    private float downX = 0f;
    private float downY = 0f;
    private boolean handledSwipe = false;

    public void setSwipeListener(SwipeListener listener) { this.swipeListener = listener; }

    private final Matrix matrix = new Matrix();
    private final Matrix savedMatrix = new Matrix();
    private final float[] values = new float[9];
    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;
    private final PointF start = new PointF();
    private int mode = 0;
    private float minScale = 1f;
    private float maxScale = 5f;
    private boolean imageReady = false;

    public ZoomableImageView(Context c) { super(c); init(c); }
    public ZoomableImageView(Context c, AttributeSet a) { super(c, a); init(c); }
    public ZoomableImageView(Context c, AttributeSet a, int s) { super(c, a, s); init(c); }

    private void init(Context context) {
        setScaleType(ScaleType.MATRIX);
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                float current = getCurrentScale();
                float factor = detector.getScaleFactor();
                float target = current * factor;
                if (target < minScale) factor = minScale / current;
                if (target > maxScale) factor = maxScale / current;
                matrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                fixTranslation();
                setImageMatrix(matrix);
                return true;
            }
        });
        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (getCurrentScale() > minScale * 1.05f) resetZoom();
                else {
                    float factor = Math.min(2.5f, maxScale) / getCurrentScale();
                    matrix.postScale(factor, factor, e.getX(), e.getY());
                    fixTranslation();
                    setImageMatrix(matrix);
                }
                return true;
            }
        });
    }

    @Override public void setImageBitmap(Bitmap bm) {
        super.setImageBitmap(bm);
        imageReady = bm != null;
        post(this::resetZoom);
        setAlpha(0f);
        animate().alpha(1f).setDuration(180).start();
    }

    public void setImageBitmapInstant(Bitmap bm) {
        animate().cancel();
        super.setImageBitmap(bm);
        imageReady = bm != null;
        setAlpha(1f);
        post(this::resetZoom);
    }

    @Override public void setImageDrawable(Drawable drawable) {
        super.setImageDrawable(drawable);
        imageReady = drawable != null;
        post(this::resetZoom);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        post(this::resetZoom);
    }

    public void resetZoom() {
        Drawable d = getDrawable();
        if (d == null || getWidth() == 0 || getHeight() == 0) return;
        matrix.reset();
        int dw = d.getIntrinsicWidth();
        int dh = d.getIntrinsicHeight();
        if (dw <= 0 || dh <= 0) return;
        float scale = Math.min(getWidth() / (float) dw, getHeight() / (float) dh);
        minScale = scale;
        maxScale = scale * 5f;
        float dx = (getWidth() - dw * scale) / 2f;
        float dy = (getHeight() - dh * scale) / 2f;
        matrix.postScale(scale, scale);
        matrix.postTranslate(dx, dy);
        setImageMatrix(matrix);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!imageReady) return true;
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                savedMatrix.set(matrix);
                start.set(event.getX(), event.getY());
                downX = event.getX();
                downY = event.getY();
                handledSwipe = false;
                mode = 1;
                getParent().requestDisallowInterceptTouchEvent(getCurrentScale() > minScale * 1.05f);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                savedMatrix.set(matrix);
                mode = 2;
                getParent().requestDisallowInterceptTouchEvent(true);
                break;
            case MotionEvent.ACTION_MOVE:
                if (mode == 1 && !scaleDetector.isInProgress() && getCurrentScale() > minScale * 1.05f) {
                    matrix.set(savedMatrix);
                    matrix.postTranslate(event.getX() - start.x, event.getY() - start.y);
                    fixTranslation();
                    setImageMatrix(matrix);
                }
                break;
            case MotionEvent.ACTION_UP:
                if (!handledSwipe && swipeListener != null && getCurrentScale() <= minScale * 1.08f) {
                    float dx = event.getX() - downX;
                    float dy = event.getY() - downY;
                    if (Math.abs(dx) > Math.max(80f, getWidth() * 0.13f) && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                        handledSwipe = true;
                        if (dx < 0) swipeListener.onSwipeLeft(); else swipeListener.onSwipeRight();
                    }
                }
                mode = 0;
                getParent().requestDisallowInterceptTouchEvent(false);
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_UP:
                mode = 0;
                getParent().requestDisallowInterceptTouchEvent(false);
                break;
        }
        return true;
    }

    private float getCurrentScale() {
        matrix.getValues(values);
        return values[Matrix.MSCALE_X] == 0 ? 1f : values[Matrix.MSCALE_X];
    }

    private void fixTranslation() {
        Drawable d = getDrawable();
        if (d == null) return;
        matrix.getValues(values);
        float scale = values[Matrix.MSCALE_X];
        float transX = values[Matrix.MTRANS_X];
        float transY = values[Matrix.MTRANS_Y];
        float imgW = d.getIntrinsicWidth() * scale;
        float imgH = d.getIntrinsicHeight() * scale;
        float fixX = getFix(transX, getWidth(), imgW);
        float fixY = getFix(transY, getHeight(), imgH);
        if (fixX != 0 || fixY != 0) matrix.postTranslate(fixX, fixY);
    }

    private float getFix(float trans, float viewSize, float contentSize) {
        float minTrans, maxTrans;
        if (contentSize <= viewSize) {
            minTrans = maxTrans = (viewSize - contentSize) / 2f;
        } else {
            minTrans = viewSize - contentSize;
            maxTrans = 0f;
        }
        if (trans < minTrans) return minTrans - trans;
        if (trans > maxTrans) return maxTrans - trans;
        return 0f;
    }
}
