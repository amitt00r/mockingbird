"""Mock Interviewer's test harness (not the candidate's code).

Reads spec.json (the class and method signatures) and tests.json (one JSON input per test), runs solution.py and
prints one result line per test: @@RESULT@@{"i":0,"ok":true,"value":...,"ms":1.2,"stdout":"..."}. Node classes
(TreeNode, ListNode, Node) are predefined; the candidate's own definitions replace them.
"""
import bisect
import collections
import functools
import heapq
import io
import itertools
import json
import math
import os
import re
import string
import sys
import threading
import time
import traceback
import typing

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = sys.stdout
MAX_CAPTURE = 16000
MAX_NODES = 100000


class TreeNode:
    def __init__(self, val=0, left=None, right=None):
        self.val = val
        self.left = left
        self.right = right


class ListNode:
    def __init__(self, val=0, next=None):
        self.val = val
        self.next = next


class Node:
    def __init__(self, val=0, neighbors=None):
        self.val = val
        self.neighbors = neighbors if neighbors is not None else []


class Capture(io.StringIO):
    def write(self, s):
        room = MAX_CAPTURE - self.tell()
        if room > 0:
            super().write(s[:room])
        return len(s)


def read(name):
    with open(os.path.join(HERE, name), encoding="utf-8") as f:
        return f.read()


def emit(prefix, value):
    OUT.write(prefix + (value if isinstance(value, str) else json.dumps(value)) + "\n")
    OUT.flush()


def build_tree(ns, values):
    if not values or values[0] is None:
        return None
    cls = ns["TreeNode"]
    root = cls(values[0])
    queue = collections.deque([root])
    i = 1
    while queue and i < len(values):
        parent = queue.popleft()
        for side in ("left", "right"):
            if i >= len(values):
                break
            v = values[i]
            i += 1
            if v is not None:
                child = cls(v)
                setattr(parent, side, child)
                queue.append(child)
    return root


def find_node(root, value):
    stack = [root]
    while stack:
        n = stack.pop()
        if n.val == value:
            return n
        stack.extend(c for c in (n.right, n.left) if c is not None)
    raise ValueError("No node with value %r in the tree." % value)


def build_list(ns, values, cycle_to=-1):
    cls = ns["ListNode"]
    nodes = [cls(v) for v in values]
    for a, b in zip(nodes, nodes[1:]):
        a.next = b
    if nodes and 0 <= cycle_to < len(nodes):
        nodes[-1].next = nodes[cycle_to]
    return nodes[0] if nodes else None


def build_graph(ns, adjacency):
    if not adjacency:
        return None
    cls = ns["Node"]
    nodes = [cls(i + 1) for i in range(len(adjacency))]
    for node, neighbours in zip(nodes, adjacency):
        if getattr(node, "neighbors", None) is None:
            node.neighbors = []
        node.neighbors.extend(nodes[n - 1] for n in neighbours)
    return nodes[0]


def convert_in(ns, value, kind):
    if value is None:
        return None
    if kind == "CHAR":
        return str(value)[:1]
    if kind in ("DOUBLE",):
        return float(value)
    if kind == "DOUBLE_ARRAY":
        return [float(v) for v in value]
    if kind == "CHAR_ARRAY":
        return [str(v)[:1] for v in value]
    if kind == "CHAR_MATRIX":
        return [[str(v)[:1] for v in row] for row in value]
    if kind == "TREE_NODE":
        return build_tree(ns, value)
    if kind == "LIST_NODE":
        if isinstance(value, dict):
            return build_list(ns, value.get("values") or [], value.get("cycleTo", -1))
        return build_list(ns, value)
    if kind == "GRAPH_NODE":
        return build_graph(ns, value)
    if kind == "TREE_NODE_LIST":
        return [None if v is None else build_tree(ns, v) for v in value]
    if kind == "LIST_NODE_ARRAY":
        return [None if v is None else build_list(ns, v) for v in value]
    return value


def tree_out(root):
    out, level, seen = [], [root], set()
    while level and len(out) < MAX_NODES:
        nxt = []
        for n in level:
            if n is None or id(n) in seen:
                out.append(None)
                continue
            seen.add(id(n))
            out.append(plain(n.val))
            nxt.extend((n.left, n.right))
        level = nxt if any(x is not None for x in nxt) else []
    while out and out[-1] is None:
        out.pop()
    return out


def list_out(head):
    out, seen, n = [], set(), head
    while n is not None and len(out) < MAX_NODES:
        if id(n) in seen:
            out.append("(cycle)")
            break
        seen.add(id(n))
        out.append(plain(n.val))
        n = n.next
    return out


def graph_out(start):
    adjacency, seen, queue = {}, {id(start)}, collections.deque([start])
    while queue:
        n = queue.popleft()
        neighbours = []
        for m in getattr(n, "neighbors", None) or []:
            neighbours.append(m.val)
            if id(m) not in seen:
                seen.add(id(m))
                queue.append(m)
        adjacency[n.val] = neighbours
    return [adjacency[k] for k in sorted(adjacency)]


def plain(v):
    if v is None or isinstance(v, (bool, int, str)):
        return v
    if isinstance(v, float):
        return v if math.isfinite(v) else str(v)
    if isinstance(v, (list, tuple, set, frozenset, collections.deque)):
        items = sorted(v, key=repr) if isinstance(v, (set, frozenset)) else v
        return [plain(x) for x in items]
    if isinstance(v, dict):
        return {str(k): plain(x) for k, x in v.items()}
    return str(v)


def convert_out(value, kind):
    if value is None:
        return None
    if kind == "TREE_NODE":
        return tree_out(value)
    if kind == "LIST_NODE":
        return list_out(value)
    if kind == "GRAPH_NODE":
        return graph_out(value)
    if kind == "TREE_NODE_LIST":
        return [None if v is None else tree_out(v) for v in value]
    if kind == "LIST_NODE_ARRAY":
        return [None if v is None else list_out(v) for v in value]
    return plain(value)


def args_for(ns, spec, values):
    params = spec["params"]
    if len(values) != len(params):
        raise ValueError("The test gives %d argument(s) but %s takes %d." % (len(values), spec["name"], len(params)))
    args, first_tree = [], None
    for value, kind in zip(values, params):
        if kind == "TREE_NODE" and isinstance(value, (int, float)) and not isinstance(value, bool) \
                and first_tree is not None:
            args.append(find_node(first_tree, value))
            continue
        arg = convert_in(ns, value, kind)
        if kind == "TREE_NODE" and first_tree is None:
            first_tree = arg
        args.append(arg)
    return args


def describe(error):
    frames = [f for f in traceback.extract_tb(error.__traceback__) if f.filename == "solution.py"][-6:]
    lines = ["%s: %s" % (type(error).__name__, error) if str(error) else type(error).__name__]
    lines += ['    File "solution.py", line %d, in %s' % (f.lineno, f.name) for f in frames]
    return "\n".join(lines)


def method_of(cls, name):
    method = getattr(cls, name, None)
    if method is None:
        raise AttributeError("Method %s was not found in %s. Keep the method signature." % (name, cls.__name__))
    return method


class HarnessFailure(Exception):
    """A rule of the test the code broke, reported as the test's error without a traceback."""


def collect_nodes(value, kind, into):
    """Every node object reachable from a node-typed value, by id, mapped to the object (kept alive)."""
    if value is None:
        return
    if kind == "TREE_NODE_LIST":
        for v in value:
            collect_nodes(v, "TREE_NODE", into)
        return
    if kind == "LIST_NODE_ARRAY":
        for v in value:
            collect_nodes(v, "LIST_NODE", into)
        return
    if kind not in ("TREE_NODE", "LIST_NODE", "GRAPH_NODE"):
        return
    todo = [value]
    while todo and len(into) < MAX_NODES:
        n = todo.pop()
        if n is None or id(n) in into:
            continue
        into[id(n)] = n
        if kind == "TREE_NODE":
            todo += [getattr(n, "left", None), getattr(n, "right", None)]
        elif kind == "LIST_NODE":
            todo.append(getattr(n, "next", None))
        else:
            todo += list(getattr(n, "neighbors", None) or [])


def run_function(ns, cls, spec, values, new_nodes=False):
    instance = cls()
    args = args_for(ns, spec, values)
    inputs = {}
    if new_nodes:
        for arg, kind in zip(args, spec["params"]):
            collect_nodes(arg, kind, inputs)
    returned = getattr(instance, spec["name"])(*args)
    if new_nodes:
        result = {}
        collect_nodes(returned, spec["returnType"], result)
        if any(key in inputs for key in result):
            raise HarnessFailure("The result reuses nodes of the input. Build new nodes (a deep copy).")
    if spec["returnType"] == "VOID":
        return convert_out(args[0], spec["params"][0]) if args else None
    return convert_out(returned, spec["returnType"])


def run_round_trip(ns, cls, steps, values):
    """The first method gets the test's arguments, the second (on a new instance) what the first returned."""
    if len(steps) != 2:
        raise ValueError("A round trip needs exactly two methods.")
    encoded = getattr(cls(), steps[0]["name"])(*args_for(ns, steps[0], values))
    decoded = getattr(cls(), steps[1]["name"])(encoded)
    return convert_out(decoded, steps[1]["returnType"])


def run_design(ns, cls, class_name, methods, calls):
    by_name = {m["name"]: m for m in methods}
    results, target = [], None
    for call in calls:
        name = call[0]
        values = call[1] if len(call) > 1 and isinstance(call[1], list) else []
        spec = by_name.get(name)
        if spec is None:
            raise ValueError("The tests call %s, which isn't in the signature." % name)
        args = args_for(ns, spec, values)
        if name == class_name:
            target = cls(*args)
            results.append(None)
        else:
            if target is None:
                target = cls()
            method_of(cls, name)
            returned = getattr(target, name)(*args)
            results.append(None if spec["returnType"] == "VOID" else convert_out(returned, spec["returnType"]))
    return results


def main():
    spec = json.loads(read("spec.json"))
    tests = json.loads(read("tests.json"))
    class_name = spec["className"]
    ns = {"__name__": "solution", "__builtins__": __builtins__,
          "TreeNode": TreeNode, "ListNode": ListNode, "Node": Node,
          "collections": collections, "heapq": heapq, "math": math, "bisect": bisect, "itertools": itertools,
          "functools": functools, "re": re, "string": string,
          "deque": collections.deque, "defaultdict": collections.defaultdict, "Counter": collections.Counter,
          "OrderedDict": collections.OrderedDict, "lru_cache": functools.lru_cache, "cache": functools.cache}
    ns.update({name: getattr(typing, name) for name in typing.__all__})
    try:
        code = compile(read("solution.py"), "solution.py", "exec")
    except SyntaxError as e:
        emit("@@SYNTAX@@", {"line": e.lineno or 1, "col": e.offset or 1, "message": e.msg})
        return
    capture = Capture()
    sys.stdout = sys.stderr = capture
    try:
        exec(code, ns)
    except BaseException as e:  # noqa: BLE001 - the candidate's top-level code failed
        sys.stdout, sys.stderr = OUT, sys.__stderr__
        emit("@@FATAL@@", json.dumps(describe(e)))
        return
    sys.stdout, sys.stderr = OUT, sys.__stderr__
    cls = ns.get(class_name)
    if not isinstance(cls, type):
        emit("@@FATAL@@", json.dumps("Class %s was not found. Keep the class name %s." % (class_name, class_name)))
        return
    methods = spec["methods"]
    design = spec.get("design", False)
    steps = [m for m in methods if m["name"] != class_name]
    function_spec = steps[0] if steps else None
    round_trip = spec.get("roundTrip", False)
    new_nodes = spec.get("newNodes", False)
    for i, values in enumerate(tests):
        capture.seek(0)
        capture.truncate()
        result = {"i": i}
        sys.stdout = sys.stderr = capture
        start = time.perf_counter()
        try:
            if design:
                value = run_design(ns, cls, class_name, methods, values)
            elif round_trip:
                value = run_round_trip(ns, cls, steps, values)
            else:
                value = run_function(ns, cls, function_spec, values, new_nodes)
            result.update(ok=True, value=value, ms=(time.perf_counter() - start) * 1000)
        except HarnessFailure as e:
            result.update(ok=False, error=str(e))
        except BaseException as e:  # noqa: BLE001
            result.update(ok=False, error=describe(e))
        finally:
            sys.stdout, sys.stderr = OUT, sys.__stderr__
        result["stdout"] = capture.getvalue()
        try:
            emit("@@RESULT@@", result)
        except (TypeError, ValueError):
            shown = repr(result.get("value"))[:200]
            result.update(ok=False, value=None, error="The returned value can't be shown as JSON: " + shown)
            emit("@@RESULT@@", result)


if __name__ == "__main__":
    sys.setrecursionlimit(100000)
    threading.stack_size(512 * 1024 * 1024)
    worker = threading.Thread(target=main)
    worker.start()
    worker.join()
    OUT.flush()
    os._exit(0)
