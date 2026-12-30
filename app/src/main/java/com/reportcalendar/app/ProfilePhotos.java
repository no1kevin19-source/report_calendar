package com.reportcalendar.app;

import android.content.Context;
import android.net.Uri;
import android.widget.ImageView;

/** Device-only avatar selection, keyed by UID; never sends a content URI to Firebase. */
final class ProfilePhotos {
    static String get(Context context, String uid) {
        return context.getSharedPreferences("account_avatars", Context.MODE_PRIVATE).getString(uid, "");
    }
    static boolean save(Context context, String uid, String uri) {
        return context.getSharedPreferences("account_avatars", Context.MODE_PRIVATE).edit().putString(uid, uri).commit();
    }
    static void show(Context context, ImageView view, String value) {
        int inset = Math.round(12 * context.getResources().getDisplayMetrics().density);
        Runnable fitPlaceholder = () -> view.setPadding(inset,inset,inset,inset);
        view.setPadding(0,0,0,0);
        PhotoThumbnails.load(view, Uri.parse(value), 512, R.drawable.ic_person,fitPlaceholder);
    }
}
