package app.neurolingua.mobile;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

final class PentagonEvaluator {
    static final class Result {
        final boolean valid;
        final int closedPolygonCount;
        final String summary;

        Result(boolean valid, int closedPolygonCount, String summary) {
            this.valid = valid;
            this.closedPolygonCount = closedPolygonCount;
            this.summary = summary;
        }
    }

    static Result evaluate(PentagonDrawingView view, Context context) {
        List<List<float[]>> polygons = new ArrayList<>();
        float closureThreshold = dp(context, 28);
        float epsilon = dp(context, 12);

        for (PentagonDrawingView.Stroke stroke : view.strokes()) {
            if (stroke.points.size() < 10) continue;
            float[] start = stroke.points.get(0);
            float[] end = stroke.points.get(stroke.points.size() - 1);
            if (distance(start, end) > closureThreshold) continue;

            List<float[]> simplified = simplifyClosedStroke(
                    new ArrayList<>(stroke.points), epsilon);
            if (simplified.size() >= 4 && simplified.size() <= 7) {
                if (simplified.size() >= 4 && simplified.size() <= 6) polygons.add(simplified);
            }
        }

        if (polygons.size() < 2) {
            return new Result(false, polygons.size(),
                    polygons.size() + " closed polygon(s) detected; 2 figures are required");
        }

        boolean valid = false;
        for (int first = 0; first < polygons.size() && !valid; first++) {
            for (int second = first + 1; second < polygons.size(); second++) {
                if (boundingBoxesIntersect(polygons.get(first), polygons.get(second))
                        && polygonEdgesIntersect(polygons.get(first), polygons.get(second))) {
                    valid = true;
                    break;
                }
            }
        }
        if (!valid) {
            return new Result(false, polygons.size(),
                    "2 closed polygons detected, but overlapping edges were not confirmed");
        }
        return new Result(true, polygons.size(),
                "2 closed 5-sided figures detected with valid intersection");
    }

    static List<float[]> ramerDouglasPeucker(List<float[]> points, float epsilon) {
        if (points.size() < 3) return new ArrayList<>(points);
        float[] start = points.get(0);
        float[] end = points.get(points.size() - 1);
        float maxDistance = -1;
        int index = -1;
        for (int i = 1; i < points.size() - 1; i++) {
            float distance = pointToSegmentDistance(points.get(i), start, end);
            if (distance > maxDistance) {
                index = i;
                maxDistance = distance;
            }
        }
        if (index == -1 || maxDistance <= epsilon) {
            List<float[]> result = new ArrayList<>();
            result.add(start);
            result.add(end);
            return result;
        }
        List<float[]> left = ramerDouglasPeucker(points.subList(0, index + 1), epsilon);
        List<float[]> right = ramerDouglasPeucker(points.subList(index, points.size()), epsilon);
        List<float[]> result = new ArrayList<>(left);
        result.remove(result.size() - 1);
        result.addAll(right);
        return result;
    }

    private static List<float[]> simplifyClosedStroke(List<float[]> points, float epsilon) {
        int farthest = 1;
        float maxDistance = -1;
        float[] start = points.get(0);
        for (int i = 1; i < points.size() - 1; i++) {
            float distance = distance(start, points.get(i));
            if (distance > maxDistance) {
                farthest = i;
                maxDistance = distance;
            }
        }

        List<float[]> firstArc = ramerDouglasPeucker(points.subList(0, farthest + 1), epsilon);
        List<float[]> secondArc = ramerDouglasPeucker(points.subList(farthest, points.size()), epsilon);
        List<float[]> result = new ArrayList<>(firstArc);
        for (int i = 1; i < secondArc.size() - 1; i++) result.add(secondArc.get(i));
        if (result.size() > 1 && distance(result.get(0), result.get(result.size() - 1)) < epsilon) {
            result.remove(result.size() - 1);
        }
        return result;
    }

    private static boolean boundingBoxesIntersect(List<float[]> first, List<float[]> second) {
        float[] a = bounds(first);
        float[] b = bounds(second);
        return a[0] <= b[2] && b[0] <= a[2] && a[1] <= b[3] && b[1] <= a[3];
    }

    private static float[] bounds(List<float[]> polygon) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (float[] point : polygon) {
            minX = Math.min(minX, point[0]);
            minY = Math.min(minY, point[1]);
            maxX = Math.max(maxX, point[0]);
            maxY = Math.max(maxY, point[1]);
        }
        return new float[]{minX, minY, maxX, maxY};
    }

    private static boolean polygonEdgesIntersect(List<float[]> first, List<float[]> second) {
        for (int i = 0; i < first.size(); i++) {
            float[] a = first.get(i);
            float[] b = first.get((i + 1) % first.size());
            for (int j = 0; j < second.size(); j++) {
                if (segmentsIntersect(a, b, second.get(j), second.get((j + 1) % second.size()))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean segmentsIntersect(float[] p1, float[] p2, float[] p3, float[] p4) {
        double d1 = cross(p3, p4, p1);
        double d2 = cross(p3, p4, p2);
        double d3 = cross(p1, p2, p3);
        double d4 = cross(p1, p2, p4);
        if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0))
                && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) return true;
        return onSegment(p1, p2, p3) || onSegment(p1, p2, p4)
                || onSegment(p3, p4, p1) || onSegment(p3, p4, p2);
    }

    private static boolean onSegment(float[] a, float[] b, float[] point) {
        return point[0] >= Math.min(a[0], b[0]) - 1
                && point[0] <= Math.max(a[0], b[0]) + 1
                && point[1] >= Math.min(a[1], b[1]) - 1
                && point[1] <= Math.max(a[1], b[1]) + 1
                && Math.abs(cross(a, b, point)) < 1;
    }

    private static double cross(float[] a, float[] b, float[] point) {
        return (b[0] - a[0]) * (point[1] - a[1])
                - (b[1] - a[1]) * (point[0] - a[0]);
    }

    private static float distance(float[] a, float[] b) {
        float dx = a[0] - b[0];
        float dy = a[1] - b[1];
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static float pointToSegmentDistance(float[] point, float[] start, float[] end) {
        float dx = end[0] - start[0];
        float dy = end[1] - start[1];
        if (dx == 0 && dy == 0) return distance(point, start);
        float t = ((point[0] - start[0]) * dx + (point[1] - start[1]) * dy)
                / (dx * dx + dy * dy);
        t = Math.max(0, Math.min(1, t));
        float[] projection = {start[0] + t * dx, start[1] + t * dy};
        return distance(point, projection);
    }

    private static float dp(Context context, int value) {
        return value * context.getResources().getDisplayMetrics().density;
    }

    private PentagonEvaluator() { }
}
