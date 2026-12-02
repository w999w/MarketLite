package io.github.marketlite;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;

/** Glacier surfaces. Each view owns its drawable state; only read-only artwork is shared. */
final class GlassUi {
    private GlassUi() {}

    private static final int SKY = 0, CARD = 1, HERO = 2, PRIMARY = 3,
            SECONDARY = 4, DOCK = 5, PILL = 6;
    private static final float[] RADII = {0, 21, 26, 15, 15, 26, 10000};

    private static final float[] FLAT_RADII = {0, 10, 12, 8, 8, 10, 10000};

    static Drawable backdrop(Context c) { return surface(c, SKY); }
    static Drawable panel(Context c, boolean hero) { return surface(c, hero ? HERO : CARD); }
    static Drawable dock(Context c) { return surface(c, DOCK); }
    static Drawable pill(Context c) { return surface(c, PILL); }

    private static Drawable surface(Context c, int kind) {
        if (!ModuleTheme.flat(c)) return new Surface(c, kind);
        ThemeColors p = ModuleTheme.palette(c);
        int fill = kind == SKY ? p.background : kind == HERO ? p.hero : kind == PILL ? p.selection : p.surface;
        return solid(c, kind, fill, 0);
    }

    // A single opaque fill with no shader, ripple overlay or translucent texture.
    private static Drawable solid(Context c, int kind, int fill, int edge) {
        float density = c.getResources().getDisplayMetrics().density;
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(FLAT_RADII[kind] * density);
        // An outline is a keyboard-focus indicator, never a permanent card border.
        if (edge != 0) shape.setStroke(Math.max(1, Math.round(2*density)), edge);
        return shape;
    }

    static Drawable button(Context c, boolean primary) {
        int kind = primary ? PRIMARY : SECONDARY;
        if (ModuleTheme.flat(c)) {
            ThemeColors p = ModuleTheme.palette(c);
            int active = primary ? p.primaryPressed : p.selection;
            StateListDrawable states = new StateListDrawable();
            states.addState(new int[]{android.R.attr.state_pressed}, solid(c, kind, active, 0));
            states.addState(new int[]{android.R.attr.state_focused}, solid(c, kind, active, p.border));
            states.addState(new int[]{}, solid(c, kind, primary ? p.accent : p.secondary, 0));
            return states;
        }
        Surface face = new Surface(c, kind);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xffffffff);
        mask.setCornerRadius(face.corner);
        return new RippleDrawable(ColorStateList.valueOf(primary ? 0x20d6faff : 0x292678a9), face, mask);
    }

    /** 0: home, 1: store configuration, 2: module settings. */
    static Drawable icon(Context c, int index, boolean selected) { return new Glyph(c, index, selected); }

    private static Shader wash(int a, int b, int c) {
        return new LinearGradient(0, 0, 1, 1, new int[]{a, b, c},
                new float[]{0f, .54f, 1f}, Shader.TileMode.CLAMP);
    }

    // The shaders live in unit-square coordinates. Canvas scaling places them at any size;
    // no cached activity, bitmap, blur pass, or shader matrix mutation during drawing.
    private static final Shader[] BASE = {
            wash(0xffdaeffe, 0xffecedff, 0xffd9f5f3),
            wash(0xffeef9ff, 0xffeaf0fc, 0xffe3f7f5),
            wash(0xffe1f4ff, 0xffe3eeff, 0xffd0edef),
            wash(0xff16457f, 0xff245396, 0xff25427e),
            wash(0xffd5efff, 0xffdeebff, 0xffd4eeef),
            wash(0xffecf7ff, 0xffe5efff, 0xffddf4f5),
            wash(0xffdaedff, 0xffe3e9fd, 0xffd3f1ec)
    };
    private static Shader pool(float x, float y, float rx, float ry, float tilt, int color) {
        RadialGradient gradient = new RadialGradient(0, 0, 1,
                new int[]{color, (color & 0xffffff) | (((color >>> 24) / 2) << 24), color & 0xffffff},
                new float[]{0, .52f, 1}, Shader.TileMode.CLAMP);
        Matrix placement = new Matrix();
        placement.setScale(rx, ry);
        placement.postRotate(tilt);
        placement.postTranslate(x, y);
        gradient.setLocalMatrix(placement);
        return gradient;
    }
    private static final Shader[] LIGHT = {
            pool(.08f, .04f, .7f, .31f, -16, 0xa1a2e6fa),
            pool(.97f, .29f, .47f, .38f, 24, 0x929faaf0),
            pool(.16f, .83f, .54f, .29f, -27, 0x90a6eadb),
            pool(.72f, -.12f, .67f, .56f, -20, 0xadffffff)
    };
    private static final Shader AURORA = new LinearGradient(.70f, .15f, 1, .85f,
            new int[]{0x06ffffff, 0x467ebee2, 0x75ffffff, 0x529be9d9},
            new float[]{0, .39f, .54f, 1}, Shader.TileMode.CLAMP);
    private static final Path PRISM = prism();
    private static Path prism() {
        Path p = new Path();
        p.moveTo(.61f, 1.15f);
        p.cubicTo(.89f, .86f, .74f, .24f, 1.09f, -.24f);
        p.lineTo(1.17f, -.11f);
        p.cubicTo(.91f, .26f, .98f, .87f, .68f, 1.16f);
        p.close();
        return p;
    }

    private abstract static class Ink extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        int opacity = 255;
        ColorFilter filter;
        final void tone(int color) {
            paint.setColor(color);
            paint.setAlpha(((color >>> 24) * opacity + 127) / 255);
            paint.setColorFilter(filter);
        }
        @Override public void setAlpha(int value) {
            if (opacity != value) { opacity = value; invalidateSelf(); }
        }
        @Override public int getAlpha() { return opacity; }
        @Override public void setColorFilter(ColorFilter value) {
            filter = value; invalidateSelf();
        }
        @Override public ColorFilter getColorFilter() { return filter; }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class Surface extends Ink {
        final int kind;
        final float corner, stroke;
        final Path clip = new Path();
        final RectF edge = new RectF();
        Shader rim;
        float radius;
        Surface(Context c, int kind) {
            this.kind = kind;
            float density = c.getResources().getDisplayMetrics().density;
            corner = RADII[kind] * density;
            stroke = Math.max(1f, .95f * density);
        }
        @Override protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            int w = b.width(), h = b.height();
            radius = Math.min(corner, Math.min(w, h) * .5f);
            clip.rewind();
            clip.addRoundRect(0, 0, w, h, radius, radius, Path.Direction.CW);
            edge.set(stroke * .5f, stroke * .5f, w - stroke * .5f, h - stroke * .5f);
            if (kind != SKY && w > 0 && h > 0) {
                rim = new LinearGradient(w * .15f, 0, w * .8f, h,
                        new int[]{0xebffffff, 0xacffffff, 0x8090b6cc, 0x9ce4fffc},
                        new float[]{0, .32f, .81f, 1}, Shader.TileMode.CLAMP);
            }
        }
        private void layer(Canvas c, Shader shader, int strength) {
            tone((strength << 24) | 0xffffff);
            paint.setShader(shader);
            c.drawRect(0, 0, 1, 1, paint);
        }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.isEmpty() || opacity == 0) return;
            int origin = c.save();
            c.translate(b.left, b.top);
            int interior = c.save();
            if (kind != SKY) c.clipPath(clip);
            c.scale(b.width(), b.height());
            paint.setStyle(Paint.Style.FILL);
            layer(c, BASE[kind], 255);
            if (kind == SKY) {
                for (Shader light : LIGHT) layer(c, light, 158);
            } else if (kind == HERO) {
                layer(c, LIGHT[0], 88);
                layer(c, LIGHT[1], 60);
                tone(0x8cffffff);
                paint.setShader(AURORA);
                c.drawPath(PRISM, paint);
                c.translate(.12f, .12f);
                tone(0x36ffffff);
                c.drawPath(PRISM, paint);
            } else {
                layer(c, LIGHT[3], kind == PRIMARY ? 16 : 68);
            }
            c.restoreToCount(interior);
            if (kind != SKY && !edge.isEmpty()) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke);
                tone(kind == PRIMARY ? 0x99ffffff : 0xffffffff);
                paint.setShader(rim);
                float r = Math.max(0, radius - stroke * .5f);
                c.drawRoundRect(edge, r, r, paint);
            }
            paint.setShader(null);
            c.restoreToCount(origin);
        }
        @Override public void getOutline(Outline out) {
            out.setRoundRect(getBounds(), radius);
            out.setAlpha(opacity / 255f);
        }
    }

    private static final class Glyph extends Ink {
        final int size, index, tint;
        final boolean selected;
        final Path line = new Path();
        Glyph(Context c, int index, boolean selected) {
            size = Math.round(24 * c.getResources().getDisplayMetrics().density);
            this.index = index;
            this.selected = selected;
            if (ModuleTheme.flat(c)) {
                ThemeColors p = ModuleTheme.palette(c);
                tint = selected ? p.accent : p.muted;
            } else {
                tint = selected ? 0xff154e87 : 0xff4c6176;
            }
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            if (index == 0) {
                line.moveTo(2.8f, 10.7f); line.lineTo(11, 3.7f);
                line.quadTo(12, 2.8f, 13, 3.7f); line.lineTo(21.2f, 10.7f);
                line.moveTo(5, 9.2f); line.lineTo(5, 18.8f);
                line.quadTo(5, 20.5f, 6.8f, 20.5f); line.lineTo(10, 20.5f);
                line.lineTo(10, 14.3f); line.lineTo(14, 14.3f); line.lineTo(14, 20.5f);
                line.lineTo(17.2f, 20.5f); line.quadTo(19, 20.5f, 19, 18.8f); line.lineTo(19, 9.2f);
            } else if (index == 1) {
                line.moveTo(4, 8); line.lineTo(7, 8); line.moveTo(12, 8); line.lineTo(20, 8);
                line.moveTo(4, 16); line.lineTo(12, 16); line.moveTo(17, 16); line.lineTo(20, 16);
                line.addCircle(9.5f, 8, 2.5f, Path.Direction.CW);
                line.addCircle(14.5f, 16, 2.5f, Path.Direction.CW);
            } else {
                // A six-tooth outline in the same 24-unit grid and stroke as the other tabs.
                for (int tooth=0; tooth<6; tooth++) {
                    for (int corner=0; corner<4; corner++) {
                        double angle=Math.toRadians(tooth*60 + (corner==0?-24:corner==1?-13:corner==2?13:24) - 90);
                        float radius=(corner==1||corner==2)?9.25f:7.15f;
                        float x=12+radius*(float)Math.cos(angle), y=12+radius*(float)Math.sin(angle);
                        if(tooth==0&&corner==0)line.moveTo(x,y);else line.lineTo(x,y);
                    }
                }
                line.close();line.addCircle(12,12,2.8f,Path.Direction.CW);
            }
        }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float side = Math.min(b.width(), b.height());
            int origin = c.save();
            c.translate(b.exactCenterX() - side / 2, b.exactCenterY() - side / 2);
            c.scale(side / 24, side / 24);
            tone(tint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(selected ? 2.1f : 1.7f);
            c.drawPath(line, paint);
            c.restoreToCount(origin);
        }
    }
}
