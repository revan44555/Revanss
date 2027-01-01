package tr.revanss;

public class TerminologyTest {
    public static void main(String[] args) {
        String source = Terminology.fold("Fairy dust: café! fire_gold starfish Fire bolt");
        check(Terminology.contains(source,"fairy DUST"));
        check(Terminology.contains(source,"cafe\u0301"));
        check(!Terminology.contains(source,"fire_gold star"));
        check(!Terminology.contains(source,"gold"));
        check(!Terminology.contains(source,"fish"));
        check(Terminology.contains(source,"fire"));
        check(!Terminology.contains(source,""));
        System.out.println("TerminologyTest OK");
    }
    private static void check(boolean success) {
        if (!success) throw new AssertionError();
    }
}
