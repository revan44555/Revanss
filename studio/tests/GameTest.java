package tr.revanss;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

public class GameTest {
    static void translate(Scan s, InputStream translations) throws Exception {
        Map<String,String> words=new HashMap<>();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(translations,StandardCharsets.UTF_8))){
            for(String line;(line=reader.readLine())!=null;){
                String[] pair=line.split("\t",2);
                words.put(pair[0],pair[1]);
            }
        }
        int n=0;
        for(Unit u:s.units)if(u.origin.equals("res")) {
            u.target=words.remove(u.key);
            if(!Quality.errors(u).isEmpty())throw new AssertionError(u.key);
            u.approved=true;
            n++;
        }
        if(!words.isEmpty()||n!=11)throw new AssertionError(words.toString());
    }
    public static void main(String[] args)throws Exception {
        File game=new File("build/game.apk");
        Scan project=Scanner.scan(game);
        translate(project,new FileInputStream("demo/translations.tsv"));
        KeyStore store=KeyStore.getInstance("PKCS12");
        char[] pass="android".toCharArray();
        try(InputStream in=new FileInputStream(args[0])){store.load(in,pass);}
        KeyStore.PrivateKeyEntry identity=(KeyStore.PrivateKeyEntry)store.getEntry("local",new KeyStore.PasswordProtection(pass));
        File dest=new File("build/game-tr.apk");
        Scan bad=Store.copy(project);
        bad.sha="wrong";
        try{GameBuild.build(game,dest,bad,identity);throw new AssertionError();}
        catch(IOException expected){if(!expected.getMessage().contains("değişmiş"))throw expected;}
        GameBuild.build(game,dest,project,identity);
        if(!Scanner.scan(game).sha.equals(project.sha))throw new AssertionError("Source changed");
        try(ZipFile a=new ZipFile(game); ZipFile b=new ZipFile(dest)){
            for(ZipEntry e:Collections.list(a.entries())){
                if(e.getName().equals("resources.arsc")||e.getName().startsWith("META-INF/"))continue;
                ZipEntry other=b.getEntry(e.getName());
                if(other==null||other.getCrc()!=e.getCrc())throw new AssertionError(e.getName());
            }
        }
        File story=new File(args[1]);
        Scan dialogue=Scanner.scan(story);
        for(Unit row:dialogue.units) if(row.origin.equals("RN:assets/dialogue.json")) {
            row.target="Kapıyı aç";
            row.approved=true;
        }
        File localized=new File(story.getParentFile(),"story-tr.apk");
        GameBuild.build(story,localized,dialogue,identity);
        boolean found=false;
        for(Unit row:Scanner.scan(localized).units)
            if(row.origin.equals("RN:assets/dialogue.json") && row.source.equals("Kapıyı aç")) found=true;
        if(!found) throw new AssertionError("Signed JSON round trip");
        System.out.println("GameTest OK");
    }
}
