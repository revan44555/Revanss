package tr.revanss;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Read-only HBC 98 string-table inventory. Does not interpret instructions or load JS. */
final class Hermes {
    private static final int M=1024*1024, HEADER=128, FUNCTION=12;
    private static final long MAGIC=0x1f1903c103bc1fc6L;

    private static void check(boolean condition) throws IOException {
        if (!condition) throw new IOException("Hermes 98 dize tablosu bozuk veya sınırı aşıyor.");
    }

    private static int advance(int start,int count,int width,int limit) throws IOException {
        check(count>=0 && (long)count*width<=limit-start);
        return start+count*width;
    }

    static List<Unit> read(String path,byte[] data) throws Exception {
        Scanner.check();
        check(path!=null && data!=null && data.length>=HEADER && data.length<=32*M);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getLong(0)!=MAGIC || b.getInt(8)!=98)
            throw new IOException("Yalnızca Hermes bytecode sürüm 98 destekleniyor.");
        check(b.getInt(32)==data.length);
        int functions=b.getInt(40), runs=b.getInt(44), identifiers=b.getInt(48);
        int strings=b.getInt(52), extended=b.getInt(56), bytes=b.getInt(60);
        check(strings>=0 && strings<=250000 && runs<=strings && identifiers<=strings && extended<=strings);
        int kinds=advance(HEADER,functions,FUNCTION,data.length);
        int hashes=advance(kinds,runs,4,data.length);
        int index=advance(hashes,identifiers,4,data.length);
        int overflow=advance(index,strings,4,data.length);
        int storage=advance(overflow,extended,8,data.length);
        advance(storage,bytes,1,data.length);

        // A kind run contains its count in the low 31 bits; the high bit identifies
        // JS property names. Skipping such a run must not renumber later strings.
        String origin="Hermes:"+path;
        List<Unit> found=new ArrayList<>();
        int id=0, skipped=0, remaining=8*M;
        for (int r=0;r<runs;r++) {
            int descriptor=b.getInt(kinds+4*r);
            int count=descriptor&Integer.MAX_VALUE;
            check(count>0 && count<=strings-id);
            boolean identifier=descriptor<0;
            if (identifier) skipped+=count;
            for (int j=0;j<count;j++,id++) {
                Scanner.check();
                int packed=b.getInt(index+4*id);
                boolean wide=(packed&1)!=0;
                int offset=(packed>>>1)&0x7fffff;
                int length=packed>>>24;
                if (length==255) {
                    check(offset<extended);
                    int p=overflow+offset*8;
                    offset=b.getInt(p);
                    length=b.getInt(p+4);
                }
                check(offset>=0 && length>=0 && (long)length*(wide?2:1)<=bytes-offset);
                if (identifier) continue;
                check(length<=remaining);
                remaining-=length;
                int start=storage+offset;
                String text;
                if (wide) {
                    // JS can contain individual UTF-16 code units. Avoid replacing them
                    // or stripping a leading BOM from the recorded literal.
                    char[] chars=new char[length];
                    for (int k=0;k<length;k++) {
                        if ((k&16383)==0) Scanner.check();
                        chars[k]=b.getChar(start+2*k);
                    }
                    text=new String(chars);
                } else {
                    for (int k=0;k<length;k++) {
                        if ((k&16383)==0) Scanner.check();
                        check(data[start+k]>=0);
                    }
                    text=new String(data,start,length,StandardCharsets.US_ASCII);
                }
                found.add(new Unit("hbc:"+id,text,origin));
            }
        }
        check(id==strings && skipped==identifiers);
        return found;
    }
}
