import java.util.ArrayList;
import java.util.List;

/** Definition for a graph node (added by Mock Interviewer when the candidate's code doesn't define it). */
class Node {
    int val;
    List<Node> neighbors;
    Node() { this.neighbors = new ArrayList<>(); }
    Node(int val) { this.val = val; this.neighbors = new ArrayList<>(); }
    Node(int val, List<Node> neighbors) { this.val = val; this.neighbors = neighbors; }
}
