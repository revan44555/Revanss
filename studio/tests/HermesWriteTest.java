package tr.revanss;

import java.io.IOException;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

public final class HermesWriteTest {
    private static final String PATH="assets/index.android.bundle";
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    private static byte[] seal(byte[] bytes) throws Exception {
        MessageDigest d=MessageDigest.getInstance("SHA-1");
        d.update(bytes,0,bytes.length-20);
        System.arraycopy(d.digest(),0,bytes,bytes.length-20,20);
        return bytes;
    }

    // The identifier overlaps the first sentence. Include both kinds of function headers.
    static byte[] writableFixture() throws Exception {
        byte[] a="Please open the door.".getBytes(StandardCharsets.US_ASCII);
        byte[] b="I know the truth.".getBytes(StandardCharsets.US_ASCII);
        int code=(176+a.length+b.length+3)&~3,info=code+8,debug=info+40;
        ByteBuffer f=ByteBuffer.allocate(debug+36).order(ByteOrder.LITTLE_ENDIAN);
        f.putLong(0x1f1903c103bc1fc6L).putInt(98);
        f.position(32);
        f.putInt(f.capacity()).putInt(0).putInt(2).putInt(2).putInt(1)
                .putInt(3).putInt(0).putInt(a.length+b.length);
        f.putInt(108,debug);
        f.position(128);
        f.putInt(0x4000000|code).putInt(4).putInt(0);
        f.putInt(info).putInt(0).putInt(0x20000000);
        f.putInt(0x80000001).putInt(2).putInt(0);
        f.putInt(6<<24).putInt(a.length<<24).putInt((b.length<<24)|(a.length<<1)).put(a).put(b);
        f.putLong(code,0x123456789abcdefL);
        f.putInt(info,code+4).putInt(info+12,4);
        return seal(f.array());
    }

    private static void reject(byte[] bytes,Unit... rows) throws Exception {
        try { Hermes.apply(PATH,bytes,Arrays.asList(rows)); throw new AssertionError(); }
        catch (IOException expected) { }
    }

    public static void main(String[] args) throws Exception {
        byte[] data=writableFixture(),before=data.clone();
        List<Unit> rows=Hermes.read(PATH,data);
        Unit first=rows.get(0),second=rows.get(1);
        first.target="Lütfen kapıyı aç. 🗝";
        second.target=String.join("",Collections.nCopies(52,"Truth"));
        reject(data,first);
        first.approved=second.approved=true;
        reject(data,first,first);
        Unit stale=new Unit(first.key,"Other story.",first.origin);
        stale.approved=true; stale.target="Başka bir hikâye.";
        reject(data,stale);
        Unit property=new Unit("hbc:0","Please",first.origin);
        property.approved=true; property.target="Lütfen";
        reject(data,property);
        byte[] corrupt=data.clone();
        corrupt[140]=0;
        reject(corrupt,first);
        reject(seal(corrupt),first);
        byte[] result=Hermes.apply(PATH,data,rows);
        check(Arrays.equals(data,before) && Arrays.equals(result,seal(result.clone())));
        List<Unit> translated=Hermes.read(PATH,result);
        check(first.target.equals(translated.get(0).source) && second.target.equals(translated.get(1).source));
        ByteBuffer b=ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);
        check(b.getInt(56)==1 && b.getInt(164)==6<<24 && b.get(184)=='P');
        int info=b.getInt(140),code=b.getInt(128)&0x1ffffff;
        check((b.getInt(128)>>>25)==2 && b.getInt(108)==info+40 && code+8==info);
        check(b.getInt(info)==code+4 && b.getLong(code)==0x123456789abcdefL);
        Unit shorter=translated.get(1);
        shorter.approved=true; shorter.target="Biliyorum.";
        byte[] revised=Hermes.apply(PATH,result,Collections.singletonList(shorter));
        check(ByteBuffer.wrap(revised).order(ByteOrder.LITTLE_ENDIAN).getInt(56)==0);
        check(first.target.equals(Hermes.read(PATH,revised).get(0).source));
        System.out.println("HermesWriteTest OK");
    }
}
