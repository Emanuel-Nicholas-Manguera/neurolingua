package app.neurolingua.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class ObjectIllustrationView extends View {
    enum ObjectType { PENCIL, WATCH }

    private final ObjectType object;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    ObjectIllustrationView(Context context, ObjectType object) {
        super(context);
        this.object = object;
        setMinimumHeight(dp(108));
        setContentDescription(object == ObjectType.PENCIL ? "Illustration of a pencil" : "Illustration of a wristwatch");
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        paint.setStyle(Paint.Style.FILL);
        if (object == ObjectType.PENCIL) {
            canvas.save();
            canvas.rotate(-30, cx, cy);
            paint.setColor(Color.rgb(245, 194, 66));
            canvas.drawRoundRect(cx - dp(56), cy - dp(12), cx + dp(46), cy + dp(12),
                    dp(7), dp(7), paint);
            paint.setColor(Color.rgb(190, 86, 73));
            canvas.drawRect(cx - dp(62), cy - dp(12), cx - dp(48), cy + dp(12), paint);
            paint.setColor(Color.rgb(70, 65, 75));
            Path tip = new Path();
            tip.moveTo(cx + dp(46), cy - dp(12));
            tip.lineTo(cx + dp(65), cy);
            tip.lineTo(cx + dp(46), cy + dp(12));
            tip.close();
            canvas.drawPath(tip, paint);
            canvas.restore();
        } else {
            paint.setColor(Color.rgb(104, 79, 137));
            canvas.drawRoundRect(cx - dp(18), cy - dp(51), cx + dp(18), cy + dp(51),
                    dp(12), dp(12), paint);
            paint.setColor(Color.rgb(246, 245, 250));
            canvas.drawCircle(cx, cy, dp(36), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(4));
            paint.setColor(Color.rgb(103, 67, 149));
            canvas.drawCircle(cx, cy, dp(36), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeWidth(dp(3));
            canvas.drawLine(cx, cy, cx, cy - dp(20), paint);
            canvas.drawLine(cx, cy, cx + dp(15), cy + dp(8), paint);
            canvas.drawCircle(cx, cy, dp(4), paint);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
