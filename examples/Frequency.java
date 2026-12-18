import java.util.HashMap;

class Frequency {
    int count(int[] numbers, int target) {
        HashMap<Integer, Integer> map = new HashMap<>();
        for (int x : numbers) {
            map.put(x, map.getOrDefault(x, 0) + 1);
        }
        return map.getOrDefault(target, 0);
    }
}
