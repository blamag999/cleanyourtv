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
 * High-contrast floating focus frame: a dark contrast channel hugs the tile edge so white or bright
 * app tiles never wash out the border, framed by a vivid outer focus ring and a soft outer halo.
 * One instance floats over the grid and is moved with spring animations between tiles.
 */
public class GlassView extends View {

    /** Outer glow room around the tile border (dp); shared with MainActivity.onTileFocused/refitGlass. */
    static final float GLOW_INSET_DP = 12f;

    /** Default electric sky-cyan focus colour used for neutral/white/black tiles so focus never blends into white. */
    private static final int DEFAULT_ACCENT_RGB = 0x38BDF8;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specular = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint contrastChannel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF outerRect = new RectF();
    private final float[] hsv = new float[3];
    private final float density;
    private float radius;
    /** Glow and focus-ring colour as 0xRRGGBB: vivid sky-cyan by default, or saturated app accent. */
    private int glowRgb = DEFAULT_ACCENT_RGB;
    /** Glow strength for the outer halo. */
    private int glowAlpha = 0xC8;
    /** glass_style rim or halo: no sheen and no fill, only the dual-ring focus frame (and outer halo). */
    private boolean flat;
    private boolean halo;

    public GlassView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        radius = 20f * density;
        contrastChannel.setStyle(Paint.Style.STROKE);
        contrastChannel.setStrokeWidth(3.0f * density);
        contrastChannel.setColor(0xF00A0F1A);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(3.5f * density);
        rim.setColor(0xFF000000 | DEFAULT_ACCENT_RGB);
        glow.setStyle(Paint.Style.STROKE);
        // Cache the slab as a texture. The spring only changes translation, so the GPU can
        // move it without replaying clipPath and the glow on every frame. That path is
        // software-rendered on the MT5895 and is what makes the highlight crawl.
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    /**
     * Tints the outer ring and halo to a vivid, high-contrast accent; neutral/white or 0 falls back
     * to electric sky-cyan so white app tiles stay unmistakably highlighted.
     */
    void setAccent(int argb) {
        if (argb == 0) {
            glowRgb = DEFAULT_ACCENT_RGB;
            glowAlpha = 0xC8;
            rim.setColor(0xFF000000 | DEFAULT_ACCENT_RGB);
        } else {
            Color.colorToHSV(argb | 0xFF000000, hsv);
            if (hsv[1] < 0.25f) {
                glowRgb = DEFAULT_ACCENT_RGB;
                glowAlpha = 0xC8;
                rim.setColor(0xFF000000 | DEFAULT_ACCENT_RGB);
            } else {
                // Keep hue synced with the app, but guarantee high saturation and brightness so it
                // never washes out into pale white or muddy dark on TV screens.
                hsv[1] = Math.max(hsv[1], 0.78f);
                hsv[2] = Math.max(hsv[2], 0.96f);
                int vivid = Color.HSVToColor(0xFF, hsv);
                glowRgb = vivid & 0xFFFFFF;
                glowAlpha = 0xD0;
                rim.setColor(vivid);
            }
        }
        invalidate();
    }

    /** One of Config's GLASS_* styles. */
    void setStyle(String style) {
        flat = Config.GLASS_RIM.equals(style) || Config.GLASS_HALO.equals(style);
        halo = Config.GLASS_HALO.equals(style);
        rim.setStrokeWidth((halo ? 3.5f : flat ? 3.0f : 2.5f) * density);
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
        float inset = GLOW_INSET_DP * density;   // room for the floating ring + outer glow
        rect.set(inset, inset, getWidth() - inset, getHeight() - inset);
        float ringOffset = 3.0f * density;
        outerRect.set(rect.left - ringOffset, rect.top - ringOffset,
                rect.right + ringOffset, rect.bottom + ringOffset);
        float outerRadius = radius + ringOffset;

        // 1. Outer glow: smooth quadratic falloff rings outside the floating focus ring.
        if (!flat || halo) {
            float glowRoom = Math.max(2f * density, inset - ringOffset);
            int rings = 12;
            float step = glowRoom / rings;
            glow.setStrokeWidth(step + 0.6f);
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
            // 2. Dark contrast channel hugging the tile edge: separates bright/white tiles from the focus ring.
            canvas.drawRoundRect(rect, radius, radius, contrastChannel);
            // 3. Crisp vivid floating focus ring outside the dark channel.
            canvas.drawRoundRect(outerRect, outerRadius, outerRadius, rim);
            return;
        }

        canvas.drawRoundRect(rect, radius, radius, fill);

        // Sheen across the top 45%: clipRect stays on the GPU (clipPath did not on the MT5895) and
        // the round rect under it keeps the top corners rounded with a flat bottom edge.
        canvas.save();
        canvas.clipRect(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.45f);
        canvas.drawRoundRect(rect, radius, radius, specular);
        canvas.restore();

        canvas.drawRoundRect(rect, radius, radius, contrastChannel);
        canvas.drawRoundRect(outerRect, outerRadius, outerRadius, rim);
    }
}
