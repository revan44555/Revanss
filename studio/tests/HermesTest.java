package tr.revanss;

import java.io.IOException;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CancellationException;

public final class HermesTest {
    private static final String PATH="assets/index.android.bundle";
    private static final String STORY="You hear footsteps.\nDo you open the door?";
    private static final String DIALOG="Gün ışığı 🎭";
    private static final String JSON="{\"story\":\""+String.join("",Collections.nCopies(90,"chapter "))+"\"}";

    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    /** Independent synthetic table layout, including a first identifier and a long entry. */
    private static byte[] fixture() {
        byte[] property="dialog".getBytes(StandardCharsets.US_ASCII);
        byte[] story=STORY.getBytes(StandardCharsets.US_ASCII);
        byte[] dialog=DIALOG.getBytes(StandardCharsets.UTF_16LE);
        byte[] json=JSON.getBytes(StandardCharsets.US_ASCII);
        int a=property.length, b=a+story.length, c=b+dialog.length;
        ByteBuffer f=ByteBuffer.allocate(176+c+json.length).order(ByteOrder.LITTLE_ENDIAN);
        f.putLong(0x1f1903c103bc1fc6L).putInt(98);
        f.position(32);
        f.putInt(f.capacity()).putInt(0).putInt(1).putInt(2).putInt(1)
                .putInt(4).putInt(1).putInt(c+json.length);
        f.position(140);
        f.putInt(0x80000001).putInt(3).putInt(0);
        f.putInt(a<<24).putInt(story.length<<24 | a<<1)
                .putInt(DIALOG.length()<<24 | b<<1 | 1).putInt(255<<24);
        f.putInt(c).putInt(json.length);
        f.put(property).put(story).put(dialog).put(json);
        return f.array();
    }

    private static void reject(int field,int value) throws Exception {
        byte[] bytes=fixture();
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(field,value);
        try { Hermes.read(PATH,bytes); throw new AssertionError("Accepted invalid field "+field); }
        catch (IOException expected) { }
    }

    public static void main(String[] args) throws Exception {
        byte[] bytes=fixture(), before=bytes.clone();
        List<Unit> rows=Hermes.read(PATH,bytes);
        check(Arrays.equals(bytes,before) && rows.size()==3);
        check(STORY.equals(rows.get(0).source) && DIALOG.equals(rows.get(1).source));
        check(JSON.equals(rows.get(2).source));
        for (int i=0;i<rows.size();i++) {
            check(rows.get(i).origin.equals("Hermes:"+PATH));
            check(rows.get(i).key.equals("hbc:"+(i+1)));
        }
        reject(0,0);
        reject(8,97);
        reject(32,1024);
        reject(40,Integer.MAX_VALUE);
        reject(44,-1);
        reject(48,3);
        reject(52,251000);
        reject(60,Integer.MAX_VALUE);
        reject(140,1);
        reject(144,4);
        reject(164,0xff000002);
        reject(168,-1);
        reject(172,Integer.MAX_VALUE);
        Thread.currentThread().interrupt();
        try { Hermes.read(PATH,bytes); throw new AssertionError(); }
        catch (CancellationException expected) { Thread.interrupted(); }
        System.out.println("HermesTest OK");
    }
}
