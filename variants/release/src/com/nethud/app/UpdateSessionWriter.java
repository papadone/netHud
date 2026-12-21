package com.nethud.app;

import java.io.InputStream;
import java.io.OutputStream;

/** Makes closing the APK stream a precondition of commit. */
final class UpdateSessionWriter {
    interface Session {
        OutputStream open(long length) throws Exception;
        void fsync(OutputStream stream) throws Exception;
        void commit() throws Exception;
        void abandon();
    }
    static void transfer(InputStream input,long length,Session session) throws Exception {
        boolean committed=false;
        try {
            long copied=0;
            try (OutputStream output=session.open(length)) {
                byte[] buffer=new byte[16384]; int n;
                while ((n=input.read(buffer))!=-1) {
                    copied+=n;
                    if(copied>length) throw new IllegalArgumentException("APK grew during install");
                    output.write(buffer,0,n);
                }
                if(copied!=length) throw new IllegalArgumentException("APK shrank during install");
                session.fsync(output);
            }
            session.commit();
            committed=true;
        } finally {
            if(!committed) session.abandon();
        }
    }
}
