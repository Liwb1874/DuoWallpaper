package com.rpduo.wallpaper;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends Activity {

    private static final int REQ_PICK = 1001;
    private static final int REQ_PICK_TOP = 1002;
    private static final int REQ_PICK_BOTTOM = 1003;
    private static final String LAST_IMAGE = "last.png";
    private static final String LAST_TOP_IMAGE = "last_top.png";
    private static final String LAST_BOTTOM_IMAGE = "last_bottom.png";
    private static final String KEY_SEPARATE = "separate_images";
    private static final int TARGET_SINGLE = 0;
    private static final int TARGET_TOP = 1;
    private static final int TARGET_BOTTOM = 2;
    private static final String PREFS = "duo_prefs";
    private static final String KEY_MATRIX = "crop_matrix";
    private static final String KEY_ENHANCE = "enhance_enabled";
    private static final String KEY_ANIME = "anime_enhance";

    private DualPreviewView preview;
    private RadioGroup screenGroup;
    private RadioGroup typeGroup;
    private RadioGroup imageModeGroup;
    private LinearLayout singlePickRow;
    private LinearLayout separatePickRow;
    private Button applyButton;
    private TextView statusView;
    private TextView a11yView;
    private TextView qualityView;
    private CheckBox enhanceCheck;
    private CheckBox animeCheck;
    private Bitmap sourceBitmap;
    private Bitmap topBitmap;
    private Bitmap bottomBitmap;
    private Bitmap enhancedSourceBitmap;
    private Bitmap enhancedTopBitmap;
    private Bitmap enhancedBottomBitmap;
    private boolean separateImages;
    private boolean syncingMode;
    private boolean enhanceEnabled = true;
    private boolean animeEnabled = true;
    private boolean enhancing;
    private float[] savedMatrix;
    private int bottomDisplayId;
    private boolean applying;
    private long pausedAt;

    private final ExecutorService enhanceExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger enhanceGeneration = new AtomicInteger();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Display display = getDisplay();
        String testPath = getIntent() == null ? null : getIntent().getStringExtra("image_path");

        // 这是上屏工具；如果从下屏启动，自动回到上屏，避免 UI 被挤在 4:3 副屏里。
        if (display != null && display.getDisplayId() != Display.DEFAULT_DISPLAY) {
            Intent top = new Intent(this, MainActivity.class);
            if (getIntent() != null && getIntent().getExtras() != null) {
                top.putExtras(getIntent().getExtras());
            }
            top.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            ActivityOptions options = ActivityOptions.makeBasic();
            options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
            startActivity(top, options.toBundle());
            finish();
            return;
        }

        separateImages = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(KEY_SEPARATE, false);
        enhanceEnabled = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(KEY_ENHANCE, true);
        animeEnabled = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(KEY_ANIME, true);

        bottomDisplayId = WallpaperApplier.findBottomDisplayId(this);
        buildUi();
        setSeparateMode(separateImages);
        loadCropState();
        loadLastImages();
        refreshA11y();
        updateHint();

        // 开发/自动化测试入口：直接从文件加载图片。
        if (testPath != null && !testPath.isEmpty()) {
            loadFromFile(new File(testPath), TARGET_SINGLE);
        }
        String topPath = getIntent() == null ? null : getIntent().getStringExtra("top_image_path");
        String bottomPath = getIntent() == null ? null : getIntent().getStringExtra("bottom_image_path");
        if (topPath != null && !topPath.isEmpty()) {
            setSeparateMode(true);
            loadFromFile(new File(topPath), TARGET_TOP);
        }
        if (bottomPath != null && !bottomPath.isEmpty()) {
            setSeparateMode(true);
            loadFromFile(new File(bottomPath), TARGET_BOTTOM);
        }
    }

    private void buildUi() {
        getWindow().setStatusBarColor(0xFF0B0F18);
        getWindow().setNavigationBarColor(0xFF0B0F18);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(dp(24), dp(16), dp(24), dp(14));
        root.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0B0F18, 0xFF111A2E, 0xFF0B0F18}));
        setContentView(root);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        root.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        TextView title = new TextView(this);
        title.setText("Duo 壁纸");
        title.setTextColor(0xFFF4F7FF);
        title.setTextSize(28);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        left.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Retroid Pocket Duo Lite Plus  ·  上屏 1920×1080 / 下屏 1280×960");
        subtitle.setTextColor(0xFF8B99B5);
        subtitle.setTextSize(12);
        LinearLayout.LayoutParams subtitleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleLp.topMargin = dp(2);
        left.addView(subtitle, subtitleLp);

        preview = new DualPreviewView(this);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        previewLp.topMargin = dp(10);
        left.addView(preview, previewLp);

        LinearLayout qualityRow = new LinearLayout(this);
        qualityRow.setOrientation(LinearLayout.HORIZONTAL);
        qualityRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams qualityRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        qualityRowLp.topMargin = dp(6);
        left.addView(qualityRow, qualityRowLp);

        enhanceCheck = new CheckBox(this);
        enhanceCheck.setText("画质增强");
        enhanceCheck.setTextSize(12);
        enhanceCheck.setTextColor(0xFFDCE6F7);
        enhanceCheck.setChecked(enhanceEnabled);
        enhanceCheck.setButtonTintList(ColorStateList.valueOf(0xFF7AA2FF));
        enhanceCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            enhanceEnabled = isChecked;
            getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_ENHANCE, isChecked)
                    .apply();
            refreshEnhancement();
        });
        LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        qualityRow.addView(enhanceCheck, checkLp);

        animeCheck = new CheckBox(this);
        animeCheck.setText("动漫");
        animeCheck.setTextSize(12);
        animeCheck.setTextColor(0xFFDCE6F7);
        animeCheck.setChecked(animeEnabled);
        animeCheck.setButtonTintList(ColorStateList.valueOf(0xFF7AA2FF));
        animeCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            animeEnabled = isChecked;
            getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_ANIME, isChecked)
                    .apply();
            refreshEnhancement();
        });
        qualityRow.addView(animeCheck, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        qualityView = new TextView(this);
        qualityView.setText("—");
        qualityView.setTextSize(11);
        qualityView.setTextColor(0xFF8B99B5);
        qualityView.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        qualityView.setPadding(dp(10), 0, 0, 0);
        qualityView.setOnClickListener(v -> showCompareDialog());
        qualityRow.addView(qualityView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(dp(18), 0, 0, 0);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                dp(350), ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(right, rightLp);

        addLabel(right, "图片模式");
        imageModeGroup = makeRadioGroup(new String[]{"单图跨屏", "上下分开"}, 0);
        right.addView(imageModeGroup, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
        imageModeGroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (!syncingMode) {
                setSeparateMode(selectedIndex(imageModeGroup) == 1);
            }
        });

        singlePickRow = new LinearLayout(this);
        singlePickRow.setOrientation(LinearLayout.HORIZONTAL);
        right.addView(singlePickRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        Button pickButton = new Button(this);
        pickButton.setText("选择图片");
        pickButton.setAllCaps(false);
        pickButton.setTextSize(15);
        pickButton.setTextColor(0xFFF4F7FF);
        pickButton.setBackground(roundRect(0xFF1C2942, dp(13)));
        pickButton.setOnClickListener(v -> pickImage(REQ_PICK));
        LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        pickLp.rightMargin = dp(8);
        singlePickRow.addView(pickButton, pickLp);

        Button resetButton = new Button(this);
        resetButton.setText("重置");
        resetButton.setAllCaps(false);
        resetButton.setTextSize(14);
        resetButton.setTextColor(0xFFB8C5DC);
        resetButton.setBackground(roundRect(0xFF141D2E, dp(13)));
        resetButton.setOnClickListener(v -> {
            preview.reset();
            Toast.makeText(this, "已重置取景", Toast.LENGTH_SHORT).show();
        });
        singlePickRow.addView(resetButton, new LinearLayout.LayoutParams(dp(86),
                ViewGroup.LayoutParams.MATCH_PARENT));

        separatePickRow = new LinearLayout(this);
        separatePickRow.setOrientation(LinearLayout.HORIZONTAL);
        separatePickRow.setVisibility(View.GONE);
        right.addView(separatePickRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        Button pickTopButton = new Button(this);
        pickTopButton.setText("上屏图");
        pickTopButton.setAllCaps(false);
        pickTopButton.setTextSize(14);
        pickTopButton.setTextColor(0xFFF4F7FF);
        pickTopButton.setBackground(roundRect(0xFF1C2942, dp(13)));
        pickTopButton.setOnClickListener(v -> pickImage(REQ_PICK_TOP));
        LinearLayout.LayoutParams pickTopLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        pickTopLp.rightMargin = dp(5);
        separatePickRow.addView(pickTopButton, pickTopLp);

        Button pickBottomButton = new Button(this);
        pickBottomButton.setText("下屏图");
        pickBottomButton.setAllCaps(false);
        pickBottomButton.setTextSize(14);
        pickBottomButton.setTextColor(0xFFF4F7FF);
        pickBottomButton.setBackground(roundRect(0xFF1C2942, dp(13)));
        pickBottomButton.setOnClickListener(v -> pickImage(REQ_PICK_BOTTOM));
        LinearLayout.LayoutParams pickBottomLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        pickBottomLp.rightMargin = dp(5);
        separatePickRow.addView(pickBottomButton, pickBottomLp);

        Button resetSeparateButton = new Button(this);
        resetSeparateButton.setText("重置");
        resetSeparateButton.setAllCaps(false);
        resetSeparateButton.setTextSize(13);
        resetSeparateButton.setTextColor(0xFFB8C5DC);
        resetSeparateButton.setBackground(roundRect(0xFF141D2E, dp(13)));
        resetSeparateButton.setOnClickListener(v -> preview.reset());
        separatePickRow.addView(resetSeparateButton,
                new LinearLayout.LayoutParams(dp(68), ViewGroup.LayoutParams.MATCH_PARENT));

        addLabel(right, "目标屏幕");
        screenGroup = makeRadioGroup(new String[]{"上屏", "下屏", "上下屏"}, 2);
        right.addView(screenGroup, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        screenGroup.setOnCheckedChangeListener((group, checkedId) -> updateHint());

        addLabel(right, "设置到");
        typeGroup = makeRadioGroup(new String[]{"桌面", "锁屏", "共同"}, 0);
        right.addView(typeGroup, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        typeGroup.setOnCheckedChangeListener((group, checkedId) -> updateHint());

        applyButton = new Button(this);
        applyButton.setText("一键设置壁纸");
        applyButton.setAllCaps(false);
        applyButton.setTextSize(17);
        applyButton.setTextColor(0xFF07101F);
        applyButton.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        applyButton.setBackground(roundRect(0xFF7AA2FF, dp(15)));
        applyButton.setOnClickListener(v -> applyWallpaper());
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        applyLp.topMargin = dp(12);
        right.addView(applyButton, applyLp);

        statusView = new TextView(this);
        statusView.setTextColor(0xFFB8C5DC);
        statusView.setTextSize(12);
        statusView.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = dp(8);
        right.addView(statusView, statusLp);

        a11yView = new TextView(this);
        a11yView.setTextSize(12);
        a11yView.setPadding(dp(10), dp(8), dp(10), dp(8));
        a11yView.setBackground(roundRect(0xFF141D2E, dp(10)));
        a11yView.setOnClickListener(v -> openAccessibilitySettings());
        LinearLayout.LayoutParams a11yLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        a11yLp.topMargin = dp(7);
        right.addView(a11yView, a11yLp);

        updatePickRows();
    }

    private void setSeparateMode(boolean separate) {
        if (separateImages == separate) {
            syncModeRadio();
            updatePickRows();
            return;
        }
        separateImages = separate;
        getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SEPARATE, separate)
                .apply();

        if (separate) {
            if (topBitmap == null && sourceBitmap != null) topBitmap = sourceBitmap;
            if (bottomBitmap == null && sourceBitmap != null) bottomBitmap = sourceBitmap;
            preview.setSeparateMode(true);
            if (topBitmap != null) preview.setTopSource(topBitmap);
            if (bottomBitmap != null) preview.setBottomSource(bottomBitmap);
        } else {
            if (sourceBitmap == null) {
                sourceBitmap = topBitmap != null ? topBitmap : bottomBitmap;
            }
            preview.setSeparateMode(false);
            if (sourceBitmap != null) preview.setSource(sourceBitmap);
        }

        syncModeRadio();
        updatePickRows();
        refreshEnhancement();
    }

    private void syncModeRadio() {
        if (imageModeGroup == null) return;
        int index = separateImages ? 1 : 0;
        if (imageModeGroup.getChildCount() <= index) return;
        View child = imageModeGroup.getChildAt(index);
        if (child == null) return;
        if (imageModeGroup.getCheckedRadioButtonId() == child.getId()) return;

        syncingMode = true;
        imageModeGroup.check(child.getId());
        syncingMode = false;
    }

    private void updatePickRows() {
        if (singlePickRow == null || separatePickRow == null) return;
        singlePickRow.setVisibility(separateImages ? View.GONE : View.VISIBLE);
        separatePickRow.setVisibility(separateImages ? View.VISIBLE : View.GONE);
    }

    private RadioGroup makeRadioGroup(String[] labels, int defaultIndex) {
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.HORIZONTAL);
        group.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < labels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setText(labels[i]);
            rb.setTextSize(15);
            rb.setTextColor(0xFFE7EEFA);
            rb.setAllCaps(false);
            rb.setGravity(Gravity.CENTER);
            rb.setButtonTintList(ColorStateList.valueOf(0xFF7AA2FF));
            rb.setSingleLine(true);
            group.addView(rb, new RadioGroup.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            if (i == defaultIndex) group.check(rb.getId());
        }
        return group;
    }

    private void addLabel(LinearLayout parent, String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(0xFF7F8EA8);
        label.setTextSize(11);
        label.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(9);
        lp.bottomMargin = dp(2);
        parent.addView(label, lp);
    }

    private GradientDrawable roundRect(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private void pickImage(int requestCode) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*"});
        startActivityForResult(intent, requestCode);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;

        if (requestCode == REQ_PICK_TOP) {
            loadFromUri(uri, TARGET_TOP);
        } else if (requestCode == REQ_PICK_BOTTOM) {
            loadFromUri(uri, TARGET_BOTTOM);
        } else if (requestCode == REQ_PICK) {
            loadFromUri(uri, TARGET_SINGLE);
        }
    }

    private void loadFromUri(Uri uri, int target) {
        try {
            Bitmap bitmap = decodeSource(ImageDecoder.createSource(getContentResolver(), uri));
            if (bitmap == null) throw new IllegalStateException("decode returned null");
            applyLoadedBitmap(bitmap, target);
            Toast.makeText(this, "图片已载入，拖动/缩放调整构图", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            e.printStackTrace();
            statusView.setText("图片载入失败：" + e.getMessage());
            Toast.makeText(this, "图片载入失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void loadFromFile(File file, int target) {
        if (file == null || !file.exists()) return;
        try {
            Bitmap bitmap = decodeSource(ImageDecoder.createSource(file));
            if (bitmap == null) throw new IllegalStateException("decode returned null");
            applyLoadedBitmap(bitmap, target);
        } catch (Exception e) {
            e.printStackTrace();
            statusView.setText("图片载入失败：" + e.getMessage());
        }
    }

    private void applyLoadedBitmap(Bitmap bitmap, int target) {
        clearCropState();
        enhancedSourceBitmap = null;
        enhancedTopBitmap = null;
        enhancedBottomBitmap = null;
        if (target == TARGET_TOP) {
            if (!separateImages) setSeparateMode(true);
            topBitmap = bitmap;
            preview.setTopSource(bitmap);
            saveBitmapToFile(bitmap, LAST_TOP_IMAGE);
        } else if (target == TARGET_BOTTOM) {
            if (!separateImages) setSeparateMode(true);
            bottomBitmap = bitmap;
            preview.setBottomSource(bitmap);
            saveBitmapToFile(bitmap, LAST_BOTTOM_IMAGE);
        } else {
            if (separateImages) setSeparateMode(false);
            sourceBitmap = bitmap;
            preview.setSource(bitmap);
            saveBitmapToFile(bitmap, LAST_IMAGE);
        }
        refreshEnhancement();
    }

    private Bitmap decodeSource(ImageDecoder.Source src) throws Exception {
        return ImageDecoder.decodeBitmap(src, (decoder, info, source) -> {
            int w = info.getSize().getWidth();
            int h = info.getSize().getHeight();
            int max = Math.max(w, h);
            int sample = Math.max(1, Math.round(max / 2560f));
            decoder.setTargetSampleSize(sample);
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setMutableRequired(false);
        });
    }

    private void refreshEnhancement() {
        if (qualityView == null) return;
        final int generation = enhanceGeneration.incrementAndGet();
        enhancing = false;

        boolean any = separateImages
                ? (topBitmap != null || bottomBitmap != null)
                : sourceBitmap != null;
        if (!any) {
            qualityView.setText("—");
            setApplyEnabled(false);
            updateHint();
            return;
        }

        final boolean sep = separateImages;
        final float topScale = sep
                ? (topBitmap == null ? 0f : ImageEnhancer.requiredScale(topBitmap, 1920, 1080))
                : (sourceBitmap == null ? 0f : ImageEnhancer.requiredScale(sourceBitmap, 1920, 1080));
        final float bottomScale = sep
                ? (bottomBitmap == null ? 0f : ImageEnhancer.requiredScale(bottomBitmap, 1280, 960))
                : (sourceBitmap == null ? 0f : ImageEnhancer.requiredScale(sourceBitmap, 1280, 960));
        final float maxScale = Math.max(topScale, bottomScale);

        if (!enhanceEnabled || maxScale <= 1.03f) {
            showOriginalImages();
            qualityView.setText(maxScale <= 1.03f
                    ? "分辨率足够 · 点击对比"
                    : "原图 · 点击对比");
            setApplyEnabled(true);
            updateHint();
            return;
        }

        enhancing = true;
        setApplyEnabled(false);
        final boolean useAnime = animeEnabled;
        qualityView.setText("正在" + (useAnime ? "动漫增强 " : "增强 ")
                + formatScale(maxScale) + "×…");

        final Bitmap single = sourceBitmap;
        final Bitmap top = topBitmap;
        final Bitmap bottom = bottomBitmap;
        enhanceExecutor.submit(() -> {
            Bitmap enhancedSingle = null;
            Bitmap enhancedTop = null;
            Bitmap enhancedBottom = null;
            try {
                if (sep) {
                    if (top != null && topScale > 1.03f) {
                        enhancedTop = ImageEnhancer.enhance(top, 1920, 1080, useAnime);
                    }
                    if (bottom != null && bottomScale > 1.03f) {
                        enhancedBottom = ImageEnhancer.enhance(bottom, 1280, 960, useAnime);
                    }
                } else if (single != null) {
                    enhancedSingle = ImageEnhancer.enhance(single, 1920, 1080, useAnime);
                }
            } catch (Throwable t) {
                t.printStackTrace();
            }

            final Bitmap resultSingle = enhancedSingle;
            final Bitmap resultTop = enhancedTop;
            final Bitmap resultBottom = enhancedBottom;
            mainHandler.post(() -> {
                if (generation != enhanceGeneration.get()) {
                    return;
                }
                enhancing = false;
                if (sep) {
                    if (resultTop != null) {
                        enhancedTopBitmap = resultTop;
                        preview.setTopSource(resultTop);
                    }
                    if (resultBottom != null) {
                        enhancedBottomBitmap = resultBottom;
                        preview.setBottomSource(resultBottom);
                    }
                } else if (resultSingle != null) {
                    enhancedSourceBitmap = resultSingle;
                    preview.setSource(resultSingle);
                }

                boolean failed = sep
                        ? ((top != null && topScale > 1.03f && resultTop == null)
                        || (bottom != null && bottomScale > 1.03f && resultBottom == null))
                        : (single != null && maxScale > 1.03f && resultSingle == null);

                qualityView.setText(failed
                        ? (useAnime ? "动漫增强失败，使用原图" : "增强失败，使用原图")
                        : "已" + (useAnime ? "动漫增强 " : "增强 ")
                        + formatScale(maxScale) + "× · 点击对比");
                setApplyEnabled(true);
                updateHint();
            });
        });
    }

    private void showOriginalImages() {
        if (!separateImages) {
            if (enhancedSourceBitmap != null && sourceBitmap != null) {
                preview.setSource(sourceBitmap);
            }
            enhancedSourceBitmap = null;
            return;
        }

        if (enhancedTopBitmap != null && topBitmap != null) {
            preview.setTopSource(topBitmap);
        }
        if (enhancedBottomBitmap != null && bottomBitmap != null) {
            preview.setBottomSource(bottomBitmap);
        }
        enhancedTopBitmap = null;
        enhancedBottomBitmap = null;
    }

    private String formatScale(float scale) {
        return String.format(Locale.US, "%.2f", scale);
    }

    private void showCompareDialog() {
        Bitmap original;
        Bitmap enhanced;
        if (separateImages) {
            original = topBitmap;
            enhanced = enhancedTopBitmap;
            if (original == null || enhanced == null) {
                original = bottomBitmap;
                enhanced = enhancedBottomBitmap;
            }
        } else {
            original = sourceBitmap;
            enhanced = enhancedSourceBitmap;
        }

        if (original == null || enhanced == null) {
            Toast.makeText(this, "当前没有增强结果", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(8));
        addCompareRow(content, original, enhanced);

        new AlertDialog.Builder(this)
                .setTitle("画质对比")
                .setView(content)
                .setPositiveButton("关闭", null)
                .show();
    }

    private void addCompareRow(LinearLayout parent, Bitmap original, Bitmap enhanced) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(compareColumn("原图", original),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(compareColumn("增强", enhanced),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row);
    }

    private LinearLayout compareColumn(String label, Bitmap bitmap) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setPadding(dp(4), 0, dp(4), 0);

        TextView text = new TextView(this);
        text.setText(label);
        text.setTextColor(0xFFB8C5DC);
        text.setTextSize(12);
        text.setGravity(Gravity.CENTER);
        column.addView(text);

        ImageView image = new ImageView(this);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setImageBitmap(bitmap);
        column.addView(image, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
        return column;
    }

    private void saveCropState() {
        if (preview == null || !preview.hasSource()) return;
        if (preview.isSeparateMode()) return;
        float[] values = preview.getMatrixValues();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(values[i]);
        }
        getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .putString(KEY_MATRIX, sb.toString())
                .apply();
    }

    private void loadCropState() {
        String raw = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(KEY_MATRIX, null);
        if (raw == null || raw.isEmpty()) return;
        String[] parts = raw.split(",");
        if (parts.length != 9) return;
        float[] values = new float[9];
        try {
            for (int i = 0; i < 9; i++) values[i] = Float.parseFloat(parts[i]);
            savedMatrix = values;
        } catch (Exception e) {
            savedMatrix = null;
        }
    }

    private void clearCropState() {
        savedMatrix = null;
        getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .remove(KEY_MATRIX)
                .apply();
    }

    private void saveBitmapToFile(Bitmap bitmap, String name) {
        try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), name))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void loadLastImages() {
        if (separateImages) {
            loadBitmapFromFile(LAST_TOP_IMAGE, TARGET_TOP);
            loadBitmapFromFile(LAST_BOTTOM_IMAGE, TARGET_BOTTOM);
        } else {
            loadBitmapFromFile(LAST_IMAGE, TARGET_SINGLE);
        }
        refreshEnhancement();
    }

    private void loadBitmapFromFile(String name, int target) {
        File file = new File(getFilesDir(), name);
        if (!file.exists()) return;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            int max = Math.max(bounds.outWidth, bounds.outHeight);
            int sample = Math.max(1, Math.round(max / 2560f));
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            if (bitmap == null) return;

            if (target == TARGET_TOP) {
                topBitmap = bitmap;
                preview.setTopSource(bitmap);
            } else if (target == TARGET_BOTTOM) {
                bottomBitmap = bitmap;
                preview.setBottomSource(bitmap);
            } else {
                sourceBitmap = bitmap;
                preview.setSource(bitmap);
                if (savedMatrix != null) preview.setMatrixValues(savedMatrix);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void applyWallpaper() {
        if (applying) return;
        if (enhancing) {
            Toast.makeText(this, "正在增强画质，请稍候", Toast.LENGTH_SHORT).show();
            return;
        }

        int screen = selectedIndex(screenGroup);
        int type = selectedIndex(typeGroup);

        if (screen == 1 && type == WallpaperApplier.TYPE_LOCK) {
            showUnsupportedBottomLock();
            return;
        }

        boolean needTop = screen == 0 || screen == 2;
        boolean needBottom = screen == 1 || screen == 2;

        if (separateImages) {
            if (needTop && topBitmap == null) {
                Toast.makeText(this, "请先选择上屏图片", Toast.LENGTH_SHORT).show();
                return;
            }
            if (needBottom && bottomBitmap == null) {
                Toast.makeText(this, "请先选择下屏图片", Toast.LENGTH_SHORT).show();
                return;
            }
        } else if (sourceBitmap == null) {
            Toast.makeText(this, "请先选择一张图片", Toast.LENGTH_SHORT).show();
            return;
        }

        // 固定当前构图，避免 Activity 重建后预览回到默认位置。
        saveCropState();

        Bitmap top = null;
        Bitmap bottom = null;
        if (needTop) top = preview.renderTop();
        if (needBottom) bottom = preview.renderBottom();
        if (top == null && bottom == null) return;

        applying = true;
        setApplyEnabled(false);
        applyButton.setText("正在设置…");

        StringBuilder result = new StringBuilder();
        try {
            if (top != null) {
                WallpaperApplier.setTop(this, top, type);
                result.append("上屏 ").append(typeLabel(type)).append(" 已设置");
            }

            if (bottom != null) {
                if (type == WallpaperApplier.TYPE_LOCK) {
                    if (result.length() > 0) result.append("\n");
                    result.append("下屏没有独立锁屏，已跳过");
                } else {
                    boolean auto = AutoConfirmService.isEnabled(this);
                    if (auto) {
                        AutoConfirmService.requestAutoConfirm();
                    } else {
                        AutoConfirmService.cancelAutoConfirm();
                    }

                    long autoStartedAt = AutoConfirmService.pendingAt;
                    boolean launched = WallpaperApplier.launchBottomCropper(
                            this, bottom, bottomDisplayId);
                    if (result.length() > 0) result.append("\n");
                    if (launched) {
                        result.append(auto
                                ? "下屏：正在自动确认…"
                                : "下屏：请在底屏点右上角『仅底部屏幕』");
                        if (auto) {
                            final boolean topWasSet = top != null;
                            applyButton.postDelayed(() -> {
                                if (AutoConfirmService.lastClickedAt >= autoStartedAt
                                        && AutoConfirmService.lastClickedAt > 0) {
                                    statusView.setText((topWasSet
                                            ? "上屏 " + typeLabel(type) + " 已设置\n" : "")
                                            + "下屏壁纸已设置 ✓");
                                } else {
                                    statusView.setText((topWasSet
                                            ? "上屏 " + typeLabel(type) + " 已设置\n" : "")
                                            + "下屏自动确认未完成，请重试或手动点“仅底部屏幕”");
                                }
                            }, 2800);
                        }
                    } else {
                        result.append("下屏启动裁剪器失败");
                    }
                }
            }

            statusView.setText(result.toString());
            Toast.makeText(this, "已提交设置", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            e.printStackTrace();
            statusView.setText("设置失败：" + e.getMessage());
            Toast.makeText(this, "设置失败", Toast.LENGTH_LONG).show();
        } finally {
            if (top != null) top.recycle();
            if (bottom != null) bottom.recycle();
            applying = false;
            applyButton.postDelayed(() -> {
                setApplyEnabled(sourceBitmap != null);
                applyButton.setText("一键设置壁纸");
            }, 1800);
        }
    }

    private void updateHint() {
        if (statusView == null) return;
        boolean hasAny = separateImages
                ? (topBitmap != null || bottomBitmap != null)
                : sourceBitmap != null;
        if (!hasAny) {
            statusView.setText(separateImages
                    ? "先选择上屏图或下屏图，再预览效果。"
                    : "先选择一张图片，再预览双屏效果。");
            if (applyButton != null) setApplyEnabled(false);
            return;
        }
        if (applyButton != null) setApplyEnabled(!enhancing);

        int screen = selectedIndex(screenGroup);
        int type = selectedIndex(typeGroup);
        String hint;

        if (screen == 1 && type == WallpaperApplier.TYPE_LOCK) {
            hint = "下屏没有独立锁屏：这个组合无法设置。";
        } else if (screen == 1 && type == WallpaperApplier.TYPE_BOTH) {
            hint = "下屏没有独立锁屏：将只设置下屏桌面。";
        } else if (screen == 2 && type == WallpaperApplier.TYPE_LOCK) {
            hint = "仅上屏支持锁屏：下屏会被跳过。";
        } else if (screen == 2 && type == WallpaperApplier.TYPE_BOTH) {
            hint = "上屏桌面+锁屏；下屏只设置桌面。";
        } else if (screen == 0 && type == WallpaperApplier.TYPE_LOCK) {
            hint = "设置上屏锁屏壁纸。";
        } else if (screen == 0 && type == WallpaperApplier.TYPE_BOTH) {
            hint = "设置上屏桌面+锁屏壁纸。";
        } else if (screen == 1) {
            hint = "设置下屏桌面（系统裁剪器，可能需一次确认）。";
        } else if (screen == 0) {
            hint = "设置上屏桌面壁纸。";
        } else {
            hint = "同时设置上屏和下屏桌面壁纸。";
        }

        if ((type == WallpaperApplier.TYPE_LOCK || type == WallpaperApplier.TYPE_BOTH)
                && isLockScreenDisabled()) {
            hint += "\n当前系统锁屏已关闭，锁屏壁纸可能不会显示。";
        }
        statusView.setText(hint);
    }

    private void showUnsupportedBottomLock() {
        new AlertDialog.Builder(this)
                .setTitle("下屏没有独立锁屏")
                .setMessage("这台 RP Duo Lite Plus 的锁屏只在上屏。\n\n"
                        + "请选择：\n"
                        + "· 目标屏幕“下屏” + 设置到“桌面”\n"
                        + "· 或目标屏幕“上下屏” + 设置到“共同”（下屏会自动只设桌面）")
                .setPositiveButton("知道了", null)
                .show();
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            Toast.makeText(this, "请在“已下载的服务”中开启「Duo 壁纸 · 下屏自动确认」",
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "无法打开无障碍设置", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshA11y() {
        if (a11yView == null) return;
        boolean on = AutoConfirmService.isEnabled(this);
        a11yView.setText(on
                ? "下屏一键确认：已开启 ✓  （点此管理）"
                : "下屏一键确认：未开启  （点此开启，可自动点“仅底部屏幕”）");
        a11yView.setTextColor(on ? 0xFF77E0A4 : 0xFFFFC46B);
    }

    private boolean isLockScreenDisabled() {
        try {
            return Settings.Secure.getInt(getContentResolver(),
                    "lockscreen.disabled", 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

    private int selectedIndex(RadioGroup group) {
        int id = group.getCheckedRadioButtonId();
        View view = group.findViewById(id);
        return view == null ? 0 : group.indexOfChild(view);
    }

    private String typeLabel(int type) {
        if (type == WallpaperApplier.TYPE_LOCK) return "锁屏";
        if (type == WallpaperApplier.TYPE_BOTH) return "桌面+锁屏";
        return "桌面";
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) refreshA11y();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshA11y();
        if (AutoConfirmService.lastClickedAt > pausedAt && pausedAt > 0) {
            statusView.setText("下屏壁纸已设置 ✓");
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        pausedAt = System.currentTimeMillis();
        saveCropState();
    }

    @Override
    protected void onDestroy() {
        enhanceExecutor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void setApplyEnabled(boolean enabled) {
        if (applyButton == null) return;
        applyButton.setEnabled(enabled);
        applyButton.setAlpha(enabled ? 1f : 0.55f);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
