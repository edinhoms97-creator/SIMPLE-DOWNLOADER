package com.smarted.simpledownloader.install;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Provedor minimo que entrega o APK baixado ao instalador do sistema.
 *
 * Substitui o FileProvider do AndroidX (que adicionaria dependencias ao APK).
 * O provedor nao e exportado: o acesso ocorre apenas por URI temporaria
 * (FLAG_GRANT_READ_URI_PERMISSION) concedida ao instalador.
 */
public final class ApkContentProvider extends ContentProvider {

    /** URI de conteudo para um APK: content://<pacote>.apk/<nome_do_arquivo>.apk */
    public static Uri uriFor(Context context, File apk) {
        return new Uri.Builder()
                .scheme("content")
                .authority(context.getPackageName() + ".apk")
                .appendPath(apk.getName())
                .build();
    }

    private File resolve(Uri uri) {
        Context context = getContext();
        if (context == null) {
            return null;
        }
        String name = uri.getLastPathSegment();
        if (!ApkFiles.isSafeName(name)) {
            return null;
        }
        File file = new File(ApkFiles.dir(context), name);
        return file.isFile() ? file : null;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return ApkFiles.MIME_APK;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = resolve(uri);
        if (file == null) {
            throw new FileNotFoundException("APK nao encontrado: " + uri);
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File file = resolve(uri);
        if (file == null) {
            return null;
        }
        MatrixCursor cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, 1);
        cursor.addRow(new Object[]{file.getName(), file.length()});
        return cursor;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
