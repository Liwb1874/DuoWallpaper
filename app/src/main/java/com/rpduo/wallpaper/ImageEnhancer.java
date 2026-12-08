package com.rpduo.wallpaper;

import android.graphics.Bitmap;

/**
 * 纯 Java 的快速画质增强：
 *   1. Lanczos3 重采样（比系统双线性锐利）
 *   2. 轻量 unsharp mask
 *
 * 不做 AI 超分，不引入 native 库。
 */
public final class ImageEnhancer {

    private static final float MIN_SCALE = 1.03f;
    private static final int MAX_DIMENSION = 4096;
    private static final long MAX_PIXELS = 8_000_000L;
    private static final float SHARPEN_AMOUNT = 0.18f;

    private ImageEnhancer() {
    }

    public static float requiredScale(Bitmap bitmap, int targetW, int targetH) {
        if (bitmap == null || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0) return 1f;
        return Math.max(targetW / (float) bitmap.getWidth(),
                targetH / (float) bitmap.getHeight());
    }

    public static Bitmap enhance(Bitmap src, int targetW, int targetH) {
        if (src == null) return null;

        float scale = requiredScale(src, targetW, targetH);
        if (scale <= MIN_SCALE) return src;

        int outW = Math.max(1, Math.round(src.getWidth() * scale));
        int outH = Math.max(1, Math.round(src.getHeight() * scale));

        // 控制内存：极端小图不要无限放大。
        float cap = Math.min(MAX_DIMENSION / (float) outW, MAX_DIMENSION / (float) outH);
        if (cap < 1f) {
            scale *= cap;
            outW = Math.max(1, Math.round(src.getWidth() * scale));
            outH = Math.max(1, Math.round(src.getHeight() * scale));
        }
        long pixels = (long) outW * outH;
        if (pixels > MAX_PIXELS) {
            float pixelCap = (float) Math.sqrt(MAX_PIXELS / (double) pixels);
            outW = Math.max(1, Math.round(outW * pixelCap));
            outH = Math.max(1, Math.round(outH * pixelCap));
        }

        Bitmap upscaled = lanczos3(src, outW, outH);
        if (upscaled == null) return src;

        Bitmap sharpened = unsharpMask(upscaled, SHARPEN_AMOUNT);
        if (sharpened != null && sharpened != upscaled) {
            upscaled.recycle();
            return sharpened;
        }
        return upscaled;
    }

    private static Bitmap lanczos3(Bitmap src, int dstW, int dstH) {
        int srcW = src.getWidth();
        int srcH = src.getHeight();
        if (srcW == dstW && srcH == dstH) return src.copy(Bitmap.Config.ARGB_8888, false);

        int[] srcPixels = new int[srcW * srcH];
        src.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH);

        float scaleX = srcW / (float) dstW;
        float scaleY = srcH / (float) dstH;

        int[] xStart = new int[dstW];
        float[] xWeights = new float[dstW * 6];
        buildWeights(dstW, srcW, scaleX, xStart, xWeights);

        int[] yStart = new int[dstH];
        float[] yWeights = new float[dstH * 6];
        buildWeights(dstH, srcH, scaleY, yStart, yWeights);

        // 水平 pass：dstW x srcH
        int[] tmp = new int[dstW * srcH];
        for (int y = 0; y < srcH; y++) {
            int srcRow = y * srcW;
            int dstRow = y * dstW;
            for (int x = 0; x < dstW; x++) {
                float a = 0f, r = 0f, g = 0f, b = 0f;
                int start = xStart[x];
                int wBase = x * 6;
                for (int k = 0; k < 6; k++) {
                    int sx = start + k;
                    if (sx < 0) sx = 0;
                    if (sx >= srcW) sx = srcW - 1;
                    float w = xWeights[wBase + k];
                    int c = srcPixels[srcRow + sx];
                    a += ((c >>> 24) & 0xFF) * w;
                    r += ((c >>> 16) & 0xFF) * w;
                    g += ((c >>> 8) & 0xFF) * w;
                    b += (c & 0xFF) * w;
                }
                tmp[dstRow + x] = (clamp(a) << 24) | (clamp(r) << 16)
                        | (clamp(g) << 8) | clamp(b);
            }
        }

        // 垂直 pass：dstW x dstH
        int[] out = new int[dstW * dstH];
        for (int y = 0; y < dstH; y++) {
            int start = yStart[y];
            int wBase = y * 6;
            int dstRow = y * dstW;
            for (int x = 0; x < dstW; x++) {
                float a = 0f, r = 0f, g = 0f, b = 0f;
                for (int k = 0; k < 6; k++) {
                    int sy = start + k;
                    if (sy < 0) sy = 0;
                    if (sy >= srcH) sy = srcH - 1;
                    float w = yWeights[wBase + k];
                    int c = tmp[sy * dstW + x];
                    a += ((c >>> 24) & 0xFF) * w;
                    r += ((c >>> 16) & 0xFF) * w;
                    g += ((c >>> 8) & 0xFF) * w;
                    b += (c & 0xFF) * w;
                }
                out[dstRow + x] = (clamp(a) << 24) | (clamp(r) << 16)
                        | (clamp(g) << 8) | clamp(b);
            }
        }

        Bitmap result = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888);
        result.setPixels(out, 0, dstW, 0, 0, dstW, dstH);
        return result;
    }

    private static void buildWeights(int dstSize, int srcSize, float scale,
                                     int[] starts, float[] weights) {
        for (int d = 0; d < dstSize; d++) {
            float center = (d + 0.5f) * scale - 0.5f;
            int start = (int) Math.floor(center) - 2;
            float sum = 0f;
            int base = d * 6;
            for (int k = 0; k < 6; k++) {
                float distance = center - (start + k);
                float w = lanczos(distance);
                weights[base + k] = w;
                sum += w;
            }
            if (Math.abs(sum) < 1e-6f) {
                weights[base + 2] = 1f;
            } else {
                for (int k = 0; k < 6; k++) weights[base + k] /= sum;
            }
            starts[d] = start;
        }
    }

    private static float lanczos(float x) {
        if (x == 0f) return 1f;
        if (x <= -3f || x >= 3f) return 0f;
        double px = Math.PI * x;
        return (float) ((Math.sin(px) / px) * (Math.sin(px / 3.0) / (px / 3.0)));
    }

    private static Bitmap unsharpMask(Bitmap src, float amount) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] pixels = new int[w * h];
        src.getPixels(pixels, 0, w, 0, 0, w, h);

        int[] blurred = boxBlur3(pixels, w, h);
        int[] out = new int[w * h];
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            int b = blurred[i];
            int a = (c >>> 24) & 0xFF;
            int r = sharpen((c >>> 16) & 0xFF, (b >>> 16) & 0xFF, amount);
            int g = sharpen((c >>> 8) & 0xFF, (b >>> 8) & 0xFF, amount);
            int bl = sharpen(c & 0xFF, b & 0xFF, amount);
            out[i] = (a << 24) | (r << 16) | (g << 8) | bl;
        }

        Bitmap result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        result.setPixels(out, 0, w, 0, 0, w, h);
        return result;
    }

    private static int sharpen(int src, int blur, float amount) {
        float v = src + (src - blur) * amount;
        return clamp(v);
    }

    private static int[] boxBlur3(int[] pixels, int w, int h) {
        int[] horizontal = new int[pixels.length];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int x0 = Math.max(0, x - 1);
                int x1 = x;
                int x2 = Math.min(w - 1, x + 1);
                int a = ((pixels[row + x0] >>> 24) & 0xFF)
                        + ((pixels[row + x1] >>> 24) & 0xFF)
                        + ((pixels[row + x2] >>> 24) & 0xFF);
                int r = ((pixels[row + x0] >>> 16) & 0xFF)
                        + ((pixels[row + x1] >>> 16) & 0xFF)
                        + ((pixels[row + x2] >>> 16) & 0xFF);
                int g = ((pixels[row + x0] >>> 8) & 0xFF)
                        + ((pixels[row + x1] >>> 8) & 0xFF)
                        + ((pixels[row + x2] >>> 8) & 0xFF);
                int b = (pixels[row + x0] & 0xFF)
                        + (pixels[row + x1] & 0xFF)
                        + (pixels[row + x2] & 0xFF);
                horizontal[row + x] = ((a / 3) << 24) | ((r / 3) << 16)
                        | ((g / 3) << 8) | (b / 3);
            }
        }

        int[] out = new int[pixels.length];
        for (int y = 0; y < h; y++) {
            int y0 = Math.max(0, y - 1) * w;
            int y1 = y * w;
            int y2 = Math.min(h - 1, y + 1) * w;
            for (int x = 0; x < w; x++) {
                int a = ((horizontal[y0 + x] >>> 24) & 0xFF)
                        + ((horizontal[y1 + x] >>> 24) & 0xFF)
                        + ((horizontal[y2 + x] >>> 24) & 0xFF);
                int r = ((horizontal[y0 + x] >>> 16) & 0xFF)
                        + ((horizontal[y1 + x] >>> 16) & 0xFF)
                        + ((horizontal[y2 + x] >>> 16) & 0xFF);
                int g = ((horizontal[y0 + x] >>> 8) & 0xFF)
                        + ((horizontal[y1 + x] >>> 8) & 0xFF)
                        + ((horizontal[y2 + x] >>> 8) & 0xFF);
                int b = (horizontal[y0 + x] & 0xFF)
                        + (horizontal[y1 + x] & 0xFF)
                        + (horizontal[y2 + x] & 0xFF);
                out[y1 + x] = ((a / 3) << 24) | ((r / 3) << 16)
                        | ((g / 3) << 8) | (b / 3);
            }
        }
        return out;
    }

    private static int clamp(float value) {
        if (value < 0f) return 0;
        if (value > 255f) return 255;
        return Math.round(value);
    }
}
