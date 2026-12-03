import java.io.ByteArrayOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Mock Interviewer's test harness (not the candidate's code). Reads spec.json (the class and method signatures) and
 * tests.json (one JSON input per test), calls the candidate's class through reflection and prints one result line
 * per test: {@code @@RESULT@@{"i":0,"ok":true,"value":...,"ms":1.2,"stdout":"..."}}. Node classes (TreeNode,
 * ListNode, Node) are used by name and field, so the candidate may define their own.
 */
public class HarnessMain {

    static final PrintStream OUT = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
    static final int MAX_CAPTURE = 16_000;
    static final int MAX_NODES = 100_000;

    public static void main(String[] args) throws Exception {
        Thread thread = new Thread(null, () -> {
            try {
                runAll();
            } catch (Throwable e) {
                OUT.println("@@FATAL@@" + Json.write(e.toString()));
            }
        }, "main", 1L << 29);
        thread.start();
        thread.join();
        OUT.flush();
        System.exit(0);
    }

    @SuppressWarnings("unchecked")
    static void runAll() throws Exception {
        Map<String, Object> spec = (Map<String, Object>) new Json(read("spec.json")).value();
        List<Object> tests = (List<Object>) new Json(read("tests.json")).value();
        String className = (String) spec.get("className");
        Class<?> cls;
        try {
            cls = Class.forName(className);
        } catch (ClassNotFoundException e) {
            OUT.println("@@FATAL@@" + Json.write("Class " + className + " was not found. Keep the class name " + className + "."));
            return;
        }
        boolean design = Boolean.TRUE.equals(spec.get("design"));
        boolean roundTrip = Boolean.TRUE.equals(spec.get("roundTrip"));
        boolean newNodes = Boolean.TRUE.equals(spec.get("newNodes"));
        List<Map<String, Object>> methods = (List<Map<String, Object>>) spec.get("methods");
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        PrintStream capture = new PrintStream(new Limited(captured), true, StandardCharsets.UTF_8);
        System.setOut(capture);
        System.setErr(capture);
        for (int i = 0; i < tests.size(); i++) {
            captured.reset();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("i", i);
            long start = System.nanoTime();
            try {
                List<Object> input = (List<Object>) tests.get(i);
                Object value = design ? runDesign(cls, className, methods, input)
                        : roundTrip ? runRoundTrip(cls, className, methods, input)
                        : runFunction(cls, className, methods, input, newNodes);
                result.put("ms", (System.nanoTime() - start) / 1e6);
                result.put("ok", true);
                result.put("value", value);
            } catch (InvocationTargetException e) {
                result.put("ok", false);
                result.put("error", describe(e.getCause()));
            } catch (HarnessFailure e) {
                result.put("ok", false);
                result.put("error", e.getMessage());
            } catch (Throwable e) {
                result.put("ok", false);
                result.put("error", describe(e));
            }
            capture.flush();
            result.put("stdout", captured.toString(StandardCharsets.UTF_8));
            OUT.println("@@RESULT@@" + Json.write(result));
        }
    }

    static Object runFunction(Class<?> cls, String className, List<Map<String, Object>> methods, List<Object> input,
            boolean newNodes) throws Exception {
        Map<String, Object> spec = methods.stream().filter(m -> !className.equals(m.get("name"))).findFirst()
                .orElseThrow(() -> new IllegalStateException("No method to call."));
        Method method = method(cls, spec);
        Object target = Modifier.isStatic(method.getModifiers()) ? null : instance(cls);
        Object[] args = args(spec, input);
        List<String> params = params(spec);
        IdentityHashMap<Object, Boolean> inputNodes = new IdentityHashMap<>();
        if (newNodes) {
            for (int i = 0; i < args.length; i++) {
                collectNodes(args[i], params.get(i), inputNodes);
            }
        }
        Object returned = method.invoke(target, args);
        String returnType = (String) spec.get("returnType");
        if (newNodes) {
            IdentityHashMap<Object, Boolean> result = new IdentityHashMap<>();
            collectNodes(returned, returnType, result);
            if (result.keySet().stream().anyMatch(inputNodes::containsKey)) {
                throw new HarnessFailure("The result reuses nodes of the input. Build new nodes (a deep copy).");
            }
        }
        if ("VOID".equals(returnType)) {
            return params.isEmpty() ? null : out(args[0], params.get(0));
        }
        return out(returned, returnType);
    }

    /**
     * ROUND_TRIP: the first method gets the test's arguments, the second (on a new instance) gets what the first
     * returned, and the second's result is compared, so any encoding passes as long as it decodes back.
     */
    static Object runRoundTrip(Class<?> cls, String className, List<Map<String, Object>> methods, List<Object> input)
            throws Exception {
        List<Map<String, Object>> steps = methods.stream().filter(m -> !className.equals(m.get("name"))).toList();
        if (steps.size() != 2) {
            throw new IllegalStateException("A round trip needs exactly two methods.");
        }
        Method first = method(cls, steps.get(0));
        Object encoded = first.invoke(Modifier.isStatic(first.getModifiers()) ? null : instance(cls), args(steps.get(0), input));
        Method second = method(cls, steps.get(1));
        Object decoded = second.invoke(Modifier.isStatic(second.getModifiers()) ? null : instance(cls), encoded);
        return out(decoded, (String) steps.get(1).get("returnType"));
    }

    /** Every node object reachable from a node-typed value, by identity. */
    @SuppressWarnings("unchecked")
    static void collectNodes(Object v, String type, IdentityHashMap<Object, Boolean> into) throws Exception {
        if (v == null) {
            return;
        }
        switch (type) {
            case "TREE_NODE", "LIST_NODE", "GRAPH_NODE" -> {
                Deque<Object> todo = new ArrayDeque<>();
                todo.push(v);
                while (!todo.isEmpty() && into.size() < MAX_NODES) {
                    Object n = todo.pop();
                    if (n == null || into.put(n, true) != null) {
                        continue;
                    }
                    switch (type) {
                        case "TREE_NODE" -> {
                            todo.push(get(n, "left"));
                            todo.push(get(n, "right"));
                        }
                        case "LIST_NODE" -> todo.push(get(n, "next"));
                        default -> {
                            Collection<Object> neighbours = (Collection<Object>) get(n, "neighbors");
                            if (neighbours != null) {
                                neighbours.forEach(todo::push);
                            }
                        }
                    }
                }
            }
            case "TREE_NODE_LIST" -> {
                for (Object x : (Collection<?>) v) {
                    collectNodes(x, "TREE_NODE", into);
                }
            }
            case "LIST_NODE_ARRAY" -> {
                for (int i = 0; i < Array.getLength(v); i++) {
                    collectNodes(Array.get(v, i), "LIST_NODE", into);
                }
            }
            default -> {
            }
        }
    }

    @SuppressWarnings("unchecked")
    static Object runDesign(Class<?> cls, String className, List<Map<String, Object>> methods, List<Object> calls)
            throws Exception {
        List<Object> results = new ArrayList<>();
        Object target = null;
        for (Object c : calls) {
            List<Object> call = (List<Object>) c;
            String name = (String) call.get(0);
            List<Object> input = call.size() > 1 && call.get(1) instanceof List ? (List<Object>) call.get(1) : List.of();
            Map<String, Object> spec = methods.stream().filter(m -> name.equals(m.get("name"))).findFirst()
                    .orElseThrow(() -> new IllegalStateException("The tests call " + name + ", which isn't in the signature."));
            Object[] args = args(spec, input);
            if (name.equals(className)) {
                Constructor<?> ctor = constructor(cls, args.length);
                target = ctor.newInstance(args);
                results.add(null);
            } else {
                if (target == null) {
                    target = instance(cls);
                }
                Object returned = method(cls, spec).invoke(target, args);
                String returnType = (String) spec.get("returnType");
                results.add("VOID".equals(returnType) ? null : out(returned, returnType));
            }
        }
        return results;
    }

    @SuppressWarnings("unchecked")
    static List<String> params(Map<String, Object> spec) {
        return (List<String>) spec.get("params");
    }

    static Object[] args(Map<String, Object> spec, List<Object> input) throws Exception {
        List<String> params = params(spec);
        if (input.size() != params.size()) {
            throw new IllegalArgumentException("The test gives " + input.size() + " argument(s) but " + spec.get("name")
                    + " takes " + params.size() + ".");
        }
        Object[] args = new Object[params.size()];
        Object firstTree = null;
        for (int i = 0; i < args.length; i++) {
            String type = params.get(i);
            Object value = input.get(i);
            if ("TREE_NODE".equals(type) && value instanceof Number n && firstTree != null) {
                args[i] = findTreeNode(firstTree, n.longValue());
            } else {
                args[i] = in(value, type);
                if ("TREE_NODE".equals(type) && firstTree == null) {
                    firstTree = args[i];
                }
            }
        }
        return args;
    }

    static Method method(Class<?> cls, Map<String, Object> spec) {
        String name = (String) spec.get("name");
        int count = params(spec).size();
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == count) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        throw new IllegalStateException("Method " + name + " with " + count + " parameter(s) was not found in "
                + cls.getSimpleName() + ". Keep the method signature.");
    }

    static Constructor<?> constructor(Class<?> cls, int count) {
        for (Constructor<?> c : cls.getDeclaredConstructors()) {
            if (c.getParameterCount() == count) {
                c.setAccessible(true);
                return c;
            }
        }
        throw new IllegalStateException("A constructor of " + cls.getSimpleName() + " with " + count
                + " parameter(s) was not found.");
    }

    static Object instance(Class<?> cls) throws Exception {
        return constructor(cls, 0).newInstance();
    }

    /* ---- JSON input -> Java values, by ValueType ---- */

    @SuppressWarnings("unchecked")
    static Object in(Object v, String type) throws Exception {
        if (v == null) {
            return switch (type) {
                case "INT", "LONG", "DOUBLE", "BOOLEAN", "CHAR" -> throw new IllegalArgumentException("null for " + type);
                default -> null;
            };
        }
        return switch (type) {
            case "INT" -> ((Number) v).intValue();
            case "LONG" -> ((Number) v).longValue();
            case "DOUBLE" -> ((Number) v).doubleValue();
            case "BOOLEAN" -> (Boolean) v;
            case "CHAR" -> ch(v);
            case "STRING" -> (String) v;
            case "INT_ARRAY" -> list(v).stream().mapToInt(x -> ((Number) x).intValue()).toArray();
            case "LONG_ARRAY" -> list(v).stream().mapToLong(x -> ((Number) x).longValue()).toArray();
            case "DOUBLE_ARRAY" -> list(v).stream().mapToDouble(x -> ((Number) x).doubleValue()).toArray();
            case "BOOLEAN_ARRAY" -> {
                List<Object> l = list(v);
                boolean[] a = new boolean[l.size()];
                for (int i = 0; i < a.length; i++) {
                    a[i] = (Boolean) l.get(i);
                }
                yield a;
            }
            case "CHAR_ARRAY" -> {
                List<Object> l = list(v);
                char[] a = new char[l.size()];
                for (int i = 0; i < a.length; i++) {
                    a[i] = ch(l.get(i));
                }
                yield a;
            }
            case "STRING_ARRAY" -> list(v).toArray(new String[0]);
            case "INT_MATRIX" -> {
                List<Object> l = list(v);
                int[][] a = new int[l.size()][];
                for (int i = 0; i < a.length; i++) {
                    a[i] = (int[]) in(l.get(i), "INT_ARRAY");
                }
                yield a;
            }
            case "CHAR_MATRIX" -> {
                List<Object> l = list(v);
                char[][] a = new char[l.size()][];
                for (int i = 0; i < a.length; i++) {
                    a[i] = (char[]) in(l.get(i), "CHAR_ARRAY");
                }
                yield a;
            }
            case "STRING_MATRIX" -> {
                List<Object> l = list(v);
                String[][] a = new String[l.size()][];
                for (int i = 0; i < a.length; i++) {
                    a[i] = (String[]) in(l.get(i), "STRING_ARRAY");
                }
                yield a;
            }
            case "INT_LIST" -> {
                List<Integer> out = new ArrayList<>();
                list(v).forEach(x -> out.add(((Number) x).intValue()));
                yield out;
            }
            case "STRING_LIST" -> new ArrayList<>((List<String>) (List<?>) list(v));
            case "INT_LIST_LIST" -> {
                List<List<Integer>> out = new ArrayList<>();
                for (Object x : list(v)) {
                    out.add((List<Integer>) in(x, "INT_LIST"));
                }
                yield out;
            }
            case "STRING_LIST_LIST" -> {
                List<List<String>> out = new ArrayList<>();
                for (Object x : list(v)) {
                    out.add(new ArrayList<>((List<String>) (List<?>) list(x)));
                }
                yield out;
            }
            case "TREE_NODE" -> tree(list(v));
            case "LIST_NODE" -> v instanceof Map<?, ?> m
                    ? linked(list(m.get("values")), m.get("cycleTo") instanceof Number n ? n.intValue() : -1)
                    : linked(list(v), -1);
            case "GRAPH_NODE" -> graph(list(v));
            case "TREE_NODE_LIST" -> {
                List<Object> out = new ArrayList<>();
                for (Object x : list(v)) {
                    out.add(x == null ? null : tree(list(x)));
                }
                yield out;
            }
            case "LIST_NODE_ARRAY" -> {
                List<Object> l = list(v);
                Object a = Array.newInstance(Class.forName("ListNode"), l.size());
                for (int i = 0; i < l.size(); i++) {
                    Array.set(a, i, l.get(i) == null ? null : linked(list(l.get(i)), -1));
                }
                yield a;
            }
            default -> throw new IllegalArgumentException("Unknown type " + type);
        };
    }

    @SuppressWarnings("unchecked")
    static List<Object> list(Object v) {
        if (!(v instanceof List)) {
            throw new IllegalArgumentException("Expected a JSON array but got " + Json.write(v));
        }
        return (List<Object>) v;
    }

    static char ch(Object v) {
        String s = String.valueOf(v);
        return s.isEmpty() ? '\0' : s.charAt(0);
    }

    static Object node(String className, Object val) throws Exception {
        Class<?> cls = Class.forName(className);
        int value = ((Number) val).intValue();
        for (Constructor<?> c : cls.getDeclaredConstructors()) {
            if (c.getParameterCount() == 1 && c.getParameterTypes()[0] == int.class) {
                c.setAccessible(true);
                return c.newInstance(value);
            }
        }
        Object n = constructor(cls, 0).newInstance();
        set(n, "val", value);
        return n;
    }

    static Field field(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException e) {
                // keep looking up the hierarchy
            }
        }
        throw new IllegalStateException(cls.getSimpleName() + " has no field " + name + ".");
    }

    static void set(Object target, String name, Object value) throws Exception {
        field(target.getClass(), name).set(target, value);
    }

    static Object get(Object target, String name) throws Exception {
        return field(target.getClass(), name).get(target);
    }

    static Object tree(List<Object> values) throws Exception {
        if (values.isEmpty() || values.get(0) == null) {
            return null;
        }
        Object root = node("TreeNode", values.get(0));
        Deque<Object> queue = new ArrayDeque<>();
        queue.add(root);
        int i = 1;
        while (!queue.isEmpty() && i < values.size()) {
            Object parent = queue.poll();
            for (String side : new String[] {"left", "right"}) {
                if (i >= values.size()) {
                    break;
                }
                Object v = values.get(i++);
                if (v != null) {
                    Object child = node("TreeNode", v);
                    set(parent, side, child);
                    queue.add(child);
                }
            }
        }
        return root;
    }

    static Object findTreeNode(Object root, long value) throws Exception {
        Deque<Object> stack = new ArrayDeque<>();
        stack.push(root);
        while (!stack.isEmpty()) {
            Object n = stack.pop();
            if (((Number) get(n, "val")).longValue() == value) {
                return n;
            }
            for (String side : new String[] {"right", "left"}) {
                Object child = get(n, side);
                if (child != null) {
                    stack.push(child);
                }
            }
        }
        throw new IllegalArgumentException("No node with value " + value + " in the tree.");
    }

    static Object linked(List<Object> values, int cycleTo) throws Exception {
        Object head = null;
        Object tail = null;
        List<Object> nodes = new ArrayList<>();
        for (Object v : values) {
            Object n = node("ListNode", v);
            nodes.add(n);
            if (head == null) {
                head = n;
            } else {
                set(tail, "next", n);
            }
            tail = n;
        }
        if (cycleTo >= 0 && cycleTo < nodes.size()) {
            set(tail, "next", nodes.get(cycleTo));
        }
        return head;
    }

    /** LeetCode's graph format: adjacency lists, node i + 1 at index i. */
    @SuppressWarnings("unchecked")
    static Object graph(List<Object> adjacency) throws Exception {
        if (adjacency.isEmpty()) {
            return null;
        }
        List<Object> nodes = new ArrayList<>();
        for (int i = 0; i < adjacency.size(); i++) {
            nodes.add(node("Node", i + 1));
        }
        for (int i = 0; i < adjacency.size(); i++) {
            List<Object> neighbours = (List<Object>) get(nodes.get(i), "neighbors");
            if (neighbours == null) {
                neighbours = new ArrayList<>();
                set(nodes.get(i), "neighbors", neighbours);
            }
            for (Object n : list(adjacency.get(i))) {
                neighbours.add(nodes.get(((Number) n).intValue() - 1));
            }
        }
        return nodes.get(0);
    }

    /* ---- Java values -> JSON output ---- */

    static Object out(Object v, String type) throws Exception {
        if (v == null) {
            return null;
        }
        return switch (type) {
            case "TREE_NODE" -> treeOut(v);
            case "LIST_NODE" -> listOut(v);
            case "GRAPH_NODE" -> graphOut(v);
            case "TREE_NODE_LIST" -> {
                List<Object> out = new ArrayList<>();
                for (Object x : (Collection<?>) v) {
                    out.add(x == null ? null : treeOut(x));
                }
                yield out;
            }
            case "LIST_NODE_ARRAY" -> {
                List<Object> out = new ArrayList<>();
                for (int i = 0; i < Array.getLength(v); i++) {
                    Object x = Array.get(v, i);
                    out.add(x == null ? null : listOut(x));
                }
                yield out;
            }
            default -> plain(v);
        };
    }

    static Object plain(Object v) {
        if (v == null || v instanceof String || v instanceof Boolean || v instanceof Number) {
            return v;
        }
        if (v instanceof Character c) {
            return String.valueOf(c);
        }
        if (v.getClass().isArray()) {
            List<Object> out = new ArrayList<>();
            for (int i = 0; i < Array.getLength(v); i++) {
                out.add(plain(Array.get(v, i)));
            }
            return out;
        }
        if (v instanceof Collection<?> c) {
            List<Object> out = new ArrayList<>();
            c.forEach(x -> out.add(plain(x)));
            return out;
        }
        if (v instanceof Map<?, ?> m) {
            Map<String, Object> out = new TreeMap<>();
            m.forEach((k, x) -> out.put(String.valueOf(k), plain(x)));
            return out;
        }
        return String.valueOf(v);
    }

    static List<Object> treeOut(Object root) throws Exception {
        List<Object> out = new ArrayList<>();
        IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
        List<Object> level = new ArrayList<>();
        level.add(root);
        while (!level.isEmpty() && out.size() < MAX_NODES) {
            List<Object> next = new ArrayList<>();
            for (Object n : level) {
                if (n == null || seen.put(n, true) != null) {
                    out.add(null);
                    continue;
                }
                out.add(get(n, "val"));
                next.add(get(n, "left"));
                next.add(get(n, "right"));
            }
            level = next.stream().anyMatch(x -> x != null) ? next : List.of();
        }
        while (!out.isEmpty() && out.get(out.size() - 1) == null) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    static List<Object> listOut(Object head) throws Exception {
        List<Object> out = new ArrayList<>();
        IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
        for (Object n = head; n != null && out.size() < MAX_NODES; n = get(n, "next")) {
            if (seen.put(n, true) != null) {
                out.add("(cycle)");
                break;
            }
            out.add(get(n, "val"));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static List<Object> graphOut(Object start) throws Exception {
        Map<Integer, List<Object>> adjacency = new TreeMap<>();
        IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
        Deque<Object> queue = new ArrayDeque<>();
        queue.add(start);
        seen.put(start, true);
        while (!queue.isEmpty() && seen.size() < MAX_NODES) {
            Object n = queue.poll();
            List<Object> neighbours = new ArrayList<>();
            Collection<Object> list = (Collection<Object>) get(n, "neighbors");
            for (Object m : list == null ? List.of() : list) {
                neighbours.add(get(m, "val"));
                if (seen.put(m, true) == null) {
                    queue.add(m);
                }
            }
            adjacency.put(((Number) get(n, "val")).intValue(), neighbours);
        }
        return new ArrayList<>(adjacency.values());
    }

    static String describe(Throwable e) {
        StringBuilder sb = new StringBuilder(e.toString());
        int frames = 0;
        for (StackTraceElement f : e.getStackTrace()) {
            String cls = f.getClassName();
            if (cls.startsWith("java.") || cls.startsWith("jdk.") || cls.startsWith("sun.") || cls.startsWith("HarnessMain")) {
                continue;
            }
            sb.append("\n    at ").append(f);
            if (++frames == 6) {
                break;
            }
        }
        return sb.toString();
    }

    static String read(String name) throws Exception {
        return Files.readString(Path.of(name), StandardCharsets.UTF_8);
    }

    /** A rule of the test the code broke, reported as the test's error without a stack trace. */
    static final class HarnessFailure extends RuntimeException {
        HarnessFailure(String message) {
            super(message);
        }
    }

    /** Keeps at most MAX_CAPTURE bytes of what a test prints. */
    static final class Limited extends OutputStream {
        private final ByteArrayOutputStream target;

        Limited(ByteArrayOutputStream target) {
            this.target = target;
        }

        @Override
        public void write(int b) {
            if (target.size() < MAX_CAPTURE) {
                target.write(b);
            }
        }

        @Override
        public void write(byte[] b, int off, int len) {
            int room = MAX_CAPTURE - target.size();
            if (room > 0) {
                target.write(b, off, Math.min(room, len));
            }
        }
    }

    /** A minimal JSON reader and writer (the run has no libraries). */
    static final class Json {
        private final String s;
        private int i;

        Json(String s) {
            this.s = s;
        }

        Object value() {
            skip();
            char c = s.charAt(i);
            switch (c) {
                case '{': {
                    i++;
                    Map<String, Object> m = new LinkedHashMap<>();
                    skip();
                    if (s.charAt(i) == '}') {
                        i++;
                        return m;
                    }
                    while (true) {
                        skip();
                        String key = string();
                        skip();
                        i++; // :
                        m.put(key, value());
                        skip();
                        if (s.charAt(i++) == '}') {
                            return m;
                        }
                    }
                }
                case '[': {
                    i++;
                    List<Object> l = new ArrayList<>();
                    skip();
                    if (s.charAt(i) == ']') {
                        i++;
                        return l;
                    }
                    while (true) {
                        l.add(value());
                        skip();
                        if (s.charAt(i++) == ']') {
                            return l;
                        }
                    }
                }
                case '"':
                    return string();
                case 't':
                    i += 4;
                    return Boolean.TRUE;
                case 'f':
                    i += 5;
                    return Boolean.FALSE;
                case 'n':
                    i += 4;
                    return null;
                default:
                    return number();
            }
        }

        private void skip() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        private String string() {
            StringBuilder sb = new StringBuilder();
            i++; // opening quote
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n' -> sb.append('\n');
                        case 't' -> sb.append('\t');
                        case 'r' -> sb.append('\r');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'u' -> {
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                        }
                        default -> sb.append(e);
                    }
                } else {
                    sb.append(c);
                }
            }
        }

        private Object number() {
            int start = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
            String n = s.substring(start, i);
            if (n.contains(".") || n.contains("e") || n.contains("E")) {
                return Double.parseDouble(n);
            }
            try {
                return Long.parseLong(n);
            } catch (NumberFormatException e) {
                return Double.parseDouble(n);
            }
        }

        static String write(Object v) {
            StringBuilder sb = new StringBuilder();
            write(sb, v);
            return sb.toString();
        }

        private static void write(StringBuilder sb, Object v) {
            if (v == null) {
                sb.append("null");
            } else if (v instanceof String str) {
                quote(sb, str);
            } else if (v instanceof Double d && (d.isNaN() || d.isInfinite())) {
                quote(sb, d.toString());
            } else if (v instanceof Float f && (f.isNaN() || f.isInfinite())) {
                quote(sb, f.toString());
            } else if (v instanceof Number || v instanceof Boolean) {
                sb.append(v);
            } else if (v instanceof Map<?, ?> m) {
                sb.append('{');
                boolean first = true;
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    if (!first) {
                        sb.append(',');
                    }
                    first = false;
                    quote(sb, String.valueOf(e.getKey()));
                    sb.append(':');
                    write(sb, e.getValue());
                }
                sb.append('}');
            } else if (v instanceof Collection<?> c) {
                sb.append('[');
                boolean first = true;
                for (Object x : c) {
                    if (!first) {
                        sb.append(',');
                    }
                    first = false;
                    write(sb, x);
                }
                sb.append(']');
            } else {
                quote(sb, String.valueOf(v));
            }
        }

        private static void quote(StringBuilder sb, String str) {
            sb.append('"');
            for (int k = 0; k < str.length(); k++) {
                char c = str.charAt(k);
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    default -> {
                        if (c < 0x20) {
                            sb.append(String.format("\\u%04x", (int) c));
                        } else {
                            sb.append(c);
                        }
                    }
                }
            }
            sb.append('"');
        }
    }
}
