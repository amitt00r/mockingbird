/**
 * The icons of the whiteboard's Core tab (ComponentPanel), after its Basic shapes: our own vendor-neutral system design
 * icons by category, then well-known tools. The files are under public/whiteboard-core/ (README there); each is placed
 * like a cloud icon (image, an invisible box arrows bind to carrying `customData.component` = the name, and a label
 * the candidate can rename), so `outline()` in src/whiteboard.ts names it.
 */

export interface CoreIconCategory {
  category: string;
  /** Well-known products rather than generic components: listed after the generic categories, closed at first. */
  tools?: boolean;
  /** [name, file under public/whiteboard-core/] */
  icons: [string, string][];
}

export const CORE_ICONS: CoreIconCategory[] = [
  {
    category: 'Clients & users',
    icons: [
      ['User', 'clients-users/user.webp'],
      ['Users', 'clients-users/users.webp'],
      ['Admin', 'clients-users/admin.webp'],
      ['Web Browser', 'clients-users/web-browser.webp'],
      ['Mobile App', 'clients-users/mobile-app.webp'],
      ['Desktop App', 'clients-users/desktop-app.webp'],
      ['IoT Device', 'clients-users/iot-device.webp'],
      ['Partner System', 'clients-users/partner-system.webp'],
    ],
  },
  {
    category: 'Edge & networking',
    icons: [
      ['DNS', 'edge-networking/dns.webp'],
      ['CDN', 'edge-networking/cdn.webp'],
      ['Load Balancer', 'edge-networking/load-balancer.webp'],
      ['API Gateway', 'edge-networking/api-gateway.webp'],
      ['Reverse Proxy', 'edge-networking/reverse-proxy.webp'],
      ['Firewall / WAF', 'edge-networking/firewall-waf.webp'],
      ['Rate Limiter', 'edge-networking/rate-limiter.webp'],
      ['Internet', 'edge-networking/internet.webp'],
      ['Service Mesh', 'edge-networking/service-mesh.webp'],
    ],
  },
  {
    category: 'Compute',
    icons: [
      ['Service', 'compute/service.webp'],
      ['Service Group', 'compute/service-group.webp'],
      ['Server / VM', 'compute/server-vm.webp'],
      ['Container', 'compute/container.webp'],
      ['Kubernetes Cluster', 'compute/kubernetes-cluster.webp'],
      ['Serverless Function', 'compute/serverless-function.webp'],
      ['Worker', 'compute/worker.webp'],
      ['Worker Group', 'compute/worker-group.webp'],
      ['Scheduler / Cron', 'compute/scheduler-cron.webp'],
    ],
  },
  {
    category: 'Data stores',
    icons: [
      ['Relational DB', 'data-stores/relational-db.webp'],
      ['Document DB', 'data-stores/document-db.webp'],
      ['Key-Value Store', 'data-stores/key-value-store.webp'],
      ['Wide-Column DB', 'data-stores/wide-column-db.webp'],
      ['Graph DB', 'data-stores/graph-db.webp'],
      ['Time-Series DB', 'data-stores/time-series-db.webp'],
      ['Cache', 'data-stores/cache.webp'],
      ['Object Storage', 'data-stores/object-storage.webp'],
      ['File Storage', 'data-stores/file-storage.webp'],
      ['Search Index', 'data-stores/search-index.webp'],
      ['Vector DB', 'data-stores/vector-db.webp'],
      ['Data Warehouse', 'data-stores/data-warehouse.webp'],
      ['Data Lake', 'data-stores/data-lake.webp'],
    ],
  },
  {
    category: 'Messaging & streaming',
    icons: [
      ['Message Queue', 'messaging-streaming/message-queue.webp'],
      ['Pub/Sub Topic', 'messaging-streaming/pub-sub-topic.webp'],
      ['Event Stream', 'messaging-streaming/event-stream.webp'],
      ['Event Bus', 'messaging-streaming/event-bus.webp'],
      ['Dead Letter Queue', 'messaging-streaming/dead-letter-queue.webp'],
      ['Webhook', 'messaging-streaming/webhook.webp'],
    ],
  },
  {
    category: 'Processing & analytics',
    icons: [
      ['Stream Processor', 'processing-analytics/stream-processor.webp'],
      ['Batch Job', 'processing-analytics/batch-job.webp'],
      ['ETL Pipeline', 'processing-analytics/etl-pipeline.webp'],
      ['Analytics', 'processing-analytics/analytics.webp'],
      ['ML Model', 'processing-analytics/ml-model.webp'],
      ['Recommendation Engine', 'processing-analytics/recommendation-engine.webp'],
    ],
  },
  {
    category: 'Security & identity',
    icons: [
      ['Auth Service', 'security-identity/auth-service.webp'],
      ['Identity Provider', 'security-identity/identity-provider.webp'],
      ['Secrets Manager', 'security-identity/secrets-manager.webp'],
      ['Key Management', 'security-identity/key-management.webp'],
      ['Access Control', 'security-identity/access-control.webp'],
    ],
  },
  {
    category: 'Operations',
    icons: [
      ['Monitoring', 'operations/monitoring.webp'],
      ['Logging', 'operations/logging.webp'],
      ['Tracing', 'operations/tracing.webp'],
      ['Alerting', 'operations/alerting.webp'],
      ['Config Service', 'operations/config-service.webp'],
      ['Service Discovery', 'operations/service-discovery.webp'],
      ['Coordination Service', 'operations/coordination-service.webp'],
      ['CI/CD Pipeline', 'operations/ci-cd-pipeline.webp'],
    ],
  },
  {
    category: 'External services',
    icons: [
      ['Email Service', 'external-services/email-service.webp'],
      ['SMS Gateway', 'external-services/sms-gateway.webp'],
      ['Push Notifications', 'external-services/push-notifications.webp'],
      ['Payment Gateway', 'external-services/payment-gateway.webp'],
      ['Maps / Geo', 'external-services/maps-geo.webp'],
      ['Media Transcoder', 'external-services/media-transcoder.webp'],
      ['Third-party API', 'external-services/third-party-api.webp'],
    ],
  },
  {
    category: 'Tools \u00b7 Databases & search',
    tools: true,
    icons: [
      ['Redis', 'tools-databases-search/redis.webp'],
      ['Memcached', 'tools-databases-search/memcached.webp'],
      ['MySQL', 'tools-databases-search/mysql.webp'],
      ['PostgreSQL', 'tools-databases-search/postgresql.webp'],
      ['MongoDB', 'tools-databases-search/mongodb.webp'],
      ['Apache Cassandra', 'tools-databases-search/apache-cassandra.webp'],
      ['Neo4j', 'tools-databases-search/neo4j.webp'],
      ['ClickHouse', 'tools-databases-search/clickhouse.webp'],
      ['Elasticsearch', 'tools-databases-search/elasticsearch.webp'],
      ['Apache Lucene', 'tools-databases-search/apache-lucene.webp'],
    ],
  },
  {
    category: 'Tools \u00b7 Streaming & processing',
    tools: true,
    icons: [
      ['Apache Kafka', 'tools-streaming-processing/apache-kafka.webp'],
      ['RabbitMQ', 'tools-streaming-processing/rabbitmq.webp'],
      ['Apache ZooKeeper', 'tools-streaming-processing/apache-zookeeper.webp'],
      ['Apache Spark', 'tools-streaming-processing/apache-spark.webp'],
      ['Apache Flink', 'tools-streaming-processing/apache-flink.webp'],
      ['Apache Hadoop', 'tools-streaming-processing/apache-hadoop.webp'],
      ['Apache Storm', 'tools-streaming-processing/apache-storm.webp'],
      ['Apache Airflow', 'tools-streaming-processing/apache-airflow.webp'],
    ],
  },
  {
    category: 'Tools \u00b7 Infrastructure',
    tools: true,
    icons: [
      ['Nginx', 'tools-infrastructure/nginx.webp'],
      ['HAProxy', 'tools-infrastructure/haproxy.webp'],
      ['Docker', 'tools-infrastructure/docker.webp'],
      ['Kubernetes', 'tools-infrastructure/kubernetes.webp'],
      ['Consul', 'tools-infrastructure/consul.webp'],
      ['HashiCorp Vault', 'tools-infrastructure/hashicorp-vault.webp'],
      ['Cloudflare', 'tools-infrastructure/cloudflare.webp'],
    ],
  },
  {
    category: 'Tools \u00b7 DevOps & observability',
    tools: true,
    icons: [
      ['Prometheus', 'tools-devops-observability/prometheus.webp'],
      ['Grafana', 'tools-devops-observability/grafana.webp'],
      ['Jenkins', 'tools-devops-observability/jenkins.webp'],
      ['GitHub', 'tools-devops-observability/github.webp'],
    ],
  },
  {
    category: 'Tools \u00b7 SaaS APIs',
    tools: true,
    icons: [
      ['Stripe', 'tools-saas-apis/stripe.webp'],
      ['Twilio', 'tools-saas-apis/twilio.webp'],
    ],
  },
];
