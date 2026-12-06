package com.rpduo.wallpaper;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.WallpaperManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Display;

import java.io.OutputStream;

public final class WallpaperApplier {

    public static final int TYPE_HOME = 0;
    public static final int TYPE_LOCK = 1;
    public static final int TYPE_BOTH = 2;

    private WallpaperApplier() {
    }

    public static int findBottomDisplayId(Context context) {
        DisplayManager dm = context.getSystemService(DisplayManager.class);
        if (dm != null) {
            for (Display display : dm.getDisplays()) {
                if (display.getDisplayId() != Display.DEFAULT_DISPLAY
                        && (display.getFlags() & Display.FLAG_PRESENTATION) != 0) {
                    return display.getDisplayId();
                }
            }
        }
        return 2;
    }

    public static void setTop(Context context, Bitmap bitmap, int type) throws Exception {
        int which;
        if (type == TYPE_LOCK) {
            which = WallpaperManager.FLAG_LOCK;
        } else if (type == TYPE_BOTH) {
            which = WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK;
        } else {
            which = WallpaperManager.FLAG_SYSTEM;
        }
        // 显式告诉系统“整张图都可见”，避免系统按自己的 desired size 重新裁切，
        // 导致设置后画面相对预览向上/向下偏移。
        Rect visibleCropHint = new Rect(0, 0, bitmap.getWidth(), bitmap.getHeight());
        WallpaperManager.getInstance(context).setBitmap(bitmap, visibleCropHint, true, which);
    }

    public static boolean launchBottomCropper(Activity activity, Bitmap bitmap, int displayId) {
        Uri uri = saveToMediaStore(activity, bitmap);
        if (uri == null) return false;

        try {
            WallpaperManager wm = WallpaperManager.getInstance(activity);
            Intent intent = wm.getCropAndSetWallpaperIntent(uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            intent.addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);

            ActivityOptions options = ActivityOptions.makeBasic();
            options.setLaunchDisplayId(displayId);
            activity.startActivity(intent, options.toBundle());
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    private static Uri saveToMediaStore(Context context, Bitmap bitmap) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME,
                "duo_bottom_" + System.currentTimeMillis() + ".png");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        values.put(MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/DuoWallpaper");
        values.put(MediaStore.Images.Media.IS_PENDING, 1);

        Uri uri = null;
        try {
            uri = context.getContentResolver()
                    .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) return null;

            try (OutputStream os = context.getContentResolver().openOutputStream(uri)) {
                if (os == null) throw new IllegalStateException("openOutputStream returned null");
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, os)) {
                    throw new IllegalStateException("bitmap compress failed");
                }
            }

            ContentValues done = new ContentValues();
            done.put(MediaStore.Images.Media.IS_PENDING, 0);
            context.getContentResolver().update(uri, done, null, null);
            return uri;
        } catch (Exception e) {
            e.printStackTrace();
            if (uri != null) {
                try {
                    context.getContentResolver().delete(uri, null, null);
                } catch (Exception ignored) {
                }
            }
            return null;
        }
    }
}
