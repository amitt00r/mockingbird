import type { NikolaiDrawing, NikolaiEdge } from './types';

/**
 * Lays out a drawing of Nikolai's (`draw_on_whiteboard`) on the whiteboard, without touching the editor: grid cells to
 * board coordinates, component names to our Core icons (or a shape), and which arrows and boundaries can be drawn.
 * `nikolaiRender.ts` turns the plan into Excalidraw elements and `nikolaiBoard.ts` plays it step by step. A new
 * diagram goes to the right of whatever is on the board, never over it; a drawing that connects to nodes already
 * drawn (ids in the board outline) extends that diagram on the same grid. Diagrams flow top to bottom and the view
 * fits them into the part of the board left of the chat window (`fitView`), so his chat never hides them.
 */

/**
 * One grid cell, in board pixels. Diagrams flow top to bottom (rows), so a cell is tall enough for an icon, its
 * two-line label and an arrow with a label down to the next row.
 */
export const CELL_W = 250;
export const CELL_H = 230;
/** Gap between the board's existing content and a new diagram. */
export const NEW_DIAGRAM_GAP = 200;
/** Space above the diagram for its title. */
export const TITLE_SPACE = 90;

export type NodeKind = { icon: string } | { shape: 'box' | 'note' | 'decision' };

/** Where a drawn node sits on its diagram's grid; stored on the element so later drawings can extend it. */
export interface GridPlace {
  col: number;
  row: number;
  /** The diagram's top-left corner. */
  ox: number;
  oy: number;
}

/** A node of Nikolai's already on the board: its body's box and grid place. */
export interface BoardNode {
  id: string;
  x: number;
  y: number;
  width: number;
  height: number;
  grid?: GridPlace;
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
  grid: GridPlace;
}

export interface PlannedStep {
  say: string;
  nodes: PlannedNode[];
  /** Only arrows whose ends exist (drawn now or before). */
  edges: NikolaiEdge[];
  groups: { label: string; nodes: string[] }[];
}

export interface DiagramPlan {
  /** Null when extending a diagram that already has one. */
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

/** All ids a drawing refers to in arrows and boundaries. */
const referenced = (d: NikolaiDrawing) => d.steps.flatMap((s) => [
  ...(s.edges ?? []).flatMap((e) => [e.from, e.to]),
  ...(s.groups ?? []).flatMap((g) => g.nodes),
]);

export function planDrawing(drawing: NikolaiDrawing, board: BoardNode[], bounds: Bounds | null, icons: string[]): DiagramPlan {
  const onBoard = new Map(board.map((n) => [n.id, n]));
  const drawnHere = new Set(drawing.steps.flatMap((s) => (s.nodes ?? []).map((n) => n.id)));
  // Extending: an arrow or boundary names one of Nikolai's nodes already on the board (and not redrawn now).
  const anchor = referenced(drawing).map((id) => (drawnHere.has(id) ? undefined : onBoard.get(id)))
    .find((n) => n?.grid);
  const origin = anchor?.grid
    ? { x: anchor.grid.ox, y: anchor.grid.oy }
    : { x: bounds ? bounds.maxX + NEW_DIAGRAM_GAP : 0, y: bounds ? bounds.minY + TITLE_SPACE : 0 };

  // Cells already taken on this grid, so new nodes never land on old ones.
  const taken = new Set(board.filter((n) => n.grid && n.grid.ox === origin.x && n.grid.oy === origin.y)
    .map((n) => `${n.grid!.col},${n.grid!.row}`));
  const known = new Set(board.map((n) => n.id));

  const steps = drawing.steps.map((step): PlannedStep => {
    const nodes = (step.nodes ?? []).filter((n) => !known.has(n.id)).map((n): PlannedNode => {
      const col = Math.max(0, Math.round(n.col));
      let row = Math.max(0, Math.round(n.row));
      while (taken.has(`${col},${row}`)) row++;
      taken.add(`${col},${row}`);
      known.add(n.id);
      return {
        id: n.id, label: n.label, kind: matchComponent(n.component, icons),
        cx: origin.x + col * CELL_W + CELL_W / 2, cy: origin.y + row * CELL_H + CELL_H / 2,
        grid: { col, row, ox: origin.x, oy: origin.y },
      };
    });
    return {
      say: step.say,
      nodes,
      edges: (step.edges ?? []).filter((e) => known.has(e.from) && known.has(e.to) && e.from !== e.to),
      groups: (step.groups ?? []).map((g) => ({ label: g.label, nodes: g.nodes.filter((id) => known.has(id)) }))
        .filter((g) => g.nodes.length > 0),
    };
  });

  return {
    title: anchor || !drawing.title ? null : { text: drawing.title, x: origin.x + 20, y: origin.y - TITLE_SPACE + 20 },
    steps,
  };
}

/**
 * Where an arrow from box `a` to box `b` meets each box's edge (centre to centre, clipped), `gap` px outside, so it
 * starts and ends at the outline like a hand-drawn one and Excalidraw's binding keeps it there.
 */
export function arrowEnds(a: Bounds, b: Bounds, gap = 8): { start: [number, number]; end: [number, number] } {
  const ca: [number, number] = [(a.minX + a.maxX) / 2, (a.minY + a.maxY) / 2];
  const cb: [number, number] = [(b.minX + b.maxX) / 2, (b.minY + b.maxY) / 2];
  const clip = (box: Bounds, from: [number, number], to: [number, number]): [number, number] => {
    const dx = to[0] - from[0];
    const dy = to[1] - from[1];
    const hw = (box.maxX - box.minX) / 2 + gap;
    const hh = (box.maxY - box.minY) / 2 + gap;
    const t = Math.min(dx ? hw / Math.abs(dx) : Infinity, dy ? hh / Math.abs(dy) : Infinity, 1);
    return [from[0] + dx * t, from[1] + dy * t];
  };
  return { start: clip(a, ca, cb), end: clip(b, cb, ca) };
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
