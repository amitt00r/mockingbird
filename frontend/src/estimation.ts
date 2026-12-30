import type { PracticeQuestion } from './practice';

/** The estimation page's content (Problems → System design → Back-of-the-envelope estimation): pure data. It covers
 * the same ground, in the same order, as ByteByteGo's chapter on the subject (see READING), in our own words, plus the
 * shortcuts, capacities and second example. */

/** The three sets of numbers to know, each a section of the page. */
export const CONCEPTS: { title: string; detail: string }[] = [
  { title: 'Powers of two', detail: 'how big data is' },
  { title: 'Latency numbers', detail: 'how long operations take' },
  { title: 'Availability numbers', detail: 'how much downtime a target allows' },
];

/** Tips for the interview, in the order they come up while estimating. */
export const TIPS: { title: string; detail: string }[] = [
  { title: 'Ask what the number is for', detail: 'Only estimate what changes the design: one machine or many, cache or not.' },
  { title: 'Write down your assumptions', detail: 'Daily users, actions per user, size of one item, how long it is kept. You will come back to them.' },
  { title: 'Round hard', detail: 'Nobody expects precision: 98,765 ÷ 4.9 is about 100,000 ÷ 5 = 20,000.' },
  { title: 'Label your units', detail: '“5” could be 5 KB or 5 MB. Write the unit every time.' },
  { title: 'Work in powers of ten', detail: 'Multiply the leading numbers and add the exponents.' },
  { title: 'Say what it means', detail: '“50 TB a day, so object storage, not a database.”' },
  { title: 'Practise the usual ones', detail: 'QPS, peak QPS, storage, cache size and number of servers.' },
];

/** The formulas, with one worked line each. */
export const FORMULAS: { name: string; formula: string; example: string }[] = [
  { name: 'Daily active users', formula: 'monthly users × share active daily', example: '300M × 50% = 150M' },
  { name: 'Average QPS', formula: 'daily users × actions per user ÷ 10⁵', example: '10M × 10 ÷ 10⁵ = 1,000 QPS' },
  { name: 'Peak QPS', formula: 'average × 2 (× 5 or more if spiky)', example: '1,000 → 2,000 QPS' },
  { name: 'Storage per day', formula: 'new items per day × item size', example: '10M × 1 KB = 10 GB' },
  { name: 'Storage for 5 years', formula: 'per day × 2,000', example: '10 GB × 2,000 = 20 TB' },
  { name: 'With replicas', formula: 'storage × 3', example: '20 TB × 3 = 60 TB' },
  { name: 'Bandwidth', formula: 'QPS × response size (× 8 for bits)', example: '1,000 × 100 KB = 100 MB/s = 800 Mbps' },
  { name: 'Cache size', formula: '20% of a day’s reads × item size', example: '20% × 100M × 1 KB = 20 GB' },
  { name: 'Requests in flight', formula: 'QPS × seconds per request', example: '1,000 × 0.2 s = 200' },
  { name: 'Servers', formula: 'peak QPS ÷ QPS per server ÷ 0.7', example: '20,000 ÷ 1,000 ÷ 0.7 ≈ 30' },
];

/** Per day to per second: the round figure to use (÷ 10⁵) and the exact one (÷ 86,400). */
export const PER_DAY: { perDay: string; quick: string; exact: string }[] = [
  { perDay: '1 million', quick: '10 /s', exact: '11.6 /s' },
  { perDay: '10 million', quick: '100 /s', exact: '116 /s' },
  { perDay: '100 million', quick: '1,000 /s', exact: '1,157 /s' },
  { perDay: '1 billion', quick: '10,000 /s', exact: '11,574 /s' },
];

/** Lengths of time: the round figure to use and the exact one. */
export const PERIODS: { period: string; quick: string; exact: string }[] = [
  { period: '1 day', quick: '10⁵ s', exact: '86,400 s' },
  { period: '1 month', quick: '2.5 × 10⁶ s', exact: '2,592,000 s (30 days)' },
  { period: '1 year', quick: '3 × 10⁷ s', exact: '31,536,000 s' },
  { period: '5 years', quick: '2,000 days', exact: '1,825 days' },
];

/** Data units: the exact power of two, roughly what it comes to, and the unit's names. */
export const POWERS: { two: string; approx: string; name: string; unit: string }[] = [
  { two: '2¹⁰', approx: '1 thousand (10³)', name: 'Kilobyte', unit: '1 KB' },
  { two: '2²⁰', approx: '1 million (10⁶)', name: 'Megabyte', unit: '1 MB' },
  { two: '2³⁰', approx: '1 billion (10⁹)', name: 'Gigabyte', unit: '1 GB' },
  { two: '2⁴⁰', approx: '1 trillion (10¹²)', name: 'Terabyte', unit: '1 TB' },
  { two: '2⁵⁰', approx: '1 quadrillion (10¹⁵)', name: 'Petabyte', unit: '1 PB' },
];

/** Multiplying units without counting zeros. */
export const UNIT_TRICKS: string[] = [
  'Thousand × KB = MB', 'Million × KB = GB', 'Million × MB = TB', 'Billion × KB = TB', 'Billion × MB = PB', '8 Gbps = 1 GB/s',
];

/** The headings the operation times are grouped under. */
export type LatencyGroup = 'CPU and memory' | 'Disk' | 'Network' | 'Services';
/** How long one operation takes, in nanoseconds. */
export interface Latency { group: LatencyGroup; operation: string; ns: number }

/** Nanoseconds in a microsecond and in a millisecond. */
const US = 1_000;
const MS = 1_000_000;

/** Rounded figures for current hardware: right to the nearest power of ten, which is all an estimate needs. */
export const LATENCIES: Latency[] = [
  { group: 'CPU and memory', operation: 'L1 cache read', ns: 1 },
  { group: 'CPU and memory', operation: 'L2 cache read', ns: 4 },
  { group: 'CPU and memory', operation: 'Branch mispredict', ns: 5 },
  { group: 'CPU and memory', operation: 'Mutex lock and unlock', ns: 20 },
  { group: 'CPU and memory', operation: 'Main memory read', ns: 100 },
  { group: 'CPU and memory', operation: 'Compress 1 KB', ns: 2 * US },
  { group: 'CPU and memory', operation: 'Read 1 MB from memory', ns: 100 * US },
  { group: 'Disk', operation: 'SSD random read (4 KB)', ns: 100 * US },
  { group: 'Disk', operation: 'Read 1 MB from SSD', ns: 500 * US },
  { group: 'Disk', operation: 'Read 1 MB from hard disk', ns: 5 * MS },
  { group: 'Disk', operation: 'Hard disk seek', ns: 10 * MS },
  { group: 'Network', operation: 'Send 2 KB over 1 Gbps', ns: 20 * US },
  { group: 'Network', operation: 'Round trip, same data centre', ns: 500 * US },
  { group: 'Network', operation: 'Send 1 MB over 10 Gbps', ns: 1 * MS },
  { group: 'Network', operation: 'Send 1 MB over 1 Gbps', ns: 10 * MS },
  { group: 'Network', operation: 'Round trip, across a continent', ns: 50 * MS },
  { group: 'Network', operation: 'Round trip, between continents', ns: 150 * MS },
  { group: 'Services', operation: 'Redis read', ns: 1 * MS },
  { group: 'Services', operation: 'Database read by index', ns: 5 * MS },
  { group: 'Services', operation: 'Database write (committed)', ns: 10 * MS },
  { group: 'Services', operation: 'New HTTPS connection, same region', ns: 50 * MS },
];

/**
 * The well-known published list: Jeff Dean's figures from 2010, and those Colin Scott's interactive tool gives for 2020
 * (projected from hardware trends, so on the optimistic side). Null = not in that list.
 */
export const CLASSIC_LATENCIES: { operation: string; ns2010: number | null; ns2020: number | null }[] = [
  { operation: 'L1 cache reference', ns2010: 0.5, ns2020: 1 },
  { operation: 'Branch mispredict', ns2010: 5, ns2020: 3 },
  { operation: 'L2 cache reference', ns2010: 7, ns2020: 4 },
  { operation: 'Mutex lock/unlock', ns2010: 100, ns2020: 17 },
  { operation: 'Main memory reference', ns2010: 100, ns2020: 100 },
  { operation: 'Compress 1 KB with Zippy', ns2010: 10 * US, ns2020: 2 * US },
  { operation: 'Send 2 KB over the network', ns2010: 20 * US, ns2020: 44 },
  { operation: 'SSD random read', ns2010: null, ns2020: 16 * US },
  { operation: 'Read 1 MB in order from memory', ns2010: 250 * US, ns2020: 3 * US },
  { operation: 'Round trip in one data centre', ns2010: 500 * US, ns2020: 500 * US },
  { operation: 'Read 1 MB in order from SSD', ns2010: null, ns2020: 49 * US },
  { operation: 'Disk seek', ns2010: 10 * MS, ns2020: 2 * MS },
  { operation: 'Read 1 MB in order from the network', ns2010: 10 * MS, ns2020: null },
  { operation: 'Read 1 MB in order from disk', ns2010: 30 * MS, ns2020: 825 * US },
  { operation: 'Packet from California to the Netherlands and back', ns2010: 150 * MS, ns2020: 150 * MS },
];

/** "100 ns", "500 µs", "10 ms". */
export function formatLatency(ns: number): string {
  if (ns < US) return `${ns} ns`;
  if (ns < MS) return `${ns / US} µs`;
  return `${ns / MS} ms`;
}

/** The chart's right edge: 10⁹ ns = 1 s. */
export const LATENCY_DECADES = 9;

/** Where a time sits on the logarithmic axis from 1 ns to 1 s, in percent. */
export const latencyPosition = (ns: number) => (Math.log10(ns) / LATENCY_DECADES) * 100;

/** What one machine handles, as cautious starting points rather than limits. */
export const THROUGHPUT: { component: string; handles: string; note: string }[] = [
  { component: 'App server', handles: '1,000 requests/s', note: 'Typical API work; far more if it does little' },
  { component: 'SQL database, reads', handles: '10,000 QPS', note: 'Simple reads by index' },
  { component: 'SQL database, writes', handles: '1,000–5,000 QPS', note: 'One primary; beyond it, shard' },
  { component: 'Cassandra-style node', handles: '10,000 writes/s', note: 'Add nodes to scale writes' },
  { component: 'Redis node', handles: '100,000 operations/s', note: 'Memory usually runs out first' },
  { component: 'Kafka broker', handles: '100 MB/s and up', note: 'Sequential writes; scales with partitions' },
  { component: 'WebSocket server', handles: '100,000 connections', note: 'Mostly idle connections' },
  { component: '10 Gbps network card', handles: '1.25 GB/s', note: 'Often the limit for media' },
];

/** Typical sizes of what gets stored or sent. */
export const SIZES: { item: string; size: string }[] = [
  { item: 'Character (ASCII)', size: '1 byte' },
  { item: 'Integer / long, timestamp', size: '4 / 8 bytes' },
  { item: 'UUID', size: '16 bytes (36 as text)' },
  { item: 'Short post with metadata', size: '1 KB' },
  { item: 'Thumbnail', size: '20 KB' },
  { item: 'Photo for the web', size: '200 KB' },
  { item: 'Original phone photo', size: '3 MB' },
  { item: '1 minute of audio', size: '1 MB' },
  { item: '1 minute of 1080p video', size: '40 MB (5 Mbps)' },
];

/** Allowed downtime for each target, over a day, a week, a month (a twelfth of a year) and a year of 365.25 days. */
export const AVAILABILITY: { target: string; day: string; week: string; month: string; year: string }[] = [
  { target: '99%', day: '14.4 min', week: '1.68 hours', month: '7.31 hours', year: '3.65 days' },
  { target: '99.9%', day: '1.44 min', week: '10.1 min', month: '43.8 min', year: '8.77 hours' },
  { target: '99.99%', day: '8.64 s', week: '1.01 min', month: '4.38 min', year: '52.6 min' },
  { target: '99.999%', day: '864 ms', week: '6.05 s', month: '26.3 s', year: '5.26 min' },
  { target: '99.9999%', day: '86.4 ms', week: '605 ms', month: '2.63 s', year: '31.6 s' },
];

/** An estimate from assumptions to conclusion. */
export interface Example {
  title: string;
  assumptions: string[];
  lines: { label: string; working: string; result: string }[];
  /** What the numbers mean for the design. */
  meaning: string;
}

/** The classic interview exercise. It divides by the exact 86,400 seconds, so its results match the ones usually quoted. */
export const TWITTER_EXAMPLE: Example = {
  title: 'Twitter: QPS and storage',
  assumptions: ['300 million monthly users, half of them active every day', '2 tweets per user a day',
    '1 tweet in 10 has media', 'A tweet is a 64-byte id, 140 bytes of text and, with media, 1 MB', 'Data is kept for 5 years'],
  lines: [
    { label: 'Daily active users', working: '300M × 50%', result: '150 million' },
    { label: 'Tweets QPS', working: '150M × 2 ÷ 24 hours ÷ 3,600 s', result: '~3,500 /s' },
    { label: 'Peak QPS', working: '3,500 × 2', result: '~7,000 /s' },
    { label: 'Media storage', working: '150M × 2 × 10% × 1 MB', result: '30 TB a day' },
    { label: 'Media for 5 years', working: '30 TB × 365 × 5', result: '~55 PB' },
    { label: 'Ids and text', working: '300M × 204 bytes', result: '~60 GB a day' },
  ],
  meaning: 'Media is 500 times bigger than text, so it decides the storage: object storage for media, a database for tweets. With the shortcuts you get 3,000 /s and 60 PB, which lead to the same design.',
};

/** A second estimate that adds what the first leaves out: reads, copies and bandwidth, using only the shortcuts. */
export const FEED_EXAMPLE: Example = {
  title: 'Going further: a social feed with reads and bandwidth',
  assumptions: ['200 million daily users', 'Each writes 2 posts and reads 50 a day', 'A post is 1 KB; 1 in 10 has a 200 KB photo',
    'Everything is kept for 5 years'],
  lines: [
    { label: 'Writes', working: '200M × 2 = 400M a day ÷ 10⁵', result: '4,000 /s' },
    { label: 'Reads', working: '200M × 50 = 10B a day ÷ 10⁵', result: '100,000 /s' },
    { label: 'Peak reads', working: '100,000 × 2', result: '200,000 /s' },
    { label: 'Text storage', working: '400M × 1 KB', result: '400 GB a day' },
    { label: 'Photo storage', working: '40M × 200 KB', result: '8 TB a day' },
    { label: '5 years, 3 copies', working: '8.4 TB × 2,000 × 3', result: '50 PB' },
    { label: 'Photo bandwidth', working: '100,000 × 1/10 × 200 KB', result: '2 GB/s (16 Gbps)' },
  ],
  meaning: 'Reads outnumber writes 25 to 1, so cache feeds and add read replicas. Photos are 95% of the bytes, so keep them in object storage behind a CDN and only their links in the database.',
};

/** Where the numbers and the method come from, and more to read. */
export const READING: { title: string; url: string }[] = [
  { title: 'ByteByteGo: Back-of-the-envelope estimation', url: 'https://bytebytego.com/courses/system-design-interview/back-of-the-envelope-estimation' },
  { title: 'Jeff Dean’s advice on choosing a design with estimates', url: 'http://highscalability.com/blog/2011/1/26/google-pro-tip-use-back-of-the-envelope-calculations-to-choo.html' },
  { title: 'Latency numbers by year (interactive)', url: 'https://colin-scott.github.io/personal_website/research/interactive_latency.html' },
  { title: 'System Design Primer', url: 'https://github.com/donnemartin/system-design-primer' },
  { title: 'Amazon Compute SLA', url: 'https://aws.amazon.com/compute/sla/' },
  { title: 'Google Compute Engine SLA', url: 'https://cloud.google.com/compute/sla' },
  { title: 'Azure SLA summary', url: 'https://azure.microsoft.com/en-us/support/legal/sla/summary/' },
];

/** The ten practice questions. Solutions use the page's shortcuts (10⁵ seconds a day, 2,000 days for 5 years). */
export const ESTIMATION_PRACTICE: PracticeQuestion[] = [
  {
    id: 'qps', title: 'Requests per second',
    question: 'An app has 100 million daily active users, and each makes 10 requests a day. What are the average and peak QPS?',
    solution: {
      answer: 'About 10,000 QPS on average, 20,000 at peak',
      steps: ['100M × 10 = 1 billion requests a day.', '10⁹ ÷ 10⁵ seconds = 10⁴ = 10,000 QPS.', 'Peak ≈ 2 × average = 20,000 QPS.'],
      takeaway: 'Dividing by 86,400 gives 11,574. The shortcut is about 15% low, which never changes a design.',
    },
  },
  {
    id: 'photo-storage', title: 'Photo storage',
    question: 'Users upload 50 million photos a day at 200 KB each. How much storage do you need for 5 years, with 3 copies of everything?',
    solution: {
      answer: 'About 60 PB',
      steps: ['50M × 200 KB = 10 TB a day.', '10 TB × 2,000 days = 20 PB for 5 years.', '× 3 copies = 60 PB.'],
      takeaway: 'Exact days (1,825) give 55 PB. Either way: object storage, not a database.',
    },
  },
  {
    id: 'key-length', title: 'Short link length',
    question: 'A URL shortener creates 100 million links a day and keeps them for 10 years. Codes use a–z, A–Z and 0–9. How many characters does a code need?',
    solution: {
      answer: '7 characters',
      steps: ['100M × 365 × 10 = 365 billion links.', '62 possible characters: 62⁶ ≈ 57 billion, too few.',
        '62⁷ ≈ 3.5 trillion, about ten times what is needed.'],
      takeaway: 'Remember 62⁶ ≈ 57 billion and 62⁷ ≈ 3.5 trillion.',
    },
  },
  {
    id: 'cache', title: 'Cache memory',
    question: 'A service answers 1 billion reads a day, 500 bytes each. You cache the busiest 20%. How much memory is that, and how many 64 GB cache servers?',
    solution: {
      answer: 'About 100 GB, so 2 servers, or 4 with a replica of each',
      steps: ['A day of reads: 10⁹ × 500 bytes = 500 GB.', '20% of that = 100 GB.', '100 ÷ 64 → 2 servers; one replica each makes 4.'],
      takeaway: 'This is an upper limit: popular items are read many times but stored once.',
    },
  },
  {
    id: 'streaming', title: 'Video bandwidth',
    question: 'One million people watch a live stream at 5 Mbps each. What is the total outgoing bandwidth, and how many servers with 10 Gbps network cards would it take?',
    solution: {
      answer: '5 Tbps (about 625 GB/s), so at least 500 servers',
      steps: ['10⁶ × 5 Mbps = 5 × 10⁶ Mbps = 5 Tbps.', '÷ 8 = 625 GB/s.', '5 Tbps ÷ 10 Gbps = 500 servers with every card full; about 700 at 70% load.'],
      takeaway: 'Watch bits and bytes: network speeds are in bits, storage is in bytes. This is why video goes through a CDN.',
    },
  },
  {
    id: 'servers', title: 'Number of servers',
    question: 'Peak traffic is 50,000 requests a second. Each request takes 100 ms, and a server has 200 worker threads. How many servers do you need, running at about 70% load?',
    solution: {
      answer: 'About 36, so plan for 40',
      steps: ['One thread handles 1 ÷ 0.1 s = 10 requests a second.', 'One server: 200 × 10 = 2,000 requests a second.',
        '50,000 ÷ 2,000 = 25 servers at full load.', '25 ÷ 0.7 ≈ 36, rounded up for failures.'],
      takeaway: 'Check it the other way: 50,000 × 0.1 s = 5,000 requests in flight, and 5,000 ÷ 200 = 25.',
    },
  },
  {
    id: 'connections', title: 'Chat connections',
    question: 'A chat app has 500 million daily users, and 10% are online at once. A server holds 100,000 WebSocket connections at 10 KB each. How many servers, and how much memory per server for connections?',
    solution: {
      answer: '500 servers, 1 GB of memory each',
      steps: ['10% of 500M = 50 million connections.', '50M ÷ 100,000 = 500 servers.', '100,000 × 10 KB = 1 GB per server.'],
      takeaway: 'For chat, size by connections open at once, not by requests per second.',
    },
  },
  {
    id: 'availability', title: 'Availability',
    question: 'A request needs two services, each 99.9% available. What is the overall availability and yearly downtime? What if instead you ran two copies of one such service, and either could answer?',
    solution: {
      answer: 'Both needed: 99.8%, about 17.5 hours a year. Either works: 99.9999%, about 30 seconds a year',
      steps: ['Both needed: 0.999 × 0.999 ≈ 0.998. 0.2% of 8,760 hours ≈ 17.5 hours.',
        'Either works: both must fail at once, 0.001 × 0.001 = 10⁻⁶.', '10⁻⁶ × 3 × 10⁷ seconds ≈ 30 seconds.'],
      takeaway: 'In a chain, add the downtimes. With copies, multiply the failure rates (if failures are independent).',
    },
  },
  {
    id: 'scan', title: 'Reading 1 TB',
    question: 'You need to read 1 TB in order. How long does it take from one hard disk, and from one SSD? How many SSD machines would do it in 10 seconds? Reading 1 MB takes 5 ms from hard disk and 0.5 ms from SSD.',
    solution: {
      answer: 'About 80 minutes from hard disk, 8 minutes from SSD, and 50 machines for 10 seconds',
      steps: ['1 TB = 10⁶ MB.', 'Hard disk: 10⁶ × 5 ms = 5,000 s ≈ 83 minutes.', 'SSD: 10⁶ × 0.5 ms = 500 s ≈ 8 minutes.',
        '500 s ÷ 10 s = 50 machines reading in parallel.'],
      takeaway: 'You can’t scan big data per request: index it, work it out in advance, or split it.',
    },
  },
  {
    id: 'latency-budget', title: 'Where the time goes',
    question: 'A user on another continent loads a page. The server makes 3 Redis reads, then 2 database reads by index, one after another. Roughly how long does it take, and what would you fix first?',
    solution: {
      answer: 'About 160 ms, nearly all of it distance',
      steps: ['Round trip between continents: 150 ms.', '3 Redis reads × 1 ms = 3 ms.', '2 database reads × 5 ms = 10 ms.',
        'Total ≈ 163 ms, before setting up the connection.', 'Serve them from a nearby region or a CDN; running the database reads in parallel saves only 5 ms.'],
      takeaway: 'Find the biggest term first and ignore the rest.',
    },
  },
];
