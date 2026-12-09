package app.neurolingua.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

final class PentagonDrawingView extends View {
    static final class Stroke {
        final List<float[]> points = new ArrayList<>();
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path referencePath = new Path();
    private final Path strokePath = new Path();
    private final List<Stroke> strokes = new ArrayList<>();
    private Stroke active;
    private float drawingTop;

    PentagonDrawingView(Context context) {
        super(context);
        setMinimumHeight(dp(420));
        setClickable(true);
        setContentDescription("Large drawing canvas with a reference of two intersecting pentagons");
        setBackgroundColor(Color.WHITE);
    }

    void clear() {
        strokes.clear();
        active = null;
        invalidate();
    }

    List<Stroke> strokes() {
        return new ArrayList<>(strokes);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (y < drawingTop) return false;
            getParent().requestDisallowInterceptTouchEvent(true);
            active = new Stroke();
            active.points.add(new float[]{x, y});
            strokes.add(active);
        } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && active != null) {
            active.points.add(new float[]{x, y});
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP && active != null) {
            active.points.add(new float[]{x, y});
            active = null;
            getParent().requestDisallowInterceptTouchEvent(false);
            performClick();
        } else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL && active != null) {
            strokes.remove(active);
            active = null;
            getParent().requestDisallowInterceptTouchEvent(false);
        }
        invalidate();
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float referenceHeight = dp(128);
        drawingTop = referenceHeight;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(238, 234, 245));
        canvas.drawRect(0, 0, getWidth(), referenceHeight, paint);
        paint.setColor(Color.rgb(48, 36, 63));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(3));
        float radius = Math.min(dp(42), getWidth() / 4f);
        float centerX = getWidth() / 2f;
        drawPentagon(canvas, centerX - radius * .55f, referenceHeight * .58f, radius);
        drawPentagon(canvas, centerX + radius * .55f, referenceHeight * .58f, radius);

        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(dp(14));
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("Reference: copy two intersecting pentagons",
                getWidth() / 2f, dp(24), paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(7));
        paint.setColor(Color.rgb(103, 67, 149));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        for (Stroke stroke : strokes) {
            if (stroke.points.isEmpty()) continue;
            strokePath.reset();
            float[] first = stroke.points.get(0);
            strokePath.moveTo(first[0], first[1]);
            for (int i = 1; i < stroke.points.size(); i++) {
                float[] point = stroke.points.get(i);
                strokePath.lineTo(point[0], point[1]);
            }
            canvas.drawPath(strokePath, paint);
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(Color.rgb(215, 205, 224));
        canvas.drawLine(0, referenceHeight, getWidth(), referenceHeight, paint);
        paint.setColor(Color.rgb(103, 67, 149));
        canvas.drawRoundRect(dp(6), referenceHeight + dp(6), getWidth() - dp(6),
                getHeight() - dp(6), dp(12), dp(12), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(dp(14));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Color.rgb(113, 103, 124));
        canvas.drawText("Draw both shapes here", getWidth() / 2f, referenceHeight + dp(25), paint);
    }

    private void drawPentagon(Canvas canvas, float cx, float cy, float radius) {
        referencePath.reset();
        for (int i = 0; i < 5; i++) {
            double angle = Math.toRadians(-90 + i * 72);
            float x = cx + (float) (Math.cos(angle) * radius);
            float y = cy + (float) (Math.sin(angle) * radius);
            if (i == 0) referencePath.moveTo(x, y);
            else referencePath.lineTo(x, y);
        }
        referencePath.close();
        canvas.drawPath(referencePath, paint);
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
