package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

public class QrScannerOverlayView extends View {
    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scanPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF frame = new RectF();
    private boolean scanning = false;
    private long scanStartMillis = 0L;

    public QrScannerOverlayView(Context context) {
        super(context);
        init();
    }

    public QrScannerOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        dimPaint.setColor(0x99000000);
        dimPaint.setStyle(Paint.Style.FILL);
        cornerPaint.setColor(GeoUtils.ACCURACY_GREEN);
        cornerPaint.setStyle(Paint.Style.STROKE);
        cornerPaint.setStrokeWidth(dp(5));
        cornerPaint.setStrokeCap(Paint.Cap.SQUARE);
        cornerPaint.setStrokeJoin(Paint.Join.MITER);
        scanPaint.setColor(0xCC00E676);
        scanPaint.setStyle(Paint.Style.STROKE);
        scanPaint.setStrokeWidth(dp(3));
        scanPaint.setShadowLayer(dp(6), 0, 0, 0xAA00E676);
        setLayerType(LAYER_TYPE_SOFTWARE, scanPaint);
    }

    public void setScanning(boolean scanning) {
        if (this.scanning == scanning) return;
        this.scanning = scanning;
        scanStartMillis = System.currentTimeMillis();
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(dp(240), Math.min(getWidth(), getHeight()) * 0.72f);
        float left = (getWidth() - size) / 2f;
        float top = (getHeight() - size) / 2f;
        frame.set(left, top, left + size, top + size);

        canvas.drawRect(0, 0, getWidth(), frame.top, dimPaint);
        canvas.drawRect(0, frame.bottom, getWidth(), getHeight(), dimPaint);
        canvas.drawRect(0, frame.top, frame.left, frame.bottom, dimPaint);
        canvas.drawRect(frame.right, frame.top, getWidth(), frame.bottom, dimPaint);

        float corner = size * 0.22f;
        canvas.drawLine(frame.left, frame.top + corner, frame.left, frame.top, cornerPaint);
        canvas.drawLine(frame.left, frame.top, frame.left + corner, frame.top, cornerPaint);
        canvas.drawLine(frame.right - corner, frame.top, frame.right, frame.top, cornerPaint);
        canvas.drawLine(frame.right, frame.top, frame.right, frame.top + corner, cornerPaint);
        canvas.drawLine(frame.right, frame.bottom - corner, frame.right, frame.bottom, cornerPaint);
        canvas.drawLine(frame.right, frame.bottom, frame.right - corner, frame.bottom, cornerPaint);
        canvas.drawLine(frame.left + corner, frame.bottom, frame.left, frame.bottom, cornerPaint);
        canvas.drawLine(frame.left, frame.bottom, frame.left, frame.bottom - corner, cornerPaint);

        if (scanning) {
            float progress = ((System.currentTimeMillis() - scanStartMillis) % 1400L) / 1400f;
            float y = frame.top + progress * frame.height();
            canvas.drawLine(frame.left + dp(14), y, frame.right - dp(14), y, scanPaint);
            postInvalidateOnAnimation();
        }
    }

    private float dp(int value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
