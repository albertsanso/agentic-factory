public class HiddenTest {

    public static void main(String[] args) {
        var cache = new LruCache<String, Integer>(2);
        cache.put("a", 1);
        cache.put("b", 2);
        check(cache.get("a") == 1, "a is kept");
        cache.put("c", 3);
        check(cache.get("b") == null, "b was used least recently");
        check(cache.get("a") == 1 && cache.get("c") == 3, "a and c stay");
        cache.put("a", 10);
        cache.put("d", 4);
        check(cache.get("c") == null && cache.get("a") == 10 && cache.get("d") == 4, "a put uses an entry");
        check(cache.size() == 2, "never above the capacity");
    }

    private static void check(boolean holds, String what) {
        if (!holds) {
            throw new AssertionError(what);
        }
    }
}
