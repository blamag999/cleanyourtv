package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * Lightweight floating focus ring (Google TV / PS5 style): a transparent gap around the tile edge
 * lets the wallpaper separate bright/white tiles naturally, framed by a crisp concentric outer ring
 * and a soft low-cost outer halo. Cached on a hardware layer so moving focus only translates one
 * GPU texture with zero per-tile redraws.
 */
public class GlassView extends View {

    /** Outer room around the tile border (dp); shared with MainActivity.onTileFocused/refitGlass. */
    static final float GLOW_INSET_DP = 12f;

    /** Transparent breathing gap between the tile edge and the floating focus ring (dp). */
    private static final float RING_GAP_DP = 3.5f;

    /** Default crisp sky-cyan accent for neutral/white/black tiles so white tiles stay clearly visible. */
    private static final int DEFAULT_ACCENT_RGB = 0x38BDF8;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specular = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF outerRect = new RectF();
    private final float[] hsv = new float[3];
    private final float density;
    private float radius;
    /** Glow and focus-ring colour as 0xRRGGBB: crisp sky-cyan by default, or vivid app accent. */
    private int glowRgb = DEFAULT_ACCENT_RGB;
    /** Glow strength for the soft outer halo. */
    private int glowAlpha = 0xA8;
    /** glass_style rim or halo: no sheen and no fill, only the floating ring (and soft halo). */
    private boolean flat;
    private boolean halo;

    public GlassView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        radius = 20f * density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(2.6f * density);
        rim.setColor(0xFF000000 | DEFAULT_ACCENT_RGB);
        glow.setStyle(Paint.Style.STROKE);
        // Cache the slab as a texture. The spring only changes translation, so the GPU can
        // move it without replaying the draw calls on every frame.
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    /**
     * Tints the floating ring and halo to a crisp, readable accent; neutral/white or 0 falls back
     * to sky-cyan so white tiles never blend into a white border.
     */
    void setAccent(int argb) {
        int nextRgb;
        int nextAlpha;
        int nextRim;
        if (argb == 0) {
            nextRgb = DEFAULT_ACCENT_RGB;
            nextAlpha = 0xA8;
            nextRim = 0xFF000000 | DEFAULT_ACCENT_RGB;
        } else {
            Color.colorToHSV(argb | 0xFF000000, hsv);
            if (hsv[1] < 0.25f) {
                nextRgb = DEFAULT_ACCENT_RGB;
                nextAlpha = 0xA8;
                nextRim = 0xFF000000 | DEFAULT_ACCENT_RGB;
            } else {
                // Preserve the app's hue while ensuring crisp luminance and clean saturation.
                hsv[1] = Math.max(hsv[1], 0.72f);
                hsv[2] = Math.max(hsv[2], 0.96f);
                nextRim = Color.HSVToColor(0xFF, hsv);
                nextRgb = nextRim & 0xFFFFFF;
                nextAlpha = 0xB8;
            }
        }
        if (nextRgb == glowRgb && nextAlpha == glowAlpha && nextRim == rim.getColor()) return;
        glowRgb = nextRgb;
        glowAlpha = nextAlpha;
        rim.setColor(nextRim);
        invalidate();
    }

    /** One of Config's GLASS_* styles. */
    void setStyle(String style) {
        flat = Config.GLASS_RIM.equals(style) || Config.GLASS_HALO.equals(style);
        halo = Config.GLASS_HALO.equals(style);
        rim.setStrokeWidth((halo ? 2.6f : flat ? 2.4f : 2.2f) * density);
        invalidate();
    }

    void setRadius(float px) {
        if (radius == px) return;
        radius = px;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        fill.setShader(new LinearGradient(0, 0, 0, h, 0x3DFFFFFF, 0x12FFFFFF, Shader.TileMode.CLAMP));
        specular.setShader(new LinearGradient(0, 0, 0, h * 0.45f, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float inset = GLOW_INSET_DP * density;
        rect.set(inset, inset, getWidth() - inset, getHeight() - inset);
        float gap = RING_GAP_DP * density;
        outerRect.set(rect.left - gap, rect.top - gap, rect.right + gap, rect.bottom + gap);
        float outerRadius = radius + gap;

        // 1. Lightweight soft outer halo (7 rings) outside the floating ring.
        if (!flat || halo) {
            float glowRoom = Math.max(2f * density, inset - gap);
            int rings = 7;
            float step = glowRoom / rings;
            glow.setStrokeWidth(step + 0.8f);
            for (int i = 0; i < rings; i++) {
                float o = step * (i + 0.5f);
                float t = 1f - (float) i / rings;
                int a = Math.round(glowAlpha * t * t);
                if (a <= 0) continue;
                glow.setColor((a << 24) | glowRgb);
                canvas.drawRoundRect(
                        outerRect.left - o, outerRect.top - o,
                        outerRect.right + o, outerRect.bottom + o,
                        outerRadius + o, outerRadius + o, glow);
            }
        }

        if (flat) {
            // 2. Crisp concentric floating focus ring separated by a transparent gap.
            canvas.drawRoundRect(outerRect, outerRadius, outerRadius, rim);
            return;
        }

        canvas.drawRoundRect(rect, radius, radius, fill);

        canvas.save();
        canvas.clipRect(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.45f);
        canvas.drawRoundRect(rect, radius, radius, specular);
        canvas.restore();

        canvas.drawRoundRect(outerRect, outerRadius, outerRadius, rim);
    }
}
