package android.graphics;
import java.awt.geom.*;
public class Path {
    public enum Direction { CW, CCW }
    public enum Op { DIFFERENCE, INTERSECT, UNION, XOR, REVERSE_DIFFERENCE }
    public Path2D.Float p = new Path2D.Float(Path2D.WIND_NON_ZERO);
    public Path() { }
    public void reset() { p = new Path2D.Float(Path2D.WIND_NON_ZERO); }
    public void moveTo(float x, float y) { p.moveTo(x, y); }
    public void lineTo(float x, float y) { p.lineTo(x, y); }
    public void cubicTo(float a, float b, float c, float d, float e, float f) { p.curveTo(a, b, c, d, e, f); }
    public void close() { p.closePath(); }
    public void addCircle(float cx, float cy, float r, Direction d) { p.append(new Ellipse2D.Float(cx - r, cy - r, 2 * r, 2 * r), false); }
    public void addRect(float l, float t, float r, float b, Direction d) { p.append(new Rectangle2D.Float(l, t, r - l, b - t), false); }
    public void arcTo(RectF o, float start, float sweep) {
        p.append(new Arc2D.Float(o.left, o.top, o.width(), o.height(), -start, -sweep, Arc2D.OPEN), true);
    }
    public boolean op(Path a, Path b, Op op) {
        Area x = new Area(a.p), y = new Area(b.p);
        switch (op) { case DIFFERENCE: x.subtract(y); break; case INTERSECT: x.intersect(y); break; case UNION: x.add(y); break; default: x.exclusiveOr(y); }
        p = new Path2D.Float(x);
        return true;
    }
}
