package tr.revanss;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public class ReactTextTest {
    public static void main(String[] args) throws Exception {
        String path="assets/dialogue.json";
        String json="{ \"text\":\"Open the door\", \"id\":42, \"metadata\":{\"text\":\"Skip\"}}";
        byte[] bytes=json.getBytes(UTF_8);
        List<Unit> rows=ReactText.read(path,bytes);
        assert rows.size()==1;
        Unit u=rows.get(0);
        u.target="Kapıyı aç";
        u.approved=true;
        assert new String(ReactText.apply(path,bytes,rows),UTF_8).equals(json.replace(u.source,u.target));
        try {
            ReactText.apply(path,json.replace("Open","Close").getBytes(UTF_8),rows);
            throw new AssertionError();
        } catch(java.io.IOException expected) {}
        System.out.println("React JSON OK");
    }
}
