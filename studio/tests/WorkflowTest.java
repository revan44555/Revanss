package tr.revanss;

import java.nio.file.*;
import java.util.zip.*;
import java.io.*;

public class WorkflowTest {
    public static void main(String[] args) throws Exception {
        Scan probe=new Scan();
        if(Language.guess(probe)!=0)throw new AssertionError();
        probe.units.add(new Unit("new_game","New game","res"));
        if(Language.guess(probe)!=1)throw new AssertionError();
        for(int i=0;i<8;i++){
            probe.units.add(new Unit("a"+i,"Play the game","RN:assets/chat.json"));
            probe.units.add(new Unit("b"+i,"مرحبا","RN:assets/chat.json"));
        }
        if(Language.guess(probe)!=0)throw new AssertionError("Mixed scripts");
        File dir=new File(args[0]);
        Scan s=Scanner.scan(new File(dir,"input.apk"));
        s.name="Deneme";
        s.language="en";
        for(Unit u:s.units){
            if(u.key.equals("score")){
                if(!u.source.equals("Score: %1$d"))throw new AssertionError(u.source);
                u.target="Puan: %1$d";
                u.approved=Quality.errors(u).isEmpty();
            }
        }
        Store.save(dir,s);
        Scan snapshot=Store.copy(s);
        s.units.clear();
        Store.save(dir,snapshot);
        Scan saved=Store.load(new File(dir,s.sha+".rvs"));
        if(!saved.name.equals("Deneme") || !saved.language.equals("en"))throw new AssertionError();
        File zip=new File(dir,"TR.zip");
        Export.bundle(saved,new FileOutputStream(zip));
        try(ZipFile z=new ZipFile(zip)){
            for(String path:new String[]{"memory.tmx","translations.xlf"}){
                if(path.endsWith(".tmx") && !new MemoryReader("de").parse(z.getInputStream(z.getEntry(path))).isEmpty())
                    throw new AssertionError("unexpected target");
                if(!"Puan: %1$d".equals(Export.read(z.getInputStream(z.getEntry(path))).get("Score: %1$d")))
                    throw new AssertionError(path);
            }
        }
        System.out.println("WorkflowTest OK");
    }
}
