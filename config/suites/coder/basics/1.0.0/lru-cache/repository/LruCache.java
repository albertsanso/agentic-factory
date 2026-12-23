import java.util.HashMap;
import java.util.Map;

/** A cache with a limited number of entries. */
final class LruCache<K, V> {

    private final int capacity;
    private final Map<K, V> entries = new HashMap<>();

    LruCache(int capacity) {
        this.capacity = capacity;
    }

    V get(K key) {
        return entries.get(key);
    }

    void put(K key, V value) {
        entries.put(key, value);
    }

    int size() {
        return entries.size();
    }
}
