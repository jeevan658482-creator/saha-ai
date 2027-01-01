package org.saha.ai;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
/** Read-only, non-exported provider; Android installer receives one temporary URI grant. */
public final class UpdateFileProvider extends ContentProvider {
    @Override public boolean onCreate(){return true;}
    static File verified(Context c){return new File(c.getCacheDir(),"verified-saha-update.apk");}
    private File file(Uri u)throws FileNotFoundException{
        File f=verified(getContext());
        if(u==null||!"/verified-saha-update.apk".equals(u.getPath())||u.getQuery()!=null||!f.isFile())throw new FileNotFoundException();
        return f;
    }
    @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri u){return "application/vnd.android.package-archive";}
    @Override public Cursor query(Uri u,String[] projection,String s,String[] a,String sort){
        try{File f=file(u);String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
            Object[] values=new Object[cols.length];for(int i=0;i<cols.length;i++)values[i]=OpenableColumns.DISPLAY_NAME.equals(cols[i])?"Saha-AI.apk":OpenableColumns.SIZE.equals(cols[i])?f.length():null;
            MatrixCursor c=new MatrixCursor(cols);c.addRow(values);return c;
        }catch(FileNotFoundException e){return null;}
    }
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
