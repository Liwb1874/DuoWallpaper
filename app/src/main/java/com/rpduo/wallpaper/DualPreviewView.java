package com.rpduo.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * 双屏取景预览。
 *
 * 虚拟画布：1920 x 2040
 *   上屏：0..1920 x 0..1080
 *   下屏：320..1600 x 1080..2040（1280 x 960，水平居中）
 *
 * 一张图先映射到虚拟画布，再从虚拟画布裁出上/下屏。
 * 这样上下屏共享同一张图和同一组变换，移动/缩放时是连续的。
 */
public class DualPreviewView extends View {

    public static final int TOP_W = 1920;
    public static final int TOP_H = 1080;
    public static final int BOTTOM_W = 1280;
    public static final int BOTTOM_H = 960;
    public static final int CANVAS_W = 1920;
    public static final int CANVAS_H = 2040;
    public static final int BOTTOM_LEFT = (CANVAS_W - BOTTOM_W) / 2;

    private Bitmap source;
    private final Matrix imageMatrix = new Matrix();
    private float minScale = 1f;
    private float maxScale = 6f;

    // 上下分开模式：两张图、两套独立变换。
    private boolean separateMode = false;
    private Bitmap topSource;
    private Bitmap bottomSource;
    private final Matrix topMatrix = new Matrix();
    private final Matrix bottomMatrix = new Matrix();
    private boolean touchTop = true;

    private float viewScale = 1f;
    private float viewOx = 0f;
    private float viewOy = 0f;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint placeholderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint placeholderText = new Paint(Paint.ANTI_ALIAS_FLAG);

    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;

    public DualPreviewView(Context context) {
        super(context);
        init();
    }

    public DualPreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public DualPreviewView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(2f));
        borderPaint.setColor(0xCC9DBBFF);

        labelPaint.setColor(Color.WHITE);
        labelPaint.setTextSize(dp(12f));
        labelPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        labelPaint.setShadowLayer(dp(3f), 0f, dp(1f), 0xCC000000);

        labelBgPaint.setColor(0x99000000);

        dimPaint.setColor(0xB3000000);
        placeholderPaint.setColor(0x33151D30);
        placeholderText.setColor(0xFF7D8AA5);
        placeholderText.setTextSize(dp(16f));
        placeholderText.setTextAlign(Paint.Align.CENTER);

        scaleDetector = new ScaleGestureDetector(getContext(), new ScaleListener());
        gestureDetector = new GestureDetector(getContext(), new GestureListener());
    }

    public void setSource(Bitmap bitmap) {
        source = bitmap;
        reset();
        invalidate();
    }

    public boolean hasSource() {
        if (separateMode) return topSource != null || bottomSource != null;
        return source != null;
    }

    public boolean isSeparateMode() {
        return separateMode;
    }

    public void setSeparateMode(boolean separate) {
        if (separateMode == separate) return;
        separateMode = separate;
        reset();
        invalidate();
    }

    public void setTopSource(Bitmap bitmap) {
        topSource = bitmap;
        resetTop();
        invalidate();
    }

    public void setBottomSource(Bitmap bitmap) {
        bottomSource = bitmap;
        resetBottom();
        invalidate();
    }

    public boolean hasTopSource() {
        return topSource != null;
    }

    public boolean hasBottomSource() {
        return bottomSource != null;
    }

    public void reset() {
        if (separateMode) {
            resetTop();
            resetBottom();
            return;
        }
        if (source == null) {
            imageMatrix.reset();
            return;
        }
        minScale = Math.max((float) CANVAS_W / source.getWidth(),
                (float) CANVAS_H / source.getHeight());
        maxScale = minScale * 6f;
        imageMatrix.reset();
        imageMatrix.setScale(minScale, minScale);
        float dx = (CANVAS_W - source.getWidth() * minScale) / 2f;
        float dy = (CANVAS_H - source.getHeight() * minScale) / 2f;
        imageMatrix.postTranslate(dx, dy);
        clampMatrix();
        invalidate();
    }

    private void resetTop() {
        fitCover(topMatrix, topSource, TOP_W, TOP_H);
    }

    private void resetBottom() {
        fitCover(bottomMatrix, bottomSource, BOTTOM_W, BOTTOM_H);
    }

    private void fitCover(Matrix matrix, Bitmap bitmap, int targetW, int targetH) {
        if (matrix == null) return;
        matrix.reset();
        if (bitmap == null) return;
        float scale = Math.max((float) targetW / bitmap.getWidth(),
                (float) targetH / bitmap.getHeight());
        matrix.setScale(scale, scale);
        matrix.postTranslate(
                (targetW - bitmap.getWidth() * scale) / 2f,
                (targetH - bitmap.getHeight() * scale) / 2f);
    }

    public float[] getMatrixValues() {
        float[] values = new float[9];
        imageMatrix.getValues(values);
        return values;
    }

    public void setMatrixValues(float[] values) {
        if (values == null || values.length != 9 || source == null) return;
        imageMatrix.setValues(values);
        clampMatrix();
        invalidate();
    }

    public float[] getTopMatrixValues() {
        float[] values = new float[9];
        topMatrix.getValues(values);
        return values;
    }

    public float[] getBottomMatrixValues() {
        float[] values = new float[9];
        bottomMatrix.getValues(values);
        return values;
    }

    public void setTopMatrixValues(float[] values) {
        if (values == null || values.length != 9 || topSource == null) return;
        topMatrix.setValues(values);
        clampPanel(topMatrix, topSource, TOP_W, TOP_H);
        invalidate();
    }

    public void setBottomMatrixValues(float[] values) {
        if (values == null || values.length != 9 || bottomSource == null) return;
        bottomMatrix.setValues(values);
        clampPanel(bottomMatrix, bottomSource, BOTTOM_W, BOTTOM_H);
        invalidate();
    }

    public Bitmap renderTop() {
        return renderPanel(true);
    }

    public Bitmap renderBottom() {
        return renderPanel(false);
    }

    private Bitmap renderPanel(boolean top) {
        int targetW = top ? TOP_W : BOTTOM_W;
        int targetH = top ? TOP_H : BOTTOM_H;

        Bitmap out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(Color.BLACK);

        if (separateMode) {
            Bitmap panelSource = top ? topSource : bottomSource;
            if (panelSource == null) return out;
            Matrix panelMatrix = top ? topMatrix : bottomMatrix;
            canvas.drawBitmap(panelSource, panelMatrix, bitmapPaint);
            return out;
        }

        if (source == null) return null;

        float frameLeft = top ? 0f : BOTTOM_LEFT;
        float frameTop = top ? 0f : TOP_H;
        float frameW = top ? TOP_W : BOTTOM_W;
        float frameH = top ? TOP_H : BOTTOM_H;

        Matrix m = new Matrix(imageMatrix);
        float sx = targetW / frameW;
        float sy = targetH / frameH;
        m.postScale(sx, sy);
        m.postTranslate(-frameLeft * sx, -frameTop * sy);
        canvas.drawBitmap(source, m, bitmapPaint);

        return out;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        recalcView();
    }

    private void recalcView() {
        float padding = dp(14f);
        float availW = Math.max(1f, getWidth() - padding * 2f);
        float availH = Math.max(1f, getHeight() - padding * 2f);
        viewScale = Math.min(availW / CANVAS_W, availH / CANVAS_H);
        viewOx = (getWidth() - CANVAS_W * viewScale) / 2f;
        viewOy = (getHeight() - CANVAS_H * viewScale) / 2f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        recalcView();

        RectF topRect = new RectF(viewOx, viewOy,
                viewOx + TOP_W * viewScale, viewOy + TOP_H * viewScale);
        RectF bottomRect = new RectF(
                viewOx + BOTTOM_LEFT * viewScale,
                viewOy + TOP_H * viewScale,
                viewOx + (BOTTOM_LEFT + BOTTOM_W) * viewScale,
                viewOy + CANVAS_H * viewScale);

        // 整体底部暗色区域，避免空白处刺眼
        canvas.drawRect(viewOx, viewOy,
                viewOx + CANVAS_W * viewScale, viewOy + CANVAS_H * viewScale,
                placeholderPaint);

        // 下屏两侧未使用区域压暗
        canvas.drawRect(viewOx, topRect.bottom,
                bottomRect.left, bottomRect.bottom, dimPaint);
        canvas.drawRect(bottomRect.right, topRect.bottom,
                viewOx + CANVAS_W * viewScale, bottomRect.bottom, dimPaint);

        if (separateMode) {
            if (topSource != null) {
                Matrix m = new Matrix(topMatrix);
                m.postScale(topRect.width() / TOP_W, topRect.height() / TOP_H);
                m.postTranslate(topRect.left, topRect.top);
                canvas.save();
                canvas.clipRect(topRect);
                canvas.drawBitmap(topSource, m, bitmapPaint);
                canvas.restore();
            } else {
                drawPanelPlaceholder(canvas, topRect, "选择上屏图片");
            }

            if (bottomSource != null) {
                Matrix m = new Matrix(bottomMatrix);
                m.postScale(bottomRect.width() / BOTTOM_W, bottomRect.height() / BOTTOM_H);
                m.postTranslate(bottomRect.left, bottomRect.top);
                canvas.save();
                canvas.clipRect(bottomRect);
                canvas.drawBitmap(bottomSource, m, bitmapPaint);
                canvas.restore();
            } else {
                drawPanelPlaceholder(canvas, bottomRect, "选择下屏图片");
            }
        } else {
            if (source == null) {
                drawPlaceholder(canvas, topRect, bottomRect);
                return;
            }

            Matrix viewImage = new Matrix(imageMatrix);
            viewImage.postScale(viewScale, viewScale);
            viewImage.postTranslate(viewOx, viewOy);

            // 上屏
            canvas.save();
            canvas.clipRect(topRect);
            canvas.drawBitmap(source, viewImage, bitmapPaint);
            canvas.restore();

            // 下屏
            canvas.save();
            canvas.clipRect(bottomRect);
            canvas.drawBitmap(source, viewImage, bitmapPaint);
            canvas.restore();
        }

        // 边框
        canvas.drawRoundRect(topRect, dp(10f), dp(10f), borderPaint);
        canvas.drawRoundRect(bottomRect, dp(10f), dp(10f), borderPaint);

        // 屏幕之间的一条分隔线
        Paint gap = new Paint();
        gap.setColor(0xFF05070C);
        gap.setStrokeWidth(dp(4f));
        canvas.drawLine(topRect.left, topRect.bottom, topRect.right, topRect.bottom, gap);

        drawLabel(canvas, "上屏  1920×1080", topRect.left + dp(12f), topRect.top + dp(12f));
        drawLabel(canvas, "下屏  1280×960", bottomRect.left + dp(12f), bottomRect.top + dp(12f));
    }

    private void drawPlaceholder(Canvas canvas, RectF topRect, RectF bottomRect) {
        borderPaint.setColor(0x557D8AA5);
        canvas.drawRoundRect(topRect, dp(10f), dp(10f), borderPaint);
        canvas.drawRoundRect(bottomRect, dp(10f), dp(10f), borderPaint);
        borderPaint.setColor(0xCC9DBBFF);

        canvas.drawText("选择一张图片", topRect.centerX(), topRect.centerY() - dp(8f), placeholderText);
        canvas.drawText("双屏预览会显示在这里", topRect.centerX(), topRect.centerY() + dp(18f), placeholderText);
    }

    private void drawPanelPlaceholder(Canvas canvas, RectF rect, String text) {
        borderPaint.setColor(0x557D8AA5);
        canvas.drawRoundRect(rect, dp(10f), dp(10f), borderPaint);
        borderPaint.setColor(0xCC9DBBFF);
        canvas.drawText(text, rect.centerX(), rect.centerY(), placeholderText);
    }

    private void drawLabel(Canvas canvas, String text, float x, float y) {
        float padH = dp(8f);
        float padV = dp(4f);
        float textW = labelPaint.measureText(text);
        Paint.FontMetrics fm = labelPaint.getFontMetrics();
        float textH = fm.descent - fm.ascent;
        RectF bg = new RectF(x, y, x + textW + padH * 2f, y + textH + padV * 2f);
        canvas.drawRoundRect(bg, dp(6f), dp(6f), labelBgPaint);
        canvas.drawText(text, x + padH, y + padV - fm.ascent, labelPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (separateMode ? !hasSource() : source == null) return false;

        if (separateMode && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            recalcView();
            touchTop = event.getY() < viewOy + TOP_H * viewScale;
        }

        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        return true;
    }

    private RectF topRectView() {
        return new RectF(viewOx, viewOy,
                viewOx + TOP_W * viewScale, viewOy + TOP_H * viewScale);
    }

    private RectF bottomRectView() {
        return new RectF(
                viewOx + BOTTOM_LEFT * viewScale,
                viewOy + TOP_H * viewScale,
                viewOx + (BOTTOM_LEFT + BOTTOM_W) * viewScale,
                viewOy + CANVAS_H * viewScale);
    }

    private Matrix activeMatrix() {
        return touchTop ? topMatrix : bottomMatrix;
    }

    private Bitmap activeSource() {
        return touchTop ? topSource : bottomSource;
    }

    private int activeTargetW() {
        return touchTop ? TOP_W : BOTTOM_W;
    }

    private int activeTargetH() {
        return touchTop ? TOP_H : BOTTOM_H;
    }

    private float currentScale() {
        Matrix m = separateMode ? activeMatrix() : imageMatrix;
        float[] values = new float[9];
        m.getValues(values);
        return values[Matrix.MSCALE_X];
    }

    private void clampMatrix() {
        if (separateMode) {
            Bitmap bmp = activeSource();
            if (bmp == null) return;
            clampPanel(activeMatrix(), bmp, activeTargetW(), activeTargetH());
            return;
        }

        if (source == null) return;
        RectF r = new RectF(0f, 0f, source.getWidth(), source.getHeight());
        imageMatrix.mapRect(r);

        if (r.width() <= CANVAS_W) {
            imageMatrix.postTranslate((CANVAS_W - r.width()) / 2f - r.left, 0f);
        } else {
            if (r.left > 0f) imageMatrix.postTranslate(-r.left, 0f);
            if (r.right < CANVAS_W) imageMatrix.postTranslate(CANVAS_W - r.right, 0f);
        }

        if (r.height() <= CANVAS_H) {
            imageMatrix.postTranslate(0f, (CANVAS_H - r.height()) / 2f - r.top);
        } else {
            if (r.top > 0f) imageMatrix.postTranslate(0f, -r.top);
            if (r.bottom < CANVAS_H) imageMatrix.postTranslate(0f, CANVAS_H - r.bottom);
        }
    }

    private void clampPanel(Matrix matrix, Bitmap bitmap, int targetW, int targetH) {
        if (matrix == null || bitmap == null) return;
        RectF r = new RectF(0f, 0f, bitmap.getWidth(), bitmap.getHeight());
        matrix.mapRect(r);

        if (r.width() <= targetW) {
            matrix.postTranslate((targetW - r.width()) / 2f - r.left, 0f);
        } else {
            if (r.left > 0f) matrix.postTranslate(-r.left, 0f);
            if (r.right < targetW) matrix.postTranslate(targetW - r.right, 0f);
        }

        if (r.height() <= targetH) {
            matrix.postTranslate(0f, (targetH - r.height()) / 2f - r.top);
        } else {
            if (r.top > 0f) matrix.postTranslate(0f, -r.top);
            if (r.bottom < targetH) matrix.postTranslate(0f, targetH - r.bottom);
        }
    }

    private class ScaleListener extends ScaleGestureDetector.SimpleOnScaleGestureListener {
        @Override
        public boolean onScale(ScaleGestureDetector detector) {
            float oldScale = currentScale();
            if (oldScale <= 0f) return false;

            if (separateMode) {
                Bitmap bmp = activeSource();
                if (bmp == null) return false;
                float min = Math.max((float) activeTargetW() / bmp.getWidth(),
                        (float) activeTargetH() / bmp.getHeight());
                float target = Math.max(min, Math.min(min * 6f,
                        oldScale * detector.getScaleFactor()));
                float factor = target / oldScale;
                RectF panel = touchTop ? topRectView() : bottomRectView();
                float sx = panel.width() / activeTargetW();
                float sy = panel.height() / activeTargetH();
                float vx = (detector.getFocusX() - panel.left) / sx;
                float vy = (detector.getFocusY() - panel.top) / sy;
                activeMatrix().postScale(factor, factor, vx, vy);
                clampMatrix();
                invalidate();
                return true;
            }

            float target = oldScale * detector.getScaleFactor();
            target = Math.max(minScale, Math.min(maxScale, target));
            float factor = target / oldScale;
            float vx = (detector.getFocusX() - viewOx) / viewScale;
            float vy = (detector.getFocusY() - viewOy) / viewScale;
            imageMatrix.postScale(factor, factor, vx, vy);
            clampMatrix();
            invalidate();
            return true;
        }
    }

    private class GestureListener extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDown(MotionEvent e) {
            return true;
        }

        @Override
        public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
            if (separateMode) {
                RectF panel = touchTop ? topRectView() : bottomRectView();
                float sx = panel.width() / activeTargetW();
                float sy = panel.height() / activeTargetH();
                activeMatrix().postTranslate(-distanceX / sx, -distanceY / sy);
                clampMatrix();
                invalidate();
                return true;
            }

            imageMatrix.postTranslate(-distanceX / viewScale, -distanceY / viewScale);
            clampMatrix();
            invalidate();
            return true;
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
