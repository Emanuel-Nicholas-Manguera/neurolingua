package app.neurolingua.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

final class ThreeStepCommandView extends View {
    interface StepListener {
        void onChanged(boolean circleTapped, boolean squareInTarget, boolean completeTapped);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF circle = new RectF();
    private final RectF square = new RectF();
    private final RectF target = new RectF();
    private boolean circleTapped;
    private boolean squareInTarget;
    private boolean draggingSquare;
    private boolean completeTapped;
    private RectF initialCircle = new RectF();
    private RectF initialSquare = new RectF();
    private RectF initialTarget = new RectF();
    private float dragDx;
    private float dragDy;
    private int completedPoints;
    private StepListener stepListener;

    ThreeStepCommandView(Context context) {
        super(context);
        setMinimumHeight(dp(260));
        setClickable(true);
        setContentDescription("Interactive three-step command");
    }

    void completeStep(Runnable onComplete) {
        completeTapped = true;
        if (circleTapped && squareInTarget) {
            completedPoints = 3;
        } else {
            int points = circleTapped ? 1 : 0;
            if (squareInTarget) points = 2;
            completedPoints = points;
        }
        notifyStepListener();
        invalidate();
        if (onComplete != null) onComplete.run();
    }

    void setStepListener(StepListener listener) {
        stepListener = listener;
        notifyStepListener();
    }

    void resetActions() {
        circleTapped = false;
        squareInTarget = false;
        completeTapped = false;
        completedPoints = 0;
        circle.set(initialCircle);
        square.set(initialSquare);
        target.set(initialTarget);
        notifyStepListener();
        invalidate();
    }

    int completedPoints() {
        return completedPoints;
    }

    String observationSummary() {
        return "Command steps: circle=" + (circleTapped ? "1" : "0")
                + ", square=" + (squareInTarget ? "1" : "0")
                + ", complete=" + (completeTapped && circleTapped && squareInTarget ? "1" : "0")
                + "; " + completedPoints + "/3 touch actions in sequence";
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        float inset = dp(18);
        float circleSize = Math.min(dp(74), (width - 4 * inset) / 3f);
        float squareSize = Math.min(dp(68), circleSize);
        circle.set(inset, height * .43f, inset + circleSize, height * .43f + circleSize);
        float middle = (width - squareSize) / 2f;
        square.set(middle, height * .43f, middle + squareSize, height * .43f + squareSize);
        target.set(width - squareSize - inset, height * .53f,
                width - inset, height * .53f + squareSize);
        initialCircle.set(circle);
        initialSquare.set(square);
        initialTarget.set(target);
        super.onSizeChanged(width, height, oldWidth, oldHeight);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!circleTapped && circle.contains(x, y)) {
                    circleTapped = true;
                    notifyStepListener();
                }
                if (circleTapped && square.contains(x, y)) {
                    draggingSquare = true;
                    dragDx = x - square.left;
                    dragDy = y - square.top;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (draggingSquare) {
                    float width = square.width();
                    float height = square.height();
                    square.left = x - dragDx;
                    square.top = y - dragDy;
                    square.right = square.left + width;
                    square.bottom = square.top + height;
                }
                break;
            case MotionEvent.ACTION_UP:
                if (draggingSquare) {
                    squareInTarget = RectF.intersects(square, target);
                    if (squareInTarget) {
                        square.offsetTo(target.centerX() - square.width() / 2,
                                target.centerY() - square.height() / 2);
                    }
                    draggingSquare = false;
                    getParent().requestDisallowInterceptTouchEvent(false);
                    notifyStepListener();
                }
                performClick();
                break;
            case MotionEvent.ACTION_CANCEL:
                if (draggingSquare) {
                    if (squareInTarget) square.offsetTo(target.left, target.top);
                    else square.set(initialSquare);
                    draggingSquare = false;
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                break;
        }
        invalidate();
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(235, 238, 246));
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), dp(18), dp(18), paint);

        paint.setColor(Color.rgb(66, 126, 210));
        canvas.drawCircle(circle.centerX(), circle.centerY(), circle.width() / 2, paint);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(dp(16));
        canvas.drawText(circleTapped ? "Tapped" : "Blue Circle",
                circle.centerX(), circle.centerY() + dp(6), paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(4));
        paint.setColor(Color.rgb(112, 67, 149));
        canvas.drawRoundRect(target, dp(12), dp(12), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(248, 190, 70));
        canvas.drawRect(square, paint);
        paint.setColor(Color.BLACK);
        paint.setTextSize(dp(13));
        canvas.drawText("Target", target.centerX(), target.bottom - dp(10), paint);
        paint.setTextSize(dp(14));
        canvas.drawText("Square", square.centerX(), square.centerY() + dp(5), paint);

    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void notifyStepListener() {
        if (stepListener != null) {
            stepListener.onChanged(circleTapped, squareInTarget, completeTapped);
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }
}
