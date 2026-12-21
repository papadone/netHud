package com.nethud.app;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class UpdateInstallSuite {
    private static int checks;
    private static void check(boolean ok) { checks++;if(!ok)throw new AssertionError("case "+checks); }
    private static class Fake implements UpdateSessionWriter.Session {
        boolean open,closed,committed,abandoned,synced;
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        public OutputStream open(long length) {
            open=true;
            return new OutputStream() {
                public void write(int b) { data.write(b); }
                public void write(byte[] b,int off,int len) { data.write(b,off,len); }
                public void close() { closed=true;open=false; }
            };
        }
        public void fsync(OutputStream out) { if(!open)throw new AssertionError("fsync after close");synced=true; }
        public void commit() { if(open)throw new SecurityException("stream remains open");committed=true; }
        public void abandon() { abandoned=true; }
    }
    public static void main(String[] args) throws Exception {
        byte[] apk=new byte[]{1,2,3,4,5};Fake ok=new Fake();
        UpdateSessionWriter.transfer(new ByteArrayInputStream(apk),apk.length,ok);
        check(ok.closed && ok.synced && ok.committed && !ok.abandoned);
        check(java.util.Arrays.equals(apk,ok.data.toByteArray()));
        Fake shortFile=new Fake();
        try { UpdateSessionWriter.transfer(new ByteArrayInputStream(apk),apk.length+1,shortFile);throw new AssertionError(); }
        catch(IllegalArgumentException expected) {check(shortFile.closed && shortFile.abandoned && !shortFile.committed);}
        Fake failedRead=new Fake();
        InputStream broken=new InputStream() {
            boolean first=true;
            public int read() throws IOException { if(first){first=false;return 1;}throw new IOException("read failed"); }
            public int read(byte[] b,int o,int l) throws IOException { if(first){first=false;b[o]=1;return 1;}throw new IOException("read failed"); }
        };
        try { UpdateSessionWriter.transfer(broken,apk.length,failedRead);throw new AssertionError(); }
        catch(IOException expected) {check(failedRead.closed && failedRead.abandoned && !failedRead.committed);}
        DevUpdateModel model=new DevUpdateModel();
        check(model.available().isEmpty());model.check();check("0.6.7".equals(model.available()));
        model.start();model.step();check(model.progress()==20);model.cancel();check("cancelled".equals(model.state()));
        model.start();for(int i=0;i<5;i++)model.step();check("ready".equals(model.state()));
        model.finish();check("installed".equals(model.state()) && model.available().isEmpty());
        System.out.println("Update install/model: "+checks+" PASS");
    }
}
