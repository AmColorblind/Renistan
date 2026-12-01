package android.graphics;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.io.File;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1, FILTER_BITMAP_FLAG = 2;
    public enum Align { LEFT, CENTER, RIGHT }
    public enum Cap { BUTT, ROUND, SQUARE }
    public enum Join { MITER, ROUND, BEVEL }
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    int color; Style style = Style.FILL; float strokeWidth, textSize = 12f; Align align = Align.LEFT; Cap cap = Cap.BUTT; Join join = Join.MITER;
    boolean fake; Typeface tf = Typeface.DEFAULT;
    static Font BOLD, REG;
    static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    static {
        try {
            BOLD = Font.createFont(Font.TRUETYPE_FONT, new File(System.getProperty("shim.font", "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf")));
            REG = Font.createFont(Font.TRUETYPE_FONT, new File("/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf"));
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    public Paint() { }
    public Paint(int flags) { }
    public void setColor(int c) { color = c; }
    public int getColor() { return color; }
    public void setStyle(Style s) { style = s; }
    public void setStrokeWidth(float w) { strokeWidth = w; }
    public void setStrokeCap(Cap c) { cap = c; }
    public void setStrokeJoin(Join j) { join = j; }
    public void setTextAlign(Align a) { align = a; }
    public void setTextSize(float s) { textSize = s; }
    public void setFakeBoldText(boolean b) { fake = b; }
    public void setTypeface(Typeface t) { tf = t; }
    public void setShader(Object s) { }
    public Font font() { return ((tf == Typeface.DEFAULT_BOLD || fake) ? BOLD : REG).deriveFont(textSize); }
    public float measureText(String s) { return (float) font().getStringBounds(s, FRC).getWidth(); }
    public float ascent() { LineMetrics m = font().getLineMetrics("Hg", FRC); return -m.getAscent(); }
    public float descent() { LineMetrics m = font().getLineMetrics("Hg", FRC); return m.getDescent(); }
}
