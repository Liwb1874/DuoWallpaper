package com.rpduo.wallpaper;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;

import java.io.File;
import java.io.FileOutputStream;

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
        File cacheFile = new File(activity.getCacheDir(), DuoFileProvider.FILE_NAME);
        try (FileOutputStream out = new FileOutputStream(cacheFile)) {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                return false;
            }
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }

        Uri uri = Uri.parse("content://" + DuoFileProvider.AUTHORITY
                + "/" + DuoFileProvider.FILE_NAME);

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

            // 裁剪器读取完成后删除临时文件；不写相册、不留下切割后的壁纸。
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                //noinspection ResultOfMethodCallIgnored
                cacheFile.delete();
            }, 5 * 60 * 1000L);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            //noinspection ResultOfMethodCallIgnored
            cacheFile.delete();
            return false;
        }
    }
}
