package com.openterface.keymod.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

import com.openterface.keymod.ConnectionManager;

/**
 * A small draggable floating dot that shows BLE connection status.
 *
 * <p>Colors:
 * <ul>
 *   <li>Green: Connected</li>
 *   <li>Yellow: Connecting</li>
 *   <li>Gray: Disconnected</li>
 *   <li>Red: Error</li>
 * </ul>
 *
 * <p>Behavior:
 * <ul>
 *   <li>Drag to move around screen</li>
 *   <li>Tap to show quick action popup</li>
 *   <li>Long press to minimize (shrink to smaller size)</li>
 *   <li>Snap to nearest edge when released</li>
 * </ul>
 */
public class FloatingDotView extends View {

    private static final String TAG = "FloatingDotView";

    // Size constants (in pixels)
    private static final int DOT_SIZE_DP = 40;
    private static final int DOT_SIZE_MINIMIZED_DP = 24;
    private static final int DOT_PADDING_DP = 4;

    // Colors
    private static final int COLOR_CONNECTED = 0xFF4CAF50;    // Green
    private static final int COLOR_CONNECTING = 0xFFFFEB3B;   // Yellow
    private static final int COLOR_DISCONNECTED = 0xFF9E9E9E; // Gray
    private static final int COLOR_ERROR = 0xFFF44336;        // Red

    // Animation
    private static final long SNAP_ANIMATION_DURATION_MS = 200;

    private final Paint dotPaint;
    private final Paint borderPaint;
    private final int dotSizePx;
    private final int dotSizeMinimizedPx;
    private final int dotPaddingPx;

    private int currentColor = COLOR_DISCONNECTED;
    private boolean isMinimized = false;
    private boolean isDragging = false;

    // Drag tracking
    private float lastTouchX;
    private float lastTouchY;
    private float dragStartX;
    private float dragStartY;
    private static final int DRAG_THRESHOLD = 10; // pixels

    // Listeners
    private OnDotEventListener dotEventListener;

    public interface OnDotEventListener {
        void onDotTap();
        void onDotLongPress();
        void onDotMoved(int x, int y);
    }

    public FloatingDotView(Context context) {
        super(context);

        float density = context.getResources().getDisplayMetrics().density;
        dotSizePx = (int) (DOT_SIZE_DP * density);
        dotSizeMinimizedPx = (int) (DOT_SIZE_MINIMIZED_DP * density);
        dotPaddingPx = (int) (DOT_PADDING_DP * density);

        dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(currentColor);

        borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(2 * density);
        borderPaint.setColor(0xFFFFFFFF);
        borderPaint.setAlpha(180);

        setFocusable(false);
        setFocusableInTouchMode(false);
    }

    public void setDotEventListener(OnDotEventListener listener) {
        this.dotEventListener = listener;
    }

    public void updateConnectionState(ConnectionManager.ConnectionState state) {
        int newColor;
        switch (state) {
            case CONNECTED:
                newColor = COLOR_CONNECTED;
                break;
            case CONNECTING:
                newColor = COLOR_CONNECTING;
                break;
            case ERROR:
                newColor = COLOR_ERROR;
                break;
            default:
                newColor = COLOR_DISCONNECTED;
                break;
        }

        if (currentColor != newColor) {
            currentColor = newColor;
            dotPaint.setColor(currentColor);
            invalidate();
        }
    }

    public void setMinimized(boolean minimized) {
        if (isMinimized != minimized) {
            isMinimized = minimized;
            requestLayout();
        }
    }

    public boolean isMinimized() {
        return isMinimized;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int size = isMinimized ? dotSizeMinimizedPx : dotSizePx;
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int width = getWidth();
        int height = getHeight();
        float centerX = width / 2f;
        float centerY = height / 2f;
        float radius = (Math.min(width, height) / 2f) - dotPaddingPx;

        // Draw shadow
        canvas.drawCircle(centerX, centerY + 2, radius, borderPaint);

        // Draw main dot
        canvas.drawCircle(centerX, centerY, radius, dotPaint);

        // Draw border
        canvas.drawCircle(centerX, centerY, radius, borderPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                lastTouchX = event.getRawX();
                lastTouchY = event.getRawY();
                dragStartX = event.getRawX();
                dragStartY = event.getRawY();
                isDragging = false;
                return true;

            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - lastTouchX;
                float dy = event.getRawY() - lastTouchY;

                // Check if we've moved enough to start dragging
                if (!isDragging) {
                    float totalDist = (float) Math.sqrt(
                        Math.pow(event.getRawX() - dragStartX, 2) +
                        Math.pow(event.getRawY() - dragStartY, 2)
                    );
                    if (totalDist > DRAG_THRESHOLD) {
                        isDragging = true;
                    }
                }

                if (isDragging) {
                    // Move the view
                    setX(getX() + dx);
                    setY(getY() + dy);

                    lastTouchX = event.getRawX();
                    lastTouchY = event.getRawY();

                    if (dotEventListener != null) {
                        dotEventListener.onDotMoved((int) getX(), (int) getY());
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (isDragging) {
                    // Snap to nearest edge
                    snapToEdge();
                    performHapticFeedback();
                } else {
                    // It was a tap
                    performClick();
                    if (dotEventListener != null) {
                        dotEventListener.onDotTap();
                    }
                }
                isDragging = false;
                return true;

            case MotionEvent.ACTION_CANCEL:
                isDragging = false;
                return true;
        }

        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void snapToEdge() {
        if (getParent() == null) return;

        View parent = (View) getParent();
        int parentWidth = parent.getWidth();
        int viewWidth = getWidth();
        float currentX = getX();

        // Determine nearest edge
        float targetX;
        if (currentX + viewWidth / 2f < parentWidth / 2f) {
            // Snap to left
            targetX = dotPaddingPx;
        } else {
            // Snap to right
            targetX = parentWidth - viewWidth - dotPaddingPx;
        }

        // Animate snap
        animate()
            .x(targetX)
            .setDuration(SNAP_ANIMATION_DURATION_MS)
            .setInterpolator(new AccelerateDecelerateInterpolator())
            .start();
    }

    private void performHapticFeedback() {
        Vibrator vibrator = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator != null && vibrator.hasVibrator()) {
            vibrator.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE));
        }
    }
}
