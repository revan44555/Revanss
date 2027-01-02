package tr.revanss;
public final class LocalFlowTest {
    public static void main(String[] args) {
        Scan s=new Scan();
        s.units.add(new Unit("play","Play","res"));
        s.units.add(new Unit("a","Hi %s","RN:assets/story.json"));
        s.units.add(new Unit("b","Chapter 5","Hermes:assets/index.android.bundle"));
        s.units.add(new Unit("c","Open the door","Hermes:assets/index.android.bundle"));
        s.units.add(new Unit("d","Load data","classes.dex"));
        s.units.add(new Unit("e","https://test.com","Hermes:assets/index.android.bundle"));
        s.units.get(3).target="Kapıyı aç";
        assert LocalFlow.fill(s,u->"Oyna")==5;
        assert s.units.get(3).target.equals("Kapıyı aç");
        assert LocalFlow.approveClean(s)==2;
        assert s.units.get(0).approved && s.units.get(3).approved;
        assert LocalFlow.approveClean(s)==0;
        assert LocalFlow.fill(s,u->"Tekrar")==0;
        System.out.println("LocalFlow OK");
    }
}
