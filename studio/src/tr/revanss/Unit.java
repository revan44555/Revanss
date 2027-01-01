package tr.revanss;
public final class Unit {
    public final String key, source, origin;
    public String target = "";
    public boolean approved;
    public Unit(String key, String source, String origin) {
        this.key = key;
        this.source = source;
        this.origin = origin;
    }
}
