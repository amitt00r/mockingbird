#!/usr/bin/env python3
"""
Imports the official AWS, Azure and Google Cloud architecture icons into the whiteboard's component panel.

Download and unzip them first (all permit use in architecture diagrams; see public/whiteboard-icons/README.md):
  AWS:   https://aws.amazon.com/architecture/icons/  ("Icon package" zip)
  Azure: https://learn.microsoft.com/azure/architecture/icons/  (Azure_Public_Service_Icons_V*.zip)
  GCP:   https://cloud.google.com/icons  (core-products-icons.zip and google-cloud-legacy-icons.zip)

  python3 -I scripts/import-cloud-icons.py --download
  python3 -I scripts/import-cloud-icons.py [--all] [--aws DIR] [--azure DIR] [--gcp-core DIR] [--gcp-legacy DIR]
  python3 -I scripts/import-cloud-icons.py --prune

--download fetches the current packages from the vendors' own sites (the zip links are read from their icons pages,
so new releases are picked up) into frontend/.cache/cloud-icons/ and imports them; --if-missing skips everything when
icons are already installed (the start scripts and the Docker build use both).

By default only the curated, most-used services below are kept, filed under the same plain categories for every
provider, so the tabs stay short; --all keeps every icon under the packages' own categories. A provider not named
keeps what is installed. --prune applies the curated lists to the icons already installed (no packages needed).

Copies one SVG per icon to public/whiteboard-icons/{aws,azure,gcp}/ and writes public/whiteboard-icons/index.json:
[{provider, category, name, file}], which the component panel loads at runtime. All of it is git-ignored: the
icons' licences allow diagrams, not redistribution, so everyone imports their own copy.
"""
import argparse
import json
import re
import shutil
import sys
import urllib.request
import zipfile
from pathlib import Path

FRONTEND = Path(__file__).resolve().parent.parent
OUT = FRONTEND / 'public' / 'whiteboard-icons'
MANIFEST = OUT / 'index.json'

# The most-used services, by category. An entry is the icon's name in the package, or (shown name, package name).
# GCP package names are 'core:<product folder>' or 'legacy:<folder>'; core (current style) is preferred.
CURATED = {
    'AWS': {
        'Compute': ['Amazon EC2', 'Amazon EC2 Auto Scaling', 'AWS Lambda', 'Amazon Elastic Container Service',
                    'Amazon Elastic Kubernetes Service', 'AWS Fargate', 'AWS Elastic Beanstalk', 'AWS Batch',
                    'Amazon Elastic Container Registry'],
        'Storage': [('Amazon S3', 'Amazon Simple Storage Service'), ('Amazon S3 Glacier', 'Amazon Simple Storage Service Glacier'),
                    'Amazon Elastic Block Store', 'Amazon EFS', 'AWS Backup'],
        'Databases': ['Amazon RDS', 'Amazon Aurora', 'Amazon DynamoDB', 'Amazon ElastiCache', 'Amazon MemoryDB',
                      'Amazon DocumentDB', 'Amazon Neptune', 'Amazon Keyspaces', 'Amazon Timestream'],
        'Analytics': ['Amazon Redshift', 'Amazon Athena', 'AWS Glue', 'Amazon EMR', 'Amazon Kinesis Data Streams',
                      'Amazon Data Firehose', ('Amazon MSK', 'Amazon Managed Streaming for Apache Kafka'),
                      'Amazon OpenSearch Service'],
        'Integration': [('Amazon SQS', 'Amazon Simple Queue Service'), ('Amazon SNS', 'Amazon Simple Notification Service'),
                        'Amazon EventBridge', 'AWS Step Functions', 'Amazon MQ', 'AWS AppSync'],
        'Networking': [('Amazon VPC', 'Amazon Virtual Private Cloud'), 'Amazon CloudFront', 'Amazon Route 53',
                       'Elastic Load Balancing', ('Application Load Balancer', 'Elastic Load Balancing Application Load Balancer'),
                       ('Network Load Balancer', 'Elastic Load Balancing Network Load Balancer'), 'Amazon API Gateway',
                       'AWS Global Accelerator', 'AWS Direct Connect', 'AWS Transit Gateway',
                       ('NAT Gateway', 'Amazon VPC NAT Gateway'), ('Internet Gateway', 'Amazon VPC Internet Gateway')],
        'Security & identity': [('AWS IAM', 'AWS Identity and Access Management'), 'Amazon Cognito',
                                ('AWS KMS', 'AWS Key Management Service'), 'AWS Secrets Manager', 'AWS WAF', 'AWS Shield',
                                'AWS Certificate Manager'],
        'Management & monitoring': ['Amazon CloudWatch', 'AWS CloudTrail', ('AWS X-Ray', 'AWS X Ray'), 'AWS CloudFormation',
                                    'AWS Systems Manager'],
        'AI & ML': [('Amazon SageMaker', 'Amazon SageMaker AI'), 'Amazon Bedrock', 'Amazon Rekognition'],
        'Communication & media': [('Amazon SES', 'Amazon Simple Email Service'), 'Amazon Pinpoint', 'AWS Elemental MediaConvert'],
        'Groups': ['AWS Cloud', 'Region', ('VPC', 'Virtual private cloud VPC'), 'Public subnet', 'Private subnet',
                   'Auto Scaling group'],
    },
    'Azure': {
        'Compute': [('Virtual Machines', 'Virtual Machine'), 'VM Scale Sets', ('Functions', 'Function Apps'), ('App Service', 'App Services'),
                    ('Kubernetes Service (AKS)', 'Kubernetes Services'), ('Container Apps', 'Container Apps Environments'),
                    'Container Instances', ('Batch', 'Batch Accounts'), ('Container Registry', 'Container Registries')],
        'Storage': ['Storage Accounts', ('Blob Storage', 'Storage Container'), ('Files', 'Storage Azure Files'),
                    ('Queue Storage', 'Storage Queue'), ('Managed Disks', 'Disks'), ('Data Lake Storage', 'Data Lake Storage Gen1')],
        'Databases': ['SQL Database', 'SQL Managed Instance', 'Azure Cosmos DB', ('Cache for Redis', 'Cache Redis'),
                      'Azure Managed Redis', ('Database for PostgreSQL', 'Azure Database PostgreSQL Server'),
                      ('Database for MySQL', 'Azure Database MySQL Server')],
        'Analytics': ['Azure Synapse Analytics', 'Azure Databricks', ('Data Factory', 'Data Factories'),
                      ('Stream Analytics', 'Stream Analytics Jobs'), 'Event Hubs'],
        'Integration': ['Azure Service Bus', ('Event Grid', 'Event Grid Topics'), 'Logic Apps',
                        ('API Management', 'API Management Services'), ('SignalR Service', 'SignalR'), 'Notification Hubs'],
        'Networking': ['Virtual Networks', 'Load Balancers', 'Application Gateways', ('Front Door', 'Front Door and CDN Profiles'),
                       ('DNS', 'DNS Zones'), ('Traffic Manager', 'Traffic Manager Profiles'), ('Firewall', 'Firewalls'),
                       ('ExpressRoute', 'ExpressRoute Circuits'), ('NAT Gateway', 'NAT'), ('VPN Gateway', 'Virtual Network Gateways'),
                       ('Bastion', 'Bastions')],
        'Security & identity': [('Key Vault', 'Key Vaults'), 'Microsoft Defender for Cloud', ('Entra ID Protection', 'Entra ID Protection'),
                                ('Managed Identities', 'Entra Managed Identities'),
                                ('Web Application Firewall', 'Web Application Firewall Policies(WAF)')],
        'Management & monitoring': [('Monitor', 'Monitor'), 'Application Insights', ('Log Analytics', 'Log Analytics Workspaces')],
        'AI & ML': ['Azure OpenAI', ('AI Search', 'Cognitive Search'), ('Machine Learning', 'Machine Learning'),
                    ('AI Services', 'Cognitive Services'), ('AI Foundry', 'AI Studio')],
        'Groups': ['Subscriptions', 'Resource Groups', 'Management Groups'],
    },
    'GCP': {
        'Compute': [('Compute Engine', 'core:Compute Engine'), ('Cloud Run', 'core:Cloud Run'),
                    ('Cloud Run functions', 'legacy:cloud_functions'), ('Google Kubernetes Engine', 'core:GKE'),
                    ('App Engine', 'legacy:app_engine'), ('Batch', 'legacy:batch')],
        'Storage': [('Cloud Storage', 'core:Cloud Storage'), ('Persistent Disk', 'legacy:persistent_disk'),
                    ('Filestore', 'legacy:filestore')],
        'Databases': [('Cloud SQL', 'core:Cloud SQL'), ('AlloyDB', 'core:AlloyDB'), ('Spanner', 'core:Cloud Spanner'),
                      ('Firestore', 'legacy:firestore'), ('Bigtable', 'legacy:bigtable'), ('Memorystore', 'legacy:memorystore')],
        'Analytics': [('BigQuery', 'core:BigQuery'), ('Looker', 'core:Looker'), ('Dataflow', 'legacy:dataflow'),
                      ('Dataproc', 'legacy:dataproc'), ('Cloud Composer', 'legacy:cloud_composer'),
                      ('Datastream', 'legacy:datastream'), ('Dataplex', 'legacy:dataplex')],
        'Integration': [('Pub/Sub', 'legacy:pubsub'), ('Eventarc', 'legacy:eventarc'), ('Cloud Tasks', 'legacy:cloud_tasks'),
                        ('Cloud Scheduler', 'legacy:cloud_scheduler'), ('Workflows', 'legacy:workflows'),
                        ('Apigee', 'core:Apigee'), ('API Gateway', 'legacy:cloud_api_gateway')],
        'Networking': [('Virtual Private Cloud', 'legacy:virtual_private_cloud'), ('Cloud Load Balancing', 'legacy:cloud_load_balancing'),
                       ('Cloud CDN', 'legacy:cloud_cdn'), ('Cloud DNS', 'legacy:cloud_dns'), ('Cloud NAT', 'legacy:cloud_nat'),
                       ('Cloud Armor', 'legacy:cloud_armor'), ('Cloud Interconnect', 'legacy:cloud_interconnect'),
                       ('Cloud VPN', 'legacy:cloud_vpn')],
        'Security & identity': [('IAM', 'legacy:identity_and_access_management'), ('Secret Manager', 'legacy:secret_manager'),
                                ('Cloud KMS', 'legacy:key_management_service'), ('Identity Platform', 'legacy:identity_platform'),
                                ('Identity-Aware Proxy', 'legacy:identity-aware_proxy'),
                                ('Security Command Center', 'core:Security Command Center')],
        'Management & monitoring': [('Cloud Monitoring', 'legacy:cloud_monitoring'), ('Cloud Logging', 'legacy:cloud_logging'),
                                    ('Cloud Trace', 'legacy:trace'), ('Cloud Build', 'legacy:cloud_build'),
                                    ('Artifact Registry', 'legacy:artifact_registry'), ('Cloud Deploy', 'legacy:cloud_deploy')],
        'AI & ML': [('Vertex AI', 'core:Vertex AI'), ('Document AI', 'legacy:document_ai'), ('Vision AI', 'legacy:cloud_vision_api'),
                    ('Speech-to-Text', 'legacy:speech-to-text'), ('Translation AI', 'legacy:cloud_translation_api'),
                    ('Dialogflow', 'legacy:dialogflow')],
    },
}

CACHE = FRONTEND / '.cache' / 'cloud-icons'
USER_AGENT = 'Mozilla/5.0 (compatible; cloud-icon-import)'
# Where each package is linked from, the pattern of its zip link there, and a known link if the page changes.
PACKAGES = {
    'aws': ('https://aws.amazon.com/architecture/icons/', r'https://[^"\' ]+/Icon-package_[^"\' ]+\.zip',
            'https://d1.awsstatic.com/onedam/marketing-channels/website/public/shared/architecture-icon-release/'
            'Icon-package_07312026.5846e92413caa21490223536cc97f1269e44fa92.zip'),
    'azure': ('https://learn.microsoft.com/azure/architecture/icons/',
              r'https://[^"\' ]+/Azure_Public_Service_Icons_V\d+\.zip',
              'https://arch-center.azureedge.net/icons/Azure_Public_Service_Icons_V25.zip'),
    'gcp-core': ('https://cloud.google.com/icons', r'https://[^"\' ]+/core-products-icons\.zip',
                 'https://services.google.com/fh/files/misc/core-products-icons.zip'),
    'gcp-legacy': ('https://cloud.google.com/icons', r'https://[^"\' ]+/google-cloud-legacy-icons\.zip',
                   'https://services.google.com/fh/files/misc/google-cloud-legacy-icons.zip'),
}

# The packages' folder names, made readable where hyphens or lower case lose meaning (--all only).
AWS_CATEGORIES = {
    'Networking-Content-Delivery': 'Networking & Content Delivery',
    'Security-Identity': 'Security, Identity & Compliance',
    'Migration-Modernization': 'Migration & Modernization',
    'Front-End-Web-Mobile': 'Front-End Web & Mobile',
    'Management-Tools': 'Management & Governance',
    'Internet-of-Things': 'Internet of Things',
    # Resource icon folders spell some categories differently.
    'IoT': 'Internet of Things',
    'Management-Governance': 'Management & Governance',
}
AZURE_CATEGORIES = {'devops': 'DevOps', 'iot': 'IoT', 'menu': 'General', 'new icons': 'New'}
SMALL_WORDS = {'and', 'of', 'for', 'to', 'on', 'in', 'the'}
UPPER = {'ai', 'api', 'sql', 'cdn', 'dns', 'nat', 'vpn', 'gpu', 'tpu', 'iot', 'ids', 'hsm', 'ekm'}


def title(s: str) -> str:
    words = s.split()
    return ' '.join(w.upper() if w.lower() in UPPER else w if (i and w in SMALL_WORDS) else w[:1].upper() + w[1:]
                    for i, w in enumerate(words))


def slug(s: str) -> str:
    return re.sub(r'[^a-z0-9]+', '-', s.lower()).strip('-')


def first(root: Path, pattern: str) -> Path:
    found = sorted(root.glob(pattern))
    if not found:
        sys.exit(f'Nothing matches {pattern} under {root}: is this the unzipped package?')
    return found[0]


def aws(root: Path) -> list:
    """(category, name, svg) for every icon, under the package's categories."""
    icons = []
    services = first(root, 'Architecture-Service-Icons_*')
    for svg in sorted(services.glob('Arch_*/48/*.svg')):
        category = svg.parent.parent.name.removeprefix('Arch_')
        name = re.sub(r'_48$', '', svg.stem.removeprefix('Arch_')).replace('-', ' ')
        icons.append((AWS_CATEGORIES.get(category, category.replace('-', ' ')), name, svg))
    resources = first(root, 'Resource-Icons_*')
    for svg in sorted(resources.glob('Res_*/*.svg')):
        if 'Dark' in svg.stem:
            continue
        category = svg.parent.name.removeprefix('Res_')
        # Res_Amazon-EC2_Elastic-IP-Address_48 → "Amazon EC2 Elastic IP Address"
        name = re.sub(r'_(48|Light)$', '', re.sub(r'_48(_Light)?$', '', svg.stem.removeprefix('Res_')))
        name = re.sub(r'\s+', ' ', name.replace('_', ' ').replace('-', ' ')).strip()
        icons.append((AWS_CATEGORIES.get(category, category.replace('-', ' ')), name, svg))
    groups = first(root, 'Architecture-Group-Icons_*')
    for svg in sorted(groups.glob('*_32.svg')):
        icons.append(('Groups', svg.stem.removesuffix('_32').replace('-', ' '), svg))
    return icons


def azure(root: Path) -> list:
    icons, seen = [], set()
    base = first(root, '**/Icons')
    for svg in sorted(base.glob('*/*.svg')):
        # 00195-icon-service-Maintenance-Configuration → "Maintenance Configuration"
        name = re.sub(r'^\d+-icon-service-', '', svg.stem).replace('-', ' ').strip()
        if name.lower() in seen:  # Some icons are filed under several categories: keep the first.
            continue
        seen.add(name.lower())
        folder = svg.parent.name
        icons.append((AZURE_CATEGORIES.get(folder, title(folder)), name, svg))
    return icons


def gcp(core: Path | None, legacy: Path | None) -> list:
    """Named 'core:<product>' / 'legacy:<folder>' so the curated list can pick a style; --all shows readable names."""
    icons = []
    if core:
        for product in sorted(first(core, '**/Unique Icons').iterdir()):
            svgs = sorted((product / 'SVG').glob('*.svg')) if product.is_dir() else []
            if svgs:
                icons.append(('Products', f'core:{product.name}', svgs[0]))
    if legacy:
        for folder in sorted(p for p in legacy.iterdir() if p.is_dir()):
            svg = folder / f'{folder.name}.svg'
            if svg.exists():
                icons.append(('All products', f'legacy:{folder.name}', svg))
    return icons


def curate(provider: str, icons: list) -> list:
    """Keeps the curated icons, renamed and filed under the curated categories, in the curated order."""
    by_name = {name.lower(): svg for _, name, svg in icons}
    out = []
    for category, entries in CURATED[provider].items():
        for entry in entries:
            shown, source = (entry, entry) if isinstance(entry, str) else entry
            svg = by_name.get(source.lower())
            if svg is None:
                print(f'  {provider}: no icon named "{source}" in the package, skipped', file=sys.stderr)
                continue
            out.append((category, shown, svg))
    return out


def readable(provider: str, icons: list) -> list:
    """--all for GCP: drop the core:/legacy: prefixes, preferring core where both exist."""
    if provider != 'GCP':
        return icons
    core = {name.removeprefix('core:').lower() for _, name, _ in icons if name.startswith('core:')}
    out = []
    for category, name, svg in icons:
        if name.startswith('core:'):
            out.append(('Products', name.removeprefix('core:'), svg))
        else:
            shown = title(name.removeprefix('legacy:').replace('_', ' '))
            if shown.lower() not in core:
                out.append(('All products', shown, svg))
    return out


def write(provider: str, icons: list, manifest: list):
    """Replaces the provider's icons on disk and in the manifest; the files are copied from `icons` first."""
    folder = provider.lower()
    staged = []
    for category, name, svg in icons:
        staged.append((category, name, svg.read_bytes()))
    shutil.rmtree(OUT / folder, ignore_errors=True)
    manifest[:] = [m for m in manifest if m['provider'] != provider]
    used = set()
    for category, name, data in staged:
        file = f'{folder}/{slug(category)}/{slug(name)}.svg'
        if file in used:
            continue
        used.add(file)
        (OUT / file).parent.mkdir(parents=True, exist_ok=True)
        (OUT / file).write_bytes(data)
        manifest.append({'provider': provider, 'category': category, 'name': name, 'file': file})
    print(f'{provider}: {len(used)} icons in {len({c for c, _, _ in staged})} categories')


def fetch(url: str) -> bytes:
    request = urllib.request.Request(url, headers={'User-Agent': USER_AGENT})
    with urllib.request.urlopen(request, timeout=120) as response:
        return response.read()


def download(name: str) -> Path:
    """Downloads and unzips one package into its own fresh folder under CACHE; returns that folder."""
    page, pattern, fallback = PACKAGES[name]
    try:
        found = re.findall(pattern, fetch(page).decode('utf-8', 'replace'))
        url = sorted(set(found))[-1] if found else fallback  # Azure: the highest version listed
    except OSError:
        url = fallback
    print(f'Downloading {name} icons from {url}')
    data = fetch(url)
    target = CACHE / name
    shutil.rmtree(target, ignore_errors=True)
    target.mkdir(parents=True)
    archive = target.with_suffix('.zip')
    archive.write_bytes(data)
    with zipfile.ZipFile(archive) as z:
        z.extractall(target)  # zipfile drops absolute paths and '..' parts
    archive.unlink()
    # Some packages hold the icons in a nested zip.
    for inner in list(target.rglob('*.zip')):
        with zipfile.ZipFile(inner) as z:
            z.extractall(inner.with_suffix(''))
    return target


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--aws', type=Path)
    parser.add_argument('--azure', type=Path)
    parser.add_argument('--gcp-core', type=Path)
    parser.add_argument('--gcp-legacy', type=Path)
    parser.add_argument('--all', action='store_true', help='keep every icon, not just the curated services')
    parser.add_argument('--prune', action='store_true', help='apply the curated lists to the installed icons')
    parser.add_argument('--download', action='store_true', help="download every package from the vendors' sites")
    parser.add_argument('--if-missing', action='store_true', help='do nothing when icons are already installed')
    args = parser.parse_args()
    if not (args.download or args.prune or args.aws or args.azure or args.gcp_core or args.gcp_legacy):
        parser.error('name at least one package, or --download or --prune')
    if args.if_missing and MANIFEST.exists() and json.loads(MANIFEST.read_text()):
        return
    if args.download:
        failed = []
        for name in PACKAGES:
            try:
                setattr(args, name.replace('-', '_'), download(name))
            except (OSError, zipfile.BadZipFile) as e:
                failed.append(name)
                print(f'  Could not download the {name} icons: {e}', file=sys.stderr)
        if len(failed) == len(PACKAGES):
            sys.exit('No icon package could be downloaded; the cloud tabs stay empty.')

    manifest = json.loads(MANIFEST.read_text()) if MANIFEST.exists() else []
    sources = {}
    if args.prune:
        # The installed icons under their current names (curated names map back through CURATED's package names).
        for provider in ('AWS', 'Azure', 'GCP'):
            mine = [(m['category'], m['name'], OUT / m['file']) for m in manifest if m['provider'] == provider]
            if mine:
                shown = {(e if isinstance(e, str) else e[0]).lower(): (e if isinstance(e, str) else e[1])
                         for entries in CURATED[provider].values() for e in entries}
                sources[provider] = [(c, n, p) for c, n, p in mine] + \
                    [(c, shown[n.lower()], p) for c, n, p in mine if n.lower() in shown]
    if args.aws:
        sources['AWS'] = aws(args.aws)
    if args.azure:
        sources['Azure'] = azure(args.azure)
    if args.gcp_core or args.gcp_legacy:
        sources['GCP'] = gcp(args.gcp_core, args.gcp_legacy)

    for provider, icons in sources.items():
        write(provider, readable(provider, icons) if args.all else curate(provider, icons), manifest)
    order = {'AWS': 0, 'Azure': 1, 'GCP': 2}
    manifest.sort(key=lambda m: order[m['provider']])  # stable: categories keep their order within a provider
    MANIFEST.write_text(json.dumps(manifest, indent=0, ensure_ascii=False) + '\n')


if __name__ == '__main__':
    main()
