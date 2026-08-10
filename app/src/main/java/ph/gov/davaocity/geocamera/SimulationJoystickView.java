package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

public final class SimulationJoystickView extends View {
    interface Listener { void onInput(float x, float y); }

    private static final long REPEAT_MS = 100L;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;
    private boolean horizontalOnly;
    private boolean repeating;
    private float inputX;
    private float inputY;
    private final Runnable repeatInput = new Runnable() {
        @Override public void run() {
            if (!repeating) return;
            dispatchInput();
            postDelayed(this, REPEAT_MS);
        }
    };

    public SimulationJoystickView(Context context) { this(context, null); }

    public SimulationJoystickView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setClickable(true);
        setFocusable(true);
    }

    void setListener(Listener listener) { this.listener = listener; }

    void setHorizontalOnly(boolean horizontalOnly) {
        this.horizontalOnly = horizontalOnly;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float radius = Math.max(1f, Math.min(getWidth(), getHeight()) / 2f - dp(4));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(205, 32, 36, 40));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(Color.argb(190, 255, 255, 255));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setColor(Color.argb(95, 255, 255, 255));
        canvas.drawLine(cx - radius * 0.62f, cy, cx + radius * 0.62f, cy, paint);
        if (!horizontalOnly) {
            canvas.drawLine(cx, cy - radius * 0.62f, cx, cy + radius * 0.62f, paint);
        }
        float travel = radius * 0.55f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(245, 255, 255, 255));
        canvas.drawCircle(cx + inputX * travel, cy - inputY * travel,
                radius * 0.27f, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                updateInput(event.getX(), event.getY());
                repeating = true;
                dispatchInput();
                removeCallbacks(repeatInput);
                postDelayed(repeatInput, REPEAT_MS);
                return true;
            case MotionEvent.ACTION_MOVE:
                updateInput(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                repeating = false;
                removeCallbacks(repeatInput);
                inputX = inputY = 0f;
                invalidate();
                getParent().requestDisallowInterceptTouchEvent(false);
                if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private void updateInput(float x, float y) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float radius = Math.max(1f, Math.min(getWidth(), getHeight()) * 0.38f);
        float dx = (x - cx) / radius;
        float dy = (cy - y) / radius;
        if (horizontalOnly) dy = 0f;
        float length = (float) Math.hypot(dx, dy);
        if (length > 1f) { dx /= length; dy /= length; }
        if (Math.abs(dx) < 0.12f) dx = 0f;
        if (Math.abs(dy) < 0.12f) dy = 0f;
        inputX = dx;
        inputY = dy;
        invalidate();
    }

    private void dispatchInput() {
        if (listener != null && (inputX != 0f || inputY != 0f)) {
            listener.onInput(inputX, inputY);
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override protected void onDetachedFromWindow() {
        repeating = false;
        removeCallbacks(repeatInput);
        super.onDetachedFromWindow();
    }

    private float dp(int value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
