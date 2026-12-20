import java.util.ArrayList;
import java.util.HashMap;
import java.util.PriorityQueue;

class Student {
    private final HashMap<String, Integer> scores = new HashMap<>();
    private final PriorityQueue<Integer> pending = new PriorityQueue<>();

    Student(String name, int score) {
        scores.put(name, score);
    }

    int scoreOf(String name) {
        return scores.getOrDefault(name, 0);
    }

    int binarySearch(ArrayList<Integer> values, int target) {
        values.sort(Integer::compareTo);
        int left = 0, right = values.size() - 1;
        while (left <= right) {
            int mid = left + (right - left) / 2;
            if (values.get(mid) == target) return mid;
            if (values.get(mid) < target) left = mid + 1;
            else right = mid - 1;
        }
        return -1;
    }
}
