package dev.roomy;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.util.Locale;

/** Private provider. The viewer gets a temporary grant for one exact URI. */
public final class ViewerProvider extends ContentProvider {
    static final String AUTHORITY="dev.roomy.viewer";

    static Uri uri(String relative) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
            .appendPath(relative).build();
    }

    static File resolve(File root, Uri uri) throws FileNotFoundException {
        String path=uri.getLastPathSegment();
        if(path==null || !uri(path).equals(uri) || path.startsWith("/") || path.indexOf('\0')>=0)
            throw new FileNotFoundException();
        try {
            File base=root.getCanonicalFile();
            File file=new File(base,path);
            if(file.getCanonicalFile().equals(file) && file.getPath().startsWith(base.getPath()+"/")
                    && file.isFile() && file.canRead()) return file;
        } catch(IOException | SecurityException ignored) {}
        throw new FileNotFoundException();
    }

    static String type(String name) {
        int dot=name.lastIndexOf('.');
        String mime=dot<0?null:MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(name.substring(dot+1).toLowerCase(Locale.ROOT));
        return mime==null?"*/*":mime;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) {
        String name=uri.getLastPathSegment();
        return name==null?null:type(new File(name).getName());
    }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        if(!"r".equals(mode)) throw new FileNotFoundException("Read only");
        return ParcelFileDescriptor.open(resolve(Scans.BASE,uri),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri,String[] columns,String selection,String[] args,String sort) {
        File file;
        try { file=resolve(Scans.BASE,uri); }
        catch(FileNotFoundException e) { return null; }
        if(columns==null) columns=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor cursor=new MatrixCursor(columns);
        MatrixCursor.RowBuilder row=cursor.newRow();
        for(String key:columns) {
            if(OpenableColumns.DISPLAY_NAME.equals(key)) row.add(file.getName());
            else if(OpenableColumns.SIZE.equals(key)) row.add(file.length());
            else row.add(null);
        }
        return cursor;
    }
    @Override public Uri insert(Uri uri,ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri,ContentValues v,String s,String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri,String s,String[] args) { throw new UnsupportedOperationException(); }
}
