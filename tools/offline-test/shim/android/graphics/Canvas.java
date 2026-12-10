package android.graphics;
import java.awt.*;
import java.awt.font.GlyphVector;
import java.awt.geom.*;
public class Canvas {
    public final Graphics2D g;
    public Canvas(Graphics2D g) { this.g = g; g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE); }
    private void paintShape(Shape s, Paint p) {
        int a = (p.color >>> 24);
        if (a == 0) return;
        g.setColor(new Color(p.color, true));
        if (p.style == Paint.Style.FILL) { g.fill(s); return; }
        float w = p.strokeWidth; if (w <= 0) w = 1f;
        int cap = p.cap == Paint.Cap.ROUND ? BasicStroke.CAP_ROUND : (p.cap == Paint.Cap.SQUARE ? BasicStroke.CAP_SQUARE : BasicStroke.CAP_BUTT);
        int join = p.join == Paint.Join.ROUND ? BasicStroke.JOIN_ROUND : (p.join == Paint.Join.BEVEL ? BasicStroke.JOIN_BEVEL : BasicStroke.JOIN_MITER);
        g.setStroke(new BasicStroke(w, cap, join, 4f));
        g.draw(s);
    }
    public void drawPath(Path path, Paint p) { paintShape(path.p, p); }
    /** Cevrimdisi: saydam katman yok (etiketler testte opak cizilir). */
    public int saveLayerAlpha(RectF r, int alpha) { return 1; }
    public void restoreToCount(int n) { }
    public void drawCircle(float cx, float cy, float r, Paint p) { paintShape(new Ellipse2D.Float(cx - r, cy - r, 2 * r, 2 * r), p); }
    public void drawRoundRect(RectF r, float rx, float ry, Paint p) { paintShape(new RoundRectangle2D.Float(r.left, r.top, r.width(), r.height(), 2 * rx, 2 * ry), p); }
    public void drawRoundRect(float l, float t, float r, float b, float rx, float ry, Paint p) { paintShape(new RoundRectangle2D.Float(l, t, r - l, b - t, 2 * rx, 2 * ry), p); }
    public void drawRect(float l, float t, float r, float b, Paint p) { paintShape(new Rectangle2D.Float(l, t, r - l, b - t), p); }
    public void drawText(String s, float x, float y, Paint p) {
        Font f = p.font();
        float w = p.measureText(s);
        if (p.align == Paint.Align.CENTER) x -= w / 2f; else if (p.align == Paint.Align.RIGHT) x -= w;
        GlyphVector gv = f.createGlyphVector(Paint.FRC, s);
        Shape sh = gv.getOutline(x, y);
        paintShape(sh, p);
    }
}
