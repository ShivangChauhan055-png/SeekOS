import java.util.HashMap;

class Frequency {
    int count(String word, HashMap<String, Integer> map) {
        return map.getOrDefault(word, 0);
    }
}
