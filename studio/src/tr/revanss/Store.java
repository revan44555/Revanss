package tr.revanss;

import java.io.*;
import java.nio.file.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class Store {
    static Scan copy(Scan s) {
        Scan result = new Scan();
        result.name = s.name;
        result.language = s.language;
        result.sha = s.sha;
        result.summary = s.summary;
        result.incomplete=s.incomplete; result.merged=s.merged;
        for (Unit u : s.units) {
            Unit v = new Unit(u.key, u.source, u.origin);
            v.target = u.target;
            v.approved = u.approved;
            result.units.add(v);
        }
        return result;
    }
    private static void write(DataOutputStream out, String text) throws IOException {
        byte[] bytes = text.getBytes(UTF_8);
        out.writeInt(bytes.length);
        out.write(bytes);
    }
    private static String read(DataInputStream in) throws IOException {
        int size = in.readInt();
        if (size < 0 || size > 8388608) throw new IOException("Geçersiz alan");
        byte[] bytes = new byte[size];
        in.readFully(bytes);
        return new String(bytes, UTF_8);
    }
    static void save(File dir, Scan s) throws IOException {
        File temp = File.createTempFile("save", ".tmp", dir);
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(temp)))) {
                write(out, s.name);
                write(out, s.language);
                write(out, s.sha);
                write(out, s.summary);
                out.writeInt(s.units.size());
                for (Unit u : s.units) {
                    write(out, u.key);
                    write(out, u.source);
                    write(out, u.origin);
                    write(out, u.target);
                    out.writeBoolean(u.approved);
                }
                out.writeByte((s.incomplete?1:0)|(s.merged?2:0));
            }
            Files.move(temp.toPath(), new File(dir, s.sha + ".rvs").toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { temp.delete(); }
    }
    static Scan load(File file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            Scan s = new Scan();
            s.name = read(in);
            s.language = read(in);
            s.sha = read(in);
            if (!s.sha.matches("[a-f0-9]{64}") || !java.util.Arrays.asList(Language.tags).contains(s.language) || !file.getName().equals(s.sha + ".rvs")) throw new IOException("Proje kimliği uyuşmuyor");
            s.summary = read(in);
            int count = in.readInt();
            if (count < 0 || count > 50000) throw new IOException("Geçersiz kayıt sayısı");
            for (int i = 0; i < count; i++) {
                Unit u = new Unit(read(in), read(in), read(in));
                u.target = read(in);
                u.approved = in.readBoolean();
                s.units.add(u);
            }
            int flags=in.read();
            s.incomplete=flags<0?s.summary.contains("\nBölünmüş paket: "):(flags&1)!=0;
            s.merged=flags>=0 && (flags&2)!=0;
            return s;
        }
    }
}
