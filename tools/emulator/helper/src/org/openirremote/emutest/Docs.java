package org.openirremote.emutest;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import android.util.Log;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * One folder, "EmuTest files", in the system file picker. Files the test script copies into
 * files/in/ are listed for opening; files the app saves land in files/out/, where the script reads them.
 */
public class Docs extends DocumentsProvider {
    private static final String TAG = "EmuHelper";
    private static final String DIR = "dir";
    private static final String[] ROOT_COLS = {Root.COLUMN_ROOT_ID, Root.COLUMN_TITLE, Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_FLAGS, Root.COLUMN_ICON};
    private static final String[] DOC_COLS = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};

    @Override public boolean onCreate() { return true; }

    private File folder(String name) {
        File f = new File(getContext().getFilesDir(), name);
        f.mkdirs();
        return f;
    }

    private File file(String docId) throws FileNotFoundException {
        int slash = docId.indexOf('/');
        if (slash < 0) throw new FileNotFoundException(docId);
        String where = docId.substring(0, slash), name = docId.substring(slash + 1);
        if (!where.equals("in") && !where.equals("out") || name.contains("/")) throw new FileNotFoundException(docId);
        return new File(folder(where), name);
    }

    @Override
    public Cursor queryRoots(String[] projection) {
        MatrixCursor c = new MatrixCursor(projection != null ? projection : ROOT_COLS);
        c.newRow().add(Root.COLUMN_ROOT_ID, "emutest").add(Root.COLUMN_TITLE, "EmuTest files")
                .add(Root.COLUMN_DOCUMENT_ID, DIR).add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE | Root.FLAG_LOCAL_ONLY)
                .add(Root.COLUMN_ICON, android.R.drawable.ic_menu_save);
        return c;
    }

    private void addDir(MatrixCursor c) {
        c.newRow().add(Document.COLUMN_DOCUMENT_ID, DIR).add(Document.COLUMN_DISPLAY_NAME, "EmuTest files")
                .add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR).add(Document.COLUMN_FLAGS, Document.FLAG_DIR_SUPPORTS_CREATE)
                .add(Document.COLUMN_SIZE, null).add(Document.COLUMN_LAST_MODIFIED, null);
    }

    private void addFile(MatrixCursor c, String where, File f) {
        c.newRow().add(Document.COLUMN_DOCUMENT_ID, where + "/" + f.getName()).add(Document.COLUMN_DISPLAY_NAME, f.getName())
                .add(Document.COLUMN_MIME_TYPE, "application/octet-stream").add(Document.COLUMN_FLAGS, Document.FLAG_SUPPORTS_WRITE)
                .add(Document.COLUMN_SIZE, f.length()).add(Document.COLUMN_LAST_MODIFIED, f.lastModified());
    }

    @Override
    public Cursor queryDocument(String docId, String[] projection) throws FileNotFoundException {
        MatrixCursor c = new MatrixCursor(projection != null ? projection : DOC_COLS);
        if (DIR.equals(docId)) addDir(c);
        else addFile(c, docId.substring(0, docId.indexOf('/')), file(docId));
        return c;
    }

    @Override
    public Cursor queryChildDocuments(String parentId, String[] projection, String sortOrder) {
        MatrixCursor c = new MatrixCursor(projection != null ? projection : DOC_COLS);
        File[] files = folder("in").listFiles();
        if (files != null) for (File f : files) addFile(c, "in", f);
        return c;
    }

    @Override
    public String createDocument(String parentId, String mimeType, String displayName) throws FileNotFoundException {
        File f = new File(folder("out"), displayName.replace('/', '_'));
        try { f.createNewFile(); } catch (IOException e) { throw new FileNotFoundException(e.toString()); }
        Log.i(TAG, "created out/" + f.getName());
        return "out/" + f.getName();
    }

    @Override
    public ParcelFileDescriptor openDocument(String docId, String mode, CancellationSignal signal) throws FileNotFoundException {
        Log.i(TAG, "open " + docId + " mode " + mode);
        return ParcelFileDescriptor.open(file(docId), ParcelFileDescriptor.parseMode(mode));
    }
}
