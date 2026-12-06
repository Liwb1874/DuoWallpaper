package com.rpduo.wallpaper;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 只暴露 cache/bottom.png 给系统裁剪器读取。
 * 这样不需要把切割后的壁纸写进相册（MediaStore）。
 */
public class DuoFileProvider extends ContentProvider {

    public static final String AUTHORITY = "com.rpduo.wallpaper.files";
    public static final String FILE_NAME = "bottom.png";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return "image/png";
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (getContext() == null) throw new FileNotFoundException("no context");
        String name = uri == null ? null : uri.getLastPathSegment();
        if (!FILE_NAME.equals(name)) throw new FileNotFoundException("unsupported path: " + uri);

        File file = new File(getContext().getCacheDir(), FILE_NAME);
        if (!file.exists()) throw new FileNotFoundException(file.getAbsolutePath());
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
