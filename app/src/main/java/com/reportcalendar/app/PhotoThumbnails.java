package com.reportcalendar.app;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One decoder limits peak memory even when a selection contains many large originals. */
final class PhotoThumbnails {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static void load(ImageView image, Uri uri, int pixels, int placeholder) {
        load(image,uri,pixels,placeholder,null);
    }
    static void load(ImageView image, Uri uri, int pixels, int placeholder, Runnable failed) {
        image.setImageResource(placeholder);
        Object request = new Object();
        image.setTag(request);
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) { if (failed != null) failed.run(); return; }
        ContentResolver resolver = image.getContext().getApplicationContext().getContentResolver();
        WeakReference<ImageView> target = new WeakReference<>(image);
        int limit = Math.min(512, Math.max(128, pixels));
        WORKER.execute(() -> {
            if (target.get() == null) return;
            Bitmap ready = decode(resolver, uri, limit);
            MAIN.post(() -> {
                ImageView current = target.get();
                if (current == null || current.getTag() != request) return;
                if (ready != null) current.setImageBitmap(ready);
                else if (failed != null) failed.run();
            });
        });
    }

    private static Bitmap decode(ContentResolver resolver, Uri uri, int limit) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream in = resolver.openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, options);
            }
            int edge = Math.max(options.outWidth, options.outHeight);
            if (options.outWidth <= 0 || options.outHeight <= 0) return null;
            options.inSampleSize = 1;
            while (edge > (long) limit * options.inSampleSize) options.inSampleSize *= 2;
            options.inJustDecodeBounds = false;
            try (InputStream in = resolver.openInputStream(uri)) {
                return BitmapFactory.decodeStream(in, null, options);
            }
        } catch (Exception unavailable) {
            // A removed file or revoked permission must not remove the stored attachment.
            return null;
        }
    }
}
