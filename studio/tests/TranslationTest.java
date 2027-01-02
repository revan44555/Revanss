package tr.revanss;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class TranslationTest {
    static Unit row(String path,String text) {return new Unit(path,text,"RN:assets/dialogue.json");}
    static List<String> flags(String source,String target) {
        Unit u=row("",source);
        u.target=target;
        return Quality.warnings(u);
    }
    public static void main(String[] args) throws Exception {
        Unit last=row("/family/1/text","Did you see him?");
        Unit option=row("/family/1/options/0/text","Yes.");
        Unit line=row("/family/2/text","  Where is {name}? ");
        Unit other=row("/stranger/3/text","Do not share");
        last.target="Onu gördün mü?";
        List<Unit> all=Arrays.asList(last,option,line,other);
        Translation task=new Translation(line,all,"en","",true);
        assert task.fields.get("previousInFile").equals(last.source);
        assert !task.fields.containsValue(other.source) && !task.fields.containsValue(last.target);
        assert !task.fields.containsValue(option.source);
        assert new Translation(option,all,"en","",true).fields.get("prompt").equals(last.source);
        assert !new Translation(line,all,"en","",false).fields.containsValue(last.source);
        last.approved=true;
        assert new Translation(line,all,"en","",true).fields.containsValue(last.target);
        Unit h=new Unit("hbc:5","Search the locker","Hermes:bundle");
        Unit h2=new Unit("hbc:200","Open the locker","Hermes:bundle");
        Unit h3=new Unit("hbc:6","Unrelated text","Hermes:bundle");
        h2.approved=true;
        h2.target="Dolabı aç";
        Translation hb=new Translation(h,Arrays.asList(h,h3,h2),"en","",true);
        assert hb.fields.containsValue(h2.target) && !hb.fields.containsValue(h3.source);
        AtomicInteger calls=new AtomicInteger();
        String result=task.run((system,input)->{
            if(calls.incrementAndGet()==1) return "Nerede?";
            assert input.containsKey("checks") && input.containsKey("draft");
            return "{name} nerede?";
        },true);
        assert calls.get()==2 && result.equals("  {name} nerede? ");
        assert task.run((s,i)->"Nerede?",true)==null;
        assert task.run((s,i)->"Nerede?",false)==null;
        assert task.run((s,i)->i.containsKey("draft")?"Nerede?":"{name} nerede?",true).equals(result);
        assert task.run((s,i)->i.containsKey("draft")?"{name} nerede":"{name} nerede?",true).equals(result);
        assert !flags("I have decided Alex.","Alex'e karar verdim.").isEmpty();
        assert flags("I have decided Alex.","Kararımı verdim, Alex.").isEmpty();
        assert flags("Go to Maxwell.","Maxwell’e git.").isEmpty();
        assert !flags("Her ex-colleague","Eski ex-colleague").isEmpty();
        assert !flags("Room 42","Oda 24").isEmpty();
        assert !flags("Wait","Dur dur dur").isEmpty();
        assert !flags("Where are you?","Sen neredesin, siz").isEmpty();
        assert !flags("Are you there?","Orada mısın").isEmpty();
        assert !flags("Go\nnow","Şimdi git").isEmpty();
        assert flags("Where are you?","Neredesin?").isEmpty();
        calls.set(0);
        Translation.Provider clean=(s,i)->{
            assert calls.incrementAndGet()==1;
            return "{name} nerede?";
        };
        assert task.run(clean,true).equals(result) && calls.get()==1;
        calls.set(0);
        Translation.Provider suspicious=(s,i)->{
            calls.incrementAndGet();
            if(!i.containsKey("draft")) return "{name} nerede";
            assert i.get("checks").toString().contains("Soru");
            return "{name} nerede?";
        };
        assert task.run(suspicious,true).equals(result) && calls.get()==2;
        calls.set(0);
        assert task.run(suspicious,false).equals("  {name} nerede ") && calls.get()==1;
        assert task.run((s,i)->i.containsKey("draft")?"{name} kim":"{name} nerede",true)
            .equals("  {name} nerede ");
        assert task.run((s,i)->i.containsKey("draft")?"Nerede?":"{name} nerede",true)
            .equals("  {name} nerede ");
        Translation url=new Translation(row("/text","Open clues.example.net."),all,"en","",false);
        assert url.run((s,i)->"ipuçları.net adresini aç.",false)==null;
        assert url.run((s,i)->i.containsKey("draft")?"clues.example.net’i aç.":"ipuçları.net adresini aç.",true)
            .equals("clues.example.net’i aç.");
        assert !flags("Hi there","Merhaba有效").isEmpty();
        assert flags("Good evening","İyi akşamlar").isEmpty();
        assert url.run((s,i)->"clues.example.net adresine git.",false)!=null;
        System.out.println("TranslationTest OK");
    }
}
