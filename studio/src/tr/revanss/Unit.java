package tr.revanss;
public final class Unit {
    public final String key, source, origin;
    public String target = "";
    public boolean approved;
    boolean hermes() { return origin.equals("Hermes:assets/index.android.bundle"); }
    boolean writable() { return origin.equals("res") || origin.startsWith("RN:") || hermes(); }
    public Unit(String key, String source, String origin) {
        this.key = key;
        this.source = source;
        this.origin = origin;
    }
}
