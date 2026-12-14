import type { NikolaiDrawing, NikolaiEdge } from './types';

/**
 * Lays out a drawing of Nikolai's (`draw_on_whiteboard`) on the whiteboard, without touching the editor: grid cells to
 * board coordinates, component names to our Core icons (or a shape), and which arrows and boundaries can be drawn.
 * `nikolaiRender.ts` turns the plan into Excalidraw elements and `nikolaiBoard.ts` plays it step by step. A new
 * diagram goes to the right of whatever is on the board, never over it (he changes one by erasing and redrawing it);
 * arrows run in horizontal and vertical lines round other nodes, numbered in the order of the flow, and the view fits
 * the diagram into the part of the board left of the chat window (`fitView`), so his chat never hides it.
 */

/**
 * One grid cell, in board pixels. Diagrams flow top to bottom (rows), so a cell is tall enough for an icon, its
 * two-line label and an arrow with a label down to the next row.
 */
export const CELL_W = 250;
export const CELL_H = 230;
/** A Core icon's size (boardIcons.ICON_SIZE) and the caption under it (16 px Nunito, 20 px lines, 8 px below). */
export const ICON_PX = 96;
const CAPTION_GAP = 8;
const CAPTION_LINE = 20;
const CAPTION_CHAR = 8.6;
/** A plain node: a labelled box. */
export const BOX_W = 170;
export const BOX_H = 80;
/** Gap between the board's existing content and a new diagram. */
export const NEW_DIAGRAM_GAP = 200;
/** Space above the diagram for its title. */
export const TITLE_SPACE = 90;

/** Architecture nodes are icons or box/note/decision; flowcharts (nikolaiFlowchart.ts) add the flowchart shapes. */
export type NodeShape = 'box' | 'note' | 'decision' | 'terminal' | 'io' | 'subprocess' | 'data';
export type NodeKind = { icon: string } | { shape: NodeShape };

/** Where a drawn node sits on its diagram's grid; stored on the element so later drawings can extend it. */
export interface GridPlace {
  col: number;
  row: number;
  /** The diagram's top-left corner. */
  ox: number;
  oy: number;
}

export interface Bounds {
  minX: number;
  minY: number;
  maxX: number;
  maxY: number;
}

export interface PlannedNode {
  id: string;
  label: string;
  kind: NodeKind;
  /** Centre on the board. */
  cx: number;
  cy: number;
  /** What the node covers, an icon's caption included: arrows bind to it and are routed around it. */
  box: Bounds;
  grid: GridPlace;
}

export type Point = [number, number];

/** An arrow with its route: board points, first on the edge of `from`, last on the edge of `to`. */
export interface PlannedEdge extends NikolaiEdge {
  points: Point[];
  /** What the arrow says: its flow number and label ("2. raw HTML"), or null. */
  text: string | null;
}

export interface PlannedStep {
  say: string;
  nodes: PlannedNode[];
  /** Only arrows whose ends exist (drawn now or before). */
  edges: PlannedEdge[];
  groups: { label: string; nodes: string[] }[];
}

export interface DiagramPlan {
  /** Null when the drawing has none. */
  title: { text: string; x: number; y: number } | null;
  steps: PlannedStep[];
}

const norm = (s: string) => s.toLowerCase().replace(/[^a-z0-9]/g, '');

/** Common ways to name a component, to the Core icon it means. */
const ALIASES: Record<string, string> = {
  client: 'User', clients: 'Users', user: 'User', browser: 'Web Browser', web: 'Web Browser', mobile: 'Mobile App',
  app: 'Mobile App', lb: 'Load Balancer', loadbalancer: 'Load Balancer', gateway: 'API Gateway', apigw: 'API Gateway',
  proxy: 'Reverse Proxy', waf: 'Firewall / WAF', firewall: 'Firewall / WAF', ratelimiter: 'Rate Limiter',
  server: 'Server / VM', vm: 'Server / VM', microservice: 'Service', api: 'Service', backend: 'Service',
  function: 'Serverless Function', lambda: 'Serverless Function', serverless: 'Serverless Function',
  cron: 'Scheduler / Cron', scheduler: 'Scheduler / Cron', k8s: 'Kubernetes Cluster', workers: 'Worker Group',
  db: 'Relational DB', database: 'Relational DB', sql: 'Relational DB', sqldb: 'Relational DB', rdbms: 'Relational DB',
  nosql: 'Document DB', documentstore: 'Document DB', kv: 'Key-Value Store', keyvalue: 'Key-Value Store',
  kvstore: 'Key-Value Store', widecolumn: 'Wide-Column DB', graph: 'Graph DB', timeseries: 'Time-Series DB',
  s3: 'Object Storage', blob: 'Object Storage', blobstorage: 'Object Storage', objectstore: 'Object Storage',
  search: 'Search Index', elastic: 'Elasticsearch', vector: 'Vector DB', warehouse: 'Data Warehouse',
  queue: 'Message Queue', mq: 'Message Queue', topic: 'Pub/Sub Topic', pubsub: 'Pub/Sub Topic', stream: 'Event Stream',
  dlq: 'Dead Letter Queue', kafka: 'Apache Kafka', cassandra: 'Apache Cassandra', spark: 'Apache Spark',
  flink: 'Apache Flink', zookeeper: 'Apache ZooKeeper', airflow: 'Apache Airflow', hadoop: 'Apache Hadoop',
  postgres: 'PostgreSQL', mongo: 'MongoDB', vault: 'HashiCorp Vault', auth: 'Auth Service', idp: 'Identity Provider',
  metrics: 'Monitoring', logs: 'Logging', email: 'Email Service', sms: 'SMS Gateway', push: 'Push Notifications',
  payments: 'Payment Gateway', ml: 'ML Model', recommendations: 'Recommendation Engine', etl: 'ETL Pipeline',
};

const SHAPES: Record<string, NodeKind> = {
  box: { shape: 'box' }, rectangle: { shape: 'box' }, note: { shape: 'note' }, decision: { shape: 'decision' },
  diamond: { shape: 'decision' },
};

/** The icon (or shape) a component name means; unknown or missing names are a labelled box. */
export function matchComponent(name: string | null | undefined, icons: string[]): NodeKind {
  if (!name) return { shape: 'box' };
  const key = norm(name);
  if (SHAPES[key]) return SHAPES[key];
  const byKey = new Map(icons.map((i) => [norm(i), i]));
  const exact = byKey.get(key) ?? (ALIASES[key] && byKey.get(norm(ALIASES[key])));
  if (exact) return { icon: exact };
  // "Redis cache" → Redis, "Orders database" → Relational DB: an icon or alias named inside the words.
  const words = name.toLowerCase().split(/[^a-z0-9]+/).filter(Boolean);
  // When several are named, the one named first wins ("Redis cache" is Redis).
  const named = icons.filter((i) => words.includes(norm(i)) || (norm(i).length > 3 && key.includes(norm(i))))
    .sort((a, b) => key.indexOf(norm(a)) - key.indexOf(norm(b)) || norm(b).length - norm(a).length)[0]
    ?? words.map((w) => ALIASES[w]).find((a) => a && byKey.has(norm(a)));
  return named ? { icon: named } : { shape: 'box' };
}

/** A caption broken into lines of about 22 characters, as boardIcons.wrap does. */
export function captionLines(label: string): string[] {
  const lines: string[] = [];
  for (const word of label.split(' ')) {
    const last = lines.length - 1;
    if (last >= 0 && (lines[last] + ' ' + word).length <= 22) lines[last] += ' ' + word;
    else lines.push(word);
  }
  return lines;
}

/** The box a node covers, centred on (cx, cy): an icon with its caption under it, or a labelled box. */
export function nodeBox(kind: NodeKind, label: string, cx: number, cy: number): Bounds {
  if (!('icon' in kind)) return { minX: cx - BOX_W / 2, minY: cy - BOX_H / 2, maxX: cx + BOX_W / 2, maxY: cy + BOX_H / 2 };
  const lines = captionLines(label);
  const width = Math.max(ICON_PX, Math.max(...lines.map((l) => l.length)) * CAPTION_CHAR + 8);
  const height = ICON_PX + CAPTION_GAP + lines.length * CAPTION_LINE;
  return { minX: cx - width / 2, minY: cy - height / 2, maxX: cx + width / 2, maxY: cy + height / 2 };
}

/**
 * Lays out a whole drawing: nodes on its grid (empty rows and columns dropped) to the right of what is on the board,
 * arrows routed and numbered, boundaries by their nodes. A drawing stands alone: its arrows join only its own nodes.
 */
export function planDrawing(drawing: NikolaiDrawing, bounds: Bounds | null, icons: string[]): DiagramPlan {
  const origin = { x: bounds ? bounds.maxX + NEW_DIAGRAM_GAP : 0, y: bounds ? bounds.minY + TITLE_SPACE : 0 };

  // Empty rows and columns are dropped, so the model's gaps don't spread the diagram out.
  const used = (pick: (n: { col: number; row: number }) => number) => [...new Set(drawing.steps
    .flatMap((s) => (s.nodes ?? []).map((n) => Math.max(0, Math.round(pick(n)))))).values()].sort((x, y) => x - y);
  const cols = used((n) => n.col);
  const rows = used((n) => n.row);
  const compact = (list: number[], value: number) => list.indexOf(Math.max(0, Math.round(value)));

  // Two nodes in one cell: the later one moves down.
  const taken = new Set<string>();
  const known = new Set<string>();

  const steps = drawing.steps.map((step): PlannedStep => {
    const nodes = (step.nodes ?? []).filter((n) => !known.has(n.id)).map((n): PlannedNode => {
      const col = compact(cols, n.col);
      let row = compact(rows, n.row);
      while (taken.has(`${col},${row}`)) row++;
      taken.add(`${col},${row}`);
      known.add(n.id);
      const kind = matchComponent(n.component, icons);
      const cx = origin.x + col * CELL_W + CELL_W / 2;
      const cy = origin.y + row * CELL_H + CELL_H / 2;
      return { id: n.id, label: n.label, kind, cx, cy, box: nodeBox(kind, n.label, cx, cy), grid: { col, row, ox: origin.x, oy: origin.y } };
    });
    return {
      say: step.say,
      nodes,
      edges: (step.edges ?? []).filter((e) => known.has(e.from) && known.has(e.to) && e.from !== e.to)
        .map((e) => ({ ...e, points: [] as Point[], text: null })),
      groups: (step.groups ?? []).map((g) => ({ label: g.label, nodes: g.nodes.filter((id) => known.has(id)) }))
        .filter((g) => g.nodes.length > 0),
    };
  });

  // Route every arrow once all nodes are placed, so none runs through a node drawn in a later step.
  const boxes = new Map<string, Bounds>();
  for (const n of steps.flatMap((s) => s.nodes)) boxes.set(n.id, n.box);
  const edges = steps.flatMap((s) => s.edges);
  const pairs = new Set(edges.map((e) => `${e.from}>${e.to}`));
  // Arrows are numbered in the order of the flow: as the model numbers them, else in the order they are drawn.
  const numbered = edges.some((e) => e.seq != null);
  edges.forEach((e, i) => {
    const seq = numbered ? e.seq : i + 1;
    const label = e.label?.trim() || null;
    e.text = seq != null ? (label ? `${seq}. ${label}` : `${seq}`) : label;
  });
  const lanes = { used: 0 };
  for (const e of edges) {
    const obstacles = [...boxes].filter(([id]) => id !== e.from && id !== e.to).map(([, b]) => b);
    // An arrow each way between two nodes: side by side rather than on top of each other.
    const shift = pairs.has(`${e.to}>${e.from}`) ? (e.from < e.to ? -12 : 12) : 0;
    e.points = routeEdge(boxes.get(e.from)!, boxes.get(e.to)!, obstacles, shift, lanes);
  }
  spreadPorts(edges, boxes);

  const placed = steps.flatMap((s) => s.nodes);
  const middle = placed.length ? (Math.min(...placed.map((n) => n.box.minX)) + Math.max(...placed.map((n) => n.box.maxX))) / 2 : origin.x;
  return {
    title: !drawing.title ? null : { text: drawing.title, x: middle, y: origin.y - TITLE_SPACE + 10 },
    steps,
  };
}

/** Arrow ends sit this far outside their boxes. */
const END_GAP = 6;
/** Segments keep at least this far from boxes they don't connect. */
const CLEARANCE = 14;
/** A detour runs this far outside the boxes it goes round (clear of a boundary and its name round them); each further
 * detour one lane further out. */
const DETOUR = 72;
const LANE = 16;
/** A horizontal run between rows sits this far from the box it is next to. */
const RUN = 30;

/**
 * A route to try first, if it is clear: `horizontal-first` leaves `a`'s side and turns into `b` (a flowchart
 * decision's side branch, flowing down), `vertical-first` leaves `a`'s bottom or top and turns into `b`'s side (the
 * same, flowing right), `detour` goes round the outside, left (or above) first (a loop back to an earlier node).
 */
export type RoutePreference = 'horizontal-first' | 'vertical-first' | 'detour';

const midX = (b: Bounds) => (b.minX + b.maxX) / 2;
const midY = (b: Bounds) => (b.minY + b.maxY) / 2;

function crosses(p: Point, q: Point, box: Bounds, clearance = CLEARANCE): boolean {
  return Math.max(p[0], q[0]) > box.minX - clearance && Math.min(p[0], q[0]) < box.maxX + clearance
    && Math.max(p[1], q[1]) > box.minY - clearance && Math.min(p[1], q[1]) < box.maxY + clearance;
}

/** How many boxes a route runs through: other nodes anywhere, and its own ends except where it leaves and arrives. */
function collisions(route: Point[], a: Bounds, b: Bounds, obstacles: Bounds[]): number {
  let count = 0;
  for (let i = 0; i < route.length - 1; i++) {
    const [p, q] = [route[i], route[i + 1]];
    count += obstacles.filter((o) => crosses(p, q, o)).length;
    if (i > 0 && crosses(p, q, a, 0)) count++;
    if (i < route.length - 2 && crosses(p, q, b, 0)) count++;
  }
  return count;
}

const clamp = (v: number, lo: number, hi: number) => Math.min(Math.max(v, lo), hi);

/**
 * An arrow's route from box `a` to box `b` in horizontal and vertical runs, as a whiteboard diagram is drawn: straight
 * when they line up, else one bend through the gap between rows (or columns), else round the side of whatever is in the
 * way. The first route that touches no other box wins; `shift` moves it sideways (one of two arrows each way), and a
 * detour takes the next free lane so parallel detours don't overlap.
 */
export function routeEdge(a: Bounds, b: Bounds, obstacles: Bounds[], shift = 0, lanes = { used: 0 },
  prefer?: RoutePreference): Point[] {
  const g = END_GAP;
  const routes: { points: Point[]; detour?: boolean; dir?: number; first?: 'horizontal' | 'vertical' }[] = [];
  const all = [a, b, ...obstacles];
  const detourX = (dir: 1 | -1, y1: number, y2: number, lane: number) => {
    const inRange = all.filter((o) => o.maxY > Math.min(y1, y2) - CLEARANCE && o.minY < Math.max(y1, y2) + CLEARANCE);
    return dir > 0 ? Math.max(...inRange.map((o) => o.maxX)) + DETOUR + lane * LANE
      : Math.min(...inRange.map((o) => o.minX)) - DETOUR - lane * LANE;
  };
  const detourY = (dir: 1 | -1, x1: number, x2: number, lane: number) => {
    const inRange = all.filter((o) => o.maxX > Math.min(x1, x2) - CLEARANCE && o.minX < Math.max(x1, x2) + CLEARANCE);
    return dir > 0 ? Math.max(...inRange.map((o) => o.maxY)) + DETOUR + lane * LANE
      : Math.min(...inRange.map((o) => o.minY)) - DETOUR - lane * LANE;
  };
  const right = b.minX >= a.maxX;
  const left = b.maxX <= a.minX;

  if (b.minY >= a.maxY || b.maxY <= a.minY) {
    // b is below (or above): leave a's bottom (top), arrive at b's top (bottom).
    const down = b.minY >= a.maxY;
    const s = down ? 1 : -1;
    const ya = down ? a.maxY + g : a.minY - g;
    const yb = down ? b.minY - g : b.maxY + g;
    const ax = midX(a) + shift;
    const bx = midX(b) + shift;
    const lo = Math.max(a.minX, b.minX) + 10;
    const hi = Math.min(a.maxX, b.maxX) - 10;
    if (hi >= lo) {
      const x = clamp(ax, lo, hi);
      routes.push({ points: [[x, ya], [x, yb]] });
    }
    // Bend just before the target first: the middle of the gap is where straight arrows put their labels.
    for (const m of [yb - s * RUN, (ya + yb) / 2, ya + s * RUN]) {
      routes.push({ points: [[ax, ya], [ax, m], [bx, m], [bx, yb]] });
    }
    if (right || left) {
      const into = right ? b.minX - g : b.maxX + g;
      const out = right ? a.maxX + g : a.minX - g;
      routes.push({ points: [[ax, ya], [ax, midY(b)], [into, midY(b)]], first: 'vertical' });
      routes.push({ points: [[out, midY(a)], [bx, midY(a)], [bx, yb]], first: 'horizontal' });
    }
    const first: 1 | -1 = midX(b) >= midX(a) ? 1 : -1;
    for (const dir of [first, -first as 1 | -1]) {
      const x = detourX(dir, midY(a), midY(b), lanes.used);
      const sideA = dir > 0 ? a.maxX + g : a.minX - g;
      const sideB = dir > 0 ? b.maxX + g : b.minX - g;
      routes.push({ points: [[sideA, midY(a)], [x, midY(a)], [x, midY(b)], [sideB, midY(b)]], detour: true, dir });
    }
  } else if (right || left) {
    // Side by side: leave the facing side, arrive at the other's.
    const xa = right ? a.maxX + g : a.minX - g;
    const xb = right ? b.minX - g : b.maxX + g;
    const ay = midY(a) + shift;
    const by = midY(b) + shift;
    const lo = Math.max(a.minY, b.minY) + 10;
    const hi = Math.min(a.maxY, b.maxY) - 10;
    if (hi >= lo) {
      const y = clamp(ay, lo, hi);
      routes.push({ points: [[xa, y], [xb, y]] });
    }
    const m = (xa + xb) / 2;
    routes.push({ points: [[xa, ay], [m, ay], [m, by], [xb, by]] });
    for (const dir of [-1, 1] as const) {
      const y = detourY(dir, midX(a), midX(b), lanes.used);
      const ya = dir > 0 ? a.maxY + g : a.minY - g;
      const yb = dir > 0 ? b.maxY + g : b.minY - g;
      routes.push({ points: [[midX(a), ya], [midX(a), y], [midX(b), y], [midX(b), yb]], detour: true, dir });
    }
  } else {
    // Overlapping boxes (shouldn't happen on the grid): centre to centre.
    return [[midX(a), midY(a)], [midX(b), midY(b)]];
  }

  if (prefer) {
    const rank = (r: (typeof routes)[number]) => (prefer === 'detour' ? (r.detour ? (r.dir ?? 0) : 2)
      : r.first === (prefer === 'horizontal-first' ? 'horizontal' : 'vertical') ? -1 : 0);
    // Stable: routes keep their order within a rank.
    routes.splice(0, routes.length, ...routes.map((r, i) => ({ r, i })).sort((x, y) => rank(x.r) - rank(y.r) || x.i - y.i).map((x) => x.r));
  }
  const scored = routes.map((r, i) => ({ ...r, i, hits: collisions(r.points, a, b, obstacles) }));
  const best = scored.find((r) => r.hits === 0) ?? scored.reduce((x, y) => (y.hits < x.hits ? y : x));
  if (best.detour) lanes.used++;
  return best.points;
}

/** The part of the editor's canvas a drawing should be fitted into, in canvas pixels. */
export interface ViewArea {
  left: number;
  top: number;
  right: number;
  bottom: number;
}

/**
 * Zoom and scroll that show `content` (board coordinates) whole and centred in `area` (canvas pixels), never zoomed
 * in past `maxZoom`. Excalidraw draws a board point at (x + scrollX) × zoom.
 */
export function fitView(content: Bounds, area: ViewArea, maxZoom = 1): { zoom: number; scrollX: number; scrollY: number } {
  const width = Math.max(area.right - area.left, 100);
  const height = Math.max(area.bottom - area.top, 100);
  const zoom = Math.max(0.1, Math.min(maxZoom,
    width / Math.max(content.maxX - content.minX, 1), height / Math.max(content.maxY - content.minY, 1)));
  return {
    zoom,
    scrollX: (area.left + width / 2) / zoom - (content.minX + content.maxX) / 2,
    scrollY: (area.top + height / 2) / zoom - (content.minY + content.maxY) / 2,
  };
}

/** The parts of an Excalidraw element `nikolaiDrawnIds` reads (this module never imports the editor). */
export interface SceneElement {
  id: string;
  type: string;
  isDeleted: boolean;
  groupIds: readonly string[];
  customData?: Record<string, unknown>;
  containerId?: string | null;
  startBinding?: { elementId: string } | null;
  endBinding?: { elementId: string } | null;
}

/**
 * Ids of everything Nikolai drew, for erasing it before he redraws: elements tagged `nikolaiDrawn` (nikolaiBoard.ts
 * tags all he adds) or carrying a node id (drawings from before the tag), with their icon groups, their labels and the
 * arrows bound to them (which would otherwise point at nothing). The user's other shapes stay.
 */
export function nikolaiDrawnIds(elements: readonly SceneElement[]): Set<string> {
  const live = elements.filter((e) => !e.isDeleted);
  const ids = new Set(live.filter((e) => e.customData?.nikolaiDrawn || typeof e.customData?.nikolaiId === 'string').map((e) => e.id));
  const groups = new Set(live.filter((e) => ids.has(e.id)).flatMap((e) => e.groupIds));
  for (const e of live) if (e.groupIds.some((g) => groups.has(g))) ids.add(e.id);
  for (const e of live) {
    // An arrow to one of his nodes would be left pointing at nothing.
    if (e.type === 'arrow' && (ids.has(e.startBinding?.elementId ?? '') || ids.has(e.endBinding?.elementId ?? ''))) {
      ids.add(e.id);
    }
  }
  for (const e of live) if (e.type === 'text' && e.containerId && ids.has(e.containerId)) ids.add(e.id);
  return ids;
}

/** Arrows sharing a side of a node are spread along it this far apart, at most. */
const PORT = 22;

type Side = 'top' | 'bottom' | 'left' | 'right';

/** Which side of `box` a route end at `p` sits on. */
function sideOf(p: Point, box: Bounds): Side {
  const d: [Side, number][] = [['top', Math.abs(p[1] - box.minY)], ['bottom', Math.abs(p[1] - box.maxY)],
    ['left', Math.abs(p[0] - box.minX)], ['right', Math.abs(p[0] - box.maxX)]];
  return d.reduce((x, y) => (y[1] < x[1] ? y : x))[0];
}

/**
 * Spreads the ends of arrows that leave or reach the same side of a node along that side, ordered by where each arrow
 * goes, so they don't run on top of each other or cross. Moves each end's first run sideways, so routes stay made of
 * horizontal and vertical runs.
 */
export function spreadPorts(edges: { from: string; to: string; points: Point[] }[], boxes: Map<string, Bounds>) {
  const ends = new Map<string, { points: Point[]; at: 0 | 1; far: Point; box: Bounds; side: Side }[]>();
  for (const e of edges) {
    if (e.points.length < 2) continue;
    for (const at of [0, 1] as const) {
      const box = boxes.get(at === 0 ? e.from : e.to);
      if (!box) continue;
      const p = at === 0 ? e.points[0] : e.points[e.points.length - 1];
      const far = at === 0 ? e.points[e.points.length - 1] : e.points[0];
      const side = sideOf(p, box);
      const key = `${at === 0 ? e.from : e.to}:${side}`;
      ends.set(key, [...(ends.get(key) ?? []), { points: e.points, at, far, box, side }]);
    }
  }
  for (const group of ends.values()) {
    if (group.length < 2) continue;
    const across = (s: Side) => s === 'top' || s === 'bottom';
    const horizontal = across(group[0].side);
    group.sort((x, y) => (horizontal ? x.far[0] - y.far[0] : x.far[1] - y.far[1]));
    const length = horizontal ? group[0].box.maxX - group[0].box.minX : group[0].box.maxY - group[0].box.minY;
    const step = Math.min(PORT, (length - 16) / (group.length - 1));
    group.forEach((end, i) => {
      const offset = (i - (group.length - 1) / 2) * step;
      const n = end.points.length;
      const [a, b] = end.at === 0 ? [0, 1] : [n - 1, n - 2];
      const axis = horizontal ? 0 : 1;
      // Move the end and the point its first run goes to, so that run keeps its direction.
      end.points[a] = (axis === 0 ? [end.points[a][0] + offset, end.points[a][1]] : [end.points[a][0], end.points[a][1] + offset]) as Point;
      end.points[b] = (axis === 0 ? [end.points[b][0] + offset, end.points[b][1]] : [end.points[b][0], end.points[b][1] + offset]) as Point;
    });
  }
}
