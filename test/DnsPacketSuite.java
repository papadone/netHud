package com.nethud.app;

import java.net.DatagramPacket;
import java.lang.reflect.Method;
import java.util.Arrays;

/** Wire-format packets delivered to the exact production receive validator. No network. */
public final class DnsPacketSuite {
    static int checks, failures;
    static final DnsProbe probe = new DnsProbe(null, 0, 0, 0);
    static Method matching;
    static byte[] hex(String s) {
        s = s.replace(" ", "");
        byte[] b = new byte[s.length()/2];
        for (int i=0;i<b.length;i++) b[i]=(byte)Integer.parseInt(s.substring(i*2,i*2+2),16);
        return b;
    }
    static final byte[] QUESTION = hex("076578616d706c6503636f6d00 0001 0001");
    static byte[] concat(byte[]... parts) {
        int n=0; for(byte[] b:parts)n+=b.length;
        byte[] out=new byte[n]; int p=0;
        for(byte[] b:parts){System.arraycopy(b,0,out,p,b.length);p+=b.length;}
        return out;
    }
    static byte[] packet(int flags, int an, int ns, int ar, byte[] records) {
        byte[] header=hex("1234 8180 0001 0000 0000 0000");
        header[2]=(byte)(flags>>8); header[3]=(byte)flags;
        header[7]=(byte)an;header[9]=(byte)ns;header[11]=(byte)ar;
        return concat(header,QUESTION,records);
    }
    static final byte[] A = hex("c00c 0001 0001 0000003c 0004 5db8d822");
    static boolean accepts(byte[] b, int offset, int len, int id) throws Exception {
        return (Boolean)matching.invoke(probe,new DatagramPacket(b,offset,len),id);
    }
    static void check(String name, byte[] b, boolean expected) throws Exception {
        checks++; boolean actual=accepts(b,0,b.length,0x1234);
        if(actual!=expected){failures++;System.out.println("FAIL "+name+" expected="+expected+" actual="+actual);}
        else System.out.println("PASS "+name);
    }
    static void field(String name, byte[] b,int at,int value,boolean expected)throws Exception {
        b=b.clone();b[at]=(byte)value;check(name,b,expected);
    }
    public static void main(String[] args)throws Exception {
        matching=DnsProbe.class.getDeclaredMethod("isMatchingResponse",DatagramPacket.class,int.class);
        matching.setAccessible(true);
        byte[] good=packet(0x8180,1,0,0,A);
        check("compressed A answer",good,true);
        check("uncompressed owner",packet(0x8180,1,0,0,concat(Arrays.copyOf(QUESTION,13),Arrays.copyOfRange(A,2,A.length))),true);
        check("NODATA correct response",packet(0x8180,0,0,0,new byte[0]),true);
        check("SERVFAIL response is server reachability",packet(0x8182,0,0,0,new byte[0]),true);
        check("REFUSED response is server reachability",packet(0x8185,0,0,0,new byte[0]),true);
        byte[] soa=hex("c00c 0006 0001 0000003c 0026 026e73c00c 0a686f73746d6173746572c00c 00000001 00000002 00000003 00000004 00000005");
        check("NXDOMAIN with compressed SOA",packet(0x8183,0,1,0,soa),true);
        byte[] cname=hex("c00c 0005 0001 0000003c 0008 05616c696173c00c c029 0001 0001 0000003c 0004 01020304");
        check("CNAME plus compressed alias A",packet(0x8180,2,0,0,cname),true);
        check("EDNS OPT",packet(0x81a0,1,0,1,concat(A,hex("00 0029 1000 00008000 0000"))),true);
        check("unknown RR remains opaque",packet(0x8180,0,0,1,hex("c00c ff00 0001 00000000 0002 dead")),true);
        check("TC complete question no answers",packet(0x8380,0,0,0,new byte[0]),true);
        check("TC with complete record",packet(0x8380,1,0,0,A),true);
        field("ASCII case insensitive question",good,13,'E',true);
        field("wrong ID",good,0,0x99,false);
        field("QR clear",good,2,0x01,false);
        field("wrong opcode",good,2,0x89,false);
        field("reserved Z flag",good,3,0xc0,false);
        field("wrong QNAME",good,13,'z',false);
        field("wrong QTYPE",good,26,28,false);
        field("wrong QCLASS",good,28,3,false);
        field("no question",good,5,0,false);
        field("two questions",good,5,2,false);
        field("huge answer count",good,6,0xff,false);
        check("header only",Arrays.copyOf(good,12),false);
        for(int n=0;n<good.length;n++) check("cut A packet at "+n,Arrays.copyOf(good,n),false);
        check("TC does not excuse missing records",Arrays.copyOf(packet(0x8380,1,0,0,A),35),false);
        check("extra trailing byte",concat(good,new byte[1]),false);
        field("RDLENGTH outside datagram",good,40,255,false);
        field("A RDATA invalid size",good,40,3,false);
        field("invalid label tag",good,12,0x40,false);
        field("oversized label tag",good,12,0x80,false);
        byte[] qpointer=concat(Arrays.copyOf(good,12),hex("c00c 0001 0001"));
        check("question self pointer",qpointer,false);
        check("question two pointer cycle",concat(Arrays.copyOf(good,12),hex("c00e c00c 0001 0001")),false);
        check("question pointer out of packet",concat(Arrays.copyOf(good,12),hex("c0ff 0001 0001")),false);
        field("owner pointer into header",good,30,0,false);
        field("owner pointer into label bytes",good,30,13,false);
        field("owner pointer forward",good,30,40,false);
        check("owner self pointer",packet(0x8180,1,0,0,hex("c01d 0001 0001 00000000 0000")),false);
        check("single pointer byte",packet(0x8180,1,0,0,hex("c0")),false);
        check("unterminated owner label",packet(0x8180,1,0,0,hex("0261")),false);
        check("CNAME broken pointer",packet(0x8180,1,0,0,hex("c00c 0005 0001 00000000 0002 c0ff")),false);
        check("SOA damaged name",packet(0x8183,0,1,0,hex("c00c 0006 0001 00000000 0001 c0")),false);
        byte[] longName=new byte[257]; int p=0;
        for(int j=0;j<4;j++){longName[p++]=63;for(int k=0;k<63;k++)longName[p++]='x';}
        check("expanded name over 255",packet(0x8180,1,0,0,concat(longName,Arrays.copyOfRange(A,2,A.length))),false);
        byte[] offset=concat(hex("ffffeeee"),good,hex("beef"));
        checks++; if(!accepts(offset,4,good.length,0x1234)){failures++;System.out.println("FAIL nonzero packet offset");}
        checks++; if(accepts(offset,4,12,0x1234)){failures++;System.out.println("FAIL buffer bytes outside length ignored");}
        // Every possible single-byte mutation must finish without escaping the parser.
        for(int i=0;i<good.length;i++)for(int v=0;v<256;v++){
            byte[] b=good.clone();b[i]=(byte)v;accepts(b,0,b.length,0x1234);
        }
        checks++;System.out.println("PASS bounded mutation sweep "+good.length*256+" packets");
        System.out.println("DNS checks="+checks+" failures="+failures);
        if(failures!=0)System.exit(1);
    }
}
