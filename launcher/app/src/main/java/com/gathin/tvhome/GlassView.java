package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * A translucent glass slab: soft sheen fill, bright top specular, crisp rim and a faint outer glow.
 * One instance floats over the grid and is moved with spring animations between tiles.
 */
public class GlassView extends View {

    /** Outer glow room around the tile border (dp); shared with MainActivity.onTileFocused/refitGlass. */
    static final float GLOW_INSET_DP = 10f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specular = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF innerRect = new RectF();
    private final float density;
    private float radius;
    /** Glow colour as 0xRRGGBB: white normally, or the focused app icon's dominant accent. */
    private int glowRgb = 0xFFFFFF;
    /** Glow strength: vivid coloured halo when accented, clean white glow otherwise. */
    private int glowAlpha = 0x60;
    /** glass_style rim or halo: no sheen and no fill, only the crisp rim (and, for halo, a prominent outer glow). */
    private boolean flat;
    private boolean halo;

    public GlassView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        radius = 20f * density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(3.5f * density);
        rim.setColor(0xFFFFFFFF);
        innerRim.setStyle(Paint.Style.STROKE);
        innerRim.setStrokeWidth(1.0f * density);
        innerRim.setColor(0xB3FFFFFF);
        glow.setStyle(Paint.Style.STROKE);
        // Cache the slab as a texture. The spring only changes translation, so the GPU can
        // move it without replaying clipPath and the glow on every frame. That path is
        // software-rendered on the MT5895 and is what makes the highlight crawl.
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    /** Tints the rim and the outer glow to the focused app's dominant colour; 0 restores crisp white. */
    void setAccent(int argb) {
        if (argb == 0) {
            glowRgb = 0xFFFFFF;
            glowAlpha = 0x68;
            rim.setColor(0xFFFFFFFF);
            innerRim.setColor(0xB3FFFFFF);
        } else {
            glowRgb = argb & 0xFFFFFF;
            glowAlpha = 0xD0;
            // Keep the border saturated and luminous (only ~16% lift toward white) so it stays
            // unmistakably synced with the app icon's dominant colour from TV viewing distance.
            int baseR = (glowRgb >> 16) & 0xFF;
            int baseG = (glowRgb >> 8) & 0xFF;
            int baseB = glowRgb & 0xFF;
            int r = (baseR * 5 + 255) / 6;
            int g = (baseG * 5 + 255) / 6;
            int b = (baseB * 5 + 255) / 6;
            rim.setColor(0xFF000000 | (r << 16) | (g << 8) | b);
            int ir = (baseR + 255 * 2) / 3;
            int ig = (baseG + 255 * 2) / 3;
            int ib = (baseB + 255 * 2) / 3;
            innerRim.setColor(0xCC000000 | (ir << 16) | (ig << 8) | ib);
        }
        invalidate();
    }

    /** One of Config's GLASS_* styles. */
    void setStyle(String style) {
        flat = Config.GLASS_RIM.equals(style) || Config.GLASS_HALO.equals(style);
        halo = Config.GLASS_HALO.equals(style);
        rim.setStrokeWidth((halo ? 3.5f : flat ? 2.5f : 2.0f) * density);
        invalidate();
    }

    void setRadius(float px) {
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
        float inset = GLOW_INSET_DP * density;   // room for the outer glow
        rect.set(inset, inset, getWidth() - inset, getHeight() - inset);

        // Outer glow: smooth quadratic falloff rings across the inset. Cached in hardware layer.
        if (!flat || halo) {
            int rings = 14;
            float step = inset / rings;
            glow.setStrokeWidth(step + 0.6f);
            for (int i = 0; i < rings; i++) {
                float o = step * (i + 0.5f);
                float t = 1f - (float) i / rings;
                int a = Math.round(glowAlpha * t * t);
                if (a <= 0) continue;
                glow.setColor((a << 24) | glowRgb);
                canvas.drawRoundRect(rect.left - o, rect.top - o, rect.right + o, rect.bottom + o, radius + o, radius + o, glow);
            }
        }
        if (flat) {
            canvas.drawRoundRect(rect, radius, radius, rim);
            float innerShift = rim.getStrokeWidth() * 0.5f;
            innerRect.set(rect.left + innerShift, rect.top + innerShift,
                    rect.right - innerShift, rect.bottom - innerShift);
            float innerRadius = Math.max(0f, radius - innerShift);
            canvas.drawRoundRect(innerRect, innerRadius, innerRadius, innerRim);
            return;
        }

        canvas.drawRoundRect(rect, radius, radius, fill);

        // Sheen across the top 45%: clipRect stays on the GPU (clipPath did not on the MT5895) and
        // the round rect under it keeps the top corners rounded with a flat bottom edge.
        canvas.save();
        canvas.clipRect(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.45f);
        canvas.drawRoundRect(rect, radius, radius, specular);
        canvas.restore();

        canvas.drawRoundRect(rect, radius, radius, rim);
    }
}
