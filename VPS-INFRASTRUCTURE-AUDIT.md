# VPS infrastructure audit and optimization plan

**25 November 2026 · Hetzner VPS · Read-only SSH inspection**

The VPS has enough CPU capacity for the workloads observed. The strongest reasons to act are the Docker-published administration and database ports, the world-writable Dokploy configuration directory, and the lack of a verified recovery path for Metin2 before the pending kernel reboot. The strongest resource opportunities are reducing journal growth and testing whether the second Metin2 channel is needed. Retained history shows real memory pressure in September, while the November baseline supports measuring deployments and Java memory before imposing limits.

SSH inspection ran as the authorized root account. Evidence below uses allowlisted configuration fields, counters, metadata-only database queries, and excerpts with identifiers omitted. No server configuration, software, application data, processes, backups, or snapshots were changed. Internet reachability, Cloudflare account settings, Hetzner account settings, and off-site recovery require independent confirmation. Historical CPU figures are ten-minute averages, and the live sample cannot characterize a 10–20-player session.

## Infrastructure inventory and architecture

```text
Cloudflare DNS and frontend hosting (operator-provided; settings unverified)
       │ HTTPS to the origin for configured routes
       ▼
Hetzner KVM VPS ── TCP 80/443 ── Traefik ── shared Docker Swarm overlay
       │                               ├── two Spring Boot services
       │                               └── Dokploy control panel route
       ├── TCP 3000 ── Docker host publication ── Dokploy
       │     └── private PostgreSQL 16 and Redis 7 on overlay
       ├── TCP 19331 ── Docker host publication ── application PostgreSQL 15
       ├── TCP 22 / UDP 51820 ── OpenSSH / WireGuard
       ├── game ports ── native Metin2 auth, seven game cores, native DB process
       │     └── native DB process ── loopback:3306 ── MariaDB bridge container
       └── Alloy ── Docker log stream ── Grafana Cloud Loki
```

| Layer | Verified inventory |
|---|---|
| Host | Ubuntu 24.04.1 LTS, x86-64, AMD EPYC Rome under KVM, 3 vCPUs, 3,819 MiB RAM, 4,095 MiB file-backed swap. Root disk is approximately 38 GiB ext4 and EFI is separate. `/` had 14 GiB available and 13% inode utilization. No separate data disk appeared in `lsblk`. Boot age approximately 470 days. |
| Docker | Engine 26.0.2, containerd package 1.7.22, `overlay2`, cgroup v2 via systemd. One ready Swarm manager and leader, eight service definitions, seven desired Swarm tasks and one scaled-to-zero legacy application service. A standalone MariaDB container brings the running total to eight. No standby node or off-host replica was verified. Swarm retains five tasks per service and autolock is off. |
| Networks | Attachable non-internal Dokploy overlay containing the platform, applications and PostgreSQL services. Default bridge serves MariaDB. Swarm ingress and `docker_gwbridge` also exist. WireGuard is enabled and active with two configured peers. |
| Persistent Docker data | Six named volumes, five attached. Approximate allocated sizes are MariaDB 360 MiB, application PostgreSQL 86 MiB, Dokploy PostgreSQL 66 MiB, Dokploy registry configuration 2 MiB, Redis 1 MiB, and an unattached pgAdmin volume under 1 MiB. Docker volume sizes include engine files and differ from SQL-level data sizes. |
| Host data and access | `/opt/aural` is an approximately 462 MiB Git checkout associated with all nine live game processes. `/opt/metin2` is roughly 698 MiB with no current process executable or working directory under it. Its role in the wider game setup is unverified. `/etc/dokploy` is roughly 30 MiB and holds control-plane files and deployment evidence. Remote editor files under root occupy about 3.3 GiB and one editor process was active. SSH, WireGuard, QEMU guest agent, rsyslog, Docker/containerd, Alloy, cron, atd and multipathd were also present. |
| Recovery boundary | All identified live application and control-plane storage is on the same VPS. Named Docker volumes persist across task replacement and share the host disk’s failure boundary. |

## Performance and capacity

| Signal | Live or recent evidence | Interpretation |
|---|---|---|
| CPU | Load around `0.01 / 0.05 / 0.03` at collection. Across 1,071 sysstat samples from 18–25 Nov, host non-idle CPU median 1.80%, p95 2.39%, maximum 29.13%. One-minute load p95 0.19, maximum 1.82. Reported steal rounded to 0.00% throughout. | Headroom in sampled periods. Short bursts and per-thread saturation can be missed by ten-minute averages. No evidence to justify a larger plan or tighter host CPU tuning. |
| RAM and swap | 1,010 MiB `MemAvailable` and 2,103 MiB swap occupied in the first snapshot. Memory PSI `some` and `full` were both 0.00 at 10/60/300 seconds. The short `vmstat` showed no swap-outs, several brief swap-ins up to 3,760 KiB/s, then mostly near-zero activity. Available RAM across 1,214 retained intervals, including 17 Nov, ranged from about 218 to 1,269 MiB, median 860 MiB. | Cold pages account for much of the swap footprint. There is occasional paging and a limited margin for concurrent starts. Sustained live thrashing was absent from the sample. |
| Historical pressure | Two global OOM kills at 20:26 and 20:27 UTC on 21 Sep. Both victims were `java` in Docker scopes, with 692,592 and 632,188 KiB anonymous RSS. Recent swap-in p95 3.39 pages/s and maximum 326.39, with swap-out p95 1.50 pages/s and maximum 367.52. The retained kernel journal begins 7 Dec 2025, after the boot date. | The system experienced host-level memory exhaustion. The evidence cannot attribute those events to deployment or to the original Metin2 CPU issue. Pages per second describe activity. The 2.1 GiB figure describes occupancy. |
| Storage and I/O | Root is 62% used. Live `iostat` showed up to 0.20% disk utilization in the displayed two-second intervals. Historical disk wait median 0.82 ms, p95 1.01 ms, maximum 3.72 ms. Host I/O-wait p95 0.03%, maximum 0.98%. Journal storage is about 3.7 GiB. | The disk has room today. Journal and editor files are the larger addressable disk consumers. A busy interval during the first inspection included audit activity and should not serve as a steady-state I/O baseline. |
| Network | `eth0` reported zero cumulative RX/TX errors or drops. Historical p95 ingress/egress was about 395/400 KiB/s, with maxima about 1,369/1,303 KiB/s. | No interface saturation is evident in the retained host samples. They do not establish client latency, retransmission by workload, or Internet path quality. |

### Largest resident workloads

| Workload | Measured memory | Notes |
|---|---:|---|
| Spring Boot standard service | About 570 MiB Docker working-set figure and 580 MiB JVM RSS | Java 21.0.13.1, 47–51 threads across samples, about 87 MiB process swap. |
| Spring Boot rewrite | About 384 MiB Docker figure and 367 MiB JVM RSS | Java 25.0.4, 40 threads, about 296 MiB process swap. |
| Native Metin2 | About 581 MiB proportional resident memory and 1,224 MiB proportional swap | Nine processes, independently measured via `smaps_rollup`. |
| Dokploy control plane | About 504 MiB for Dokploy itself, plus 62 MiB PostgreSQL and 2 MiB Redis | Traefik was about 36 MiB. Dokploy is a material fixed cost on this plan. |
| Alloy and Docker Engine | About 187 MiB Alloy RSS in the host process snapshot and 90 MiB `dockerd` RSS | Alloy’s self metric reported about 71 MiB at a different moment or accounting basis. Use host RSS and cgroup series consistently when comparing future changes. |
| Application PostgreSQL and MariaDB | About 50 MiB and 12 MiB respectively in `docker stats` | MariaDB’s cgroup also held about 161 MiB in swap. This resident figure describes one idle-period snapshot. |

RSS, proportional memory, and Docker’s reported memory measure different things and should not be added into a host memory total. Cgroup reads showed `memory.max=max`, `cpu.max=max 100000`, and `pids.max=4540` for all eight containers. Current container cgroup OOM event counters were zero. Swarm resource reservations and limits are unset. Existing host and service FD settings had ample headroom in the sample, including 21 descriptors against 1,024 soft for one game core and 114 against 524,288 for Docker. Current evidence supports preserving the existing global kernel settings, including `vm.swappiness=10`.

## Workload findings

### Docker, Dokploy and deployment overhead

Both Spring services retain Git checkouts and Dockerfiles on the VPS. Recent Dokploy deployment logs contain both checkout and local image-build markers. The latest sampled build steps ran up to 16.9 seconds for the standard app and 29.1 seconds for the rewrite. These are individual step times. The two 24 Nov standard app deployments bracketed ten-minute intervals with 8.9% and 6.14% host non-idle CPU, and about 101 and 9 swap-out pages/s. Nearby intervals were around 2% non-idle with zero swap-outs. Those intervals show host-level effects around deployments. Per-process build peaks are still unmeasured. The local service images are about 309 MB and 404 MB. `docker system df` reported eight active images, 5.517 GB total, 78.81 MB reclaimable, and zero build cache at collection. Dokploy’s image alone is about 3.36 GB. The data supports moving build work off the host, with small cleanup savings today.

The apps use one replica and `start-first`, which can temporarily overlap two JVMs on one node. The standard app has a rollback-on-failure update policy. The rewrite pauses on failure. Both have a five-second Swarm update monitoring window. Only Dokploy had a Docker health check. Swarm tasks use policy `any` with a five-second restart delay, while standalone MariaDB uses `unless-stopped`. `live_restore` is off. The collected Docker logs used `json-file`, 10 MB and three files each. Their combined volume was around 46 MiB, led by the two PostgreSQL instances. A prune or broad log driver change has little demonstrated value.

### Java and Spring Boot

Both Java processes use Eclipse Adoptium with `-Xms512m -Xmx1024m -XX:+UseContainerSupport`. With no Docker memory ceiling they can size container-sensitive defaults against the host. A 1 GiB heap maximum does not bound total JVM memory. The retained Spring startup lines recorded 12.48 seconds for the standard app and 216.33 seconds for the rewrite from application start, with JVM process ages of 13.22 and 222.05 seconds. The rewrite’s retained startup reported Spring Boot 4.1.0. The cause of its slow start is unresolved. Both emitted Hikari startup/completion evidence. The matching Java 21 workspace Dockerfile uses the same flags, and its configuration defaults are Hikari maximum 20 and minimum idle 5. Runtime overrides, per-pool high-water marks, occupancy, wait times and configuration of the Java 25 service are unverified.

There were no explicit GC log startup flags or GC pause lines in the sampled log tails. Heap occupancy, allocation rates, off-heap use and GC pause distribution were not measured. Today’s RSS and September’s OOMs justify telemetry and a deployment-overlap test. They cannot establish a safe lower heap size. Collect post-GC live heap, heap committed/used, pause p95/max, allocation, thread counts, container memory and swap, startup readiness, and Hikari active/pending/timeout counts during a normal day and at least one ordinary deploy.

### PostgreSQL and MariaDB

| Item | Application PostgreSQL | Dokploy PostgreSQL |
|---|---:|---:|
| Server version | 15.19 | 16.15 |
| Non-template database bytes, aggregate | 37.6 MiB | 18.5 MiB |
| User table / index sizes, aggregate | About 2.30 / 2.80 MiB across 96 user tables | About 0.82 / 1.05 MiB across 70 user tables |
| Sessions, audit session excluded | 15 idle, all classified as private source addresses and without TLS | 9 idle |
| Connection / memory settings | 100 max, 128 MiB shared buffers, 4 MiB `work_mem`, 64 MiB maintenance memory | Same |
| Vacuum and query diagnostics | Autovacuum on, 3 workers, scale factor 0.2. Live counters showed 187 estimated dead rows across the sampled catalogs. Largest database showed 49,571 cumulative autovacuum runs across seven tables with a recorded last autovacuum. | Same settings. 63 estimated dead rows and four cumulative autovacuum runs in the largest database. |

Both PostgreSQL instances have `track_activities` enabled, TLS/archiving/`track_io_timing` disabled, no `pg_stat_statements` in the inspected databases or preload configuration, and no statement duration threshold. The autovacuum log threshold is 600 seconds. Both allow local and TCP loopback trust and require SCRAM for the general host rule. Snapshot counters showed no temp bytes or deadlocks across the inventoried databases. Those values, the small sizes, and the idle connections provide no case for wholesale memory tuning. Use aggregate activity, wait events and vacuum deltas first. `effective_cache_size=4 GiB` is a planner estimate, with no corresponding allocation, and should be revisited only if plans or cache behavior warrant it. PostgreSQL `work_mem` can be consumed multiple times by one query. [PostgreSQL monitoring statistics](https://www.postgresql.org/docs/15/monitoring-stats.html)

MariaDB is 12.1.2, reachable through a Docker publication bound to IPv4 loopback and used by the native game stack. Its data volume occupies roughly 360 MiB. File metadata confirmed InnoDB, Aria and MyISAM application storage, including about 3.4 MiB combined InnoDB application table/index files and about 0.8 MiB separately identifiable Aria/MyISAM application index files. These are allocated file sizes. Passwordless local root socket authentication was rejected. Effective connection limits, pool/cache settings, maximum connections used, slow query instrumentation, and authoritative table sizes therefore remain unverified. Use an existing approved metadata-only database role for those checks. Mixed engines matter for backups because a transaction-only dump cannot guarantee a consistent copy of nontransactional tables. [MariaDB dump documentation](https://mariadb.com/docs/server/server-usage/backing-up-and-restoring-databases/mariadb-dump)

### Metin2 idle cost and compatibility

The 60.3-second sample had no established connections on the eight game client listener ports at four checks, including at the start. Local backend sessions were present. This is a reasonable idle proxy. A game-level session count was unavailable. The main thread was in `do_select` in 107 of 108 observations. Individual processes used 0.38–0.70% of one vCPU and all nine together used about 5.1% of one core, or 1.7% of the three-vCPU host. The idle evidence favors a blocking wait over sustained busy looping. Effective tick frequency and populated-map behavior were not measured.

| Process | CPU, % of one vCPU | RSS MiB | PSS MiB | Swap PSS MiB | Map assignments |
|---|---:|---:|---:|---:|---|
| Channel 1 core 1 | 0.60 | 109 | 103 | 206 | 15 |
| Channel 1 core 2 | 0.70 | 102 | 96 | 206 | 14 |
| Channel 1 core 3 | 0.65 | 86 | 80 | 167 | 13 |
| Channel 2 core 1 | 0.60 | 109 | 103 | 201 | Same 15 as Channel 1 core 1 |
| Channel 2 core 2 | 0.61 | 101 | 96 | 199 | Same 14 as Channel 1 core 2 |
| Channel 2 core 3 | 0.65 | 85 | 79 | 158 | Same 13 as Channel 1 core 3 |
| Channel 99 core 1 | 0.42 | 15 | 9 | 39 | 24 distinct assignments |
| Native DB process | 0.46 | 13 | 8 | 44 | Local game backend |
| Auth | 0.38 | 13 | 8 | 3 | Client login and local backend |

All nine processes run as UID 0 under a remote root SSH session scope in the `closing` state. No game service or launcher was verified in the checked systemd and cron locations. Record the actual start procedure before rebooting. The two executable targets are 64-bit x86-64 ELF and use the system loader, glibc, libstdc++, and OpenSSL 3. They are running successfully with those libraries mapped today. Rebooting or moving the game to a service account warrants a real client test because library replacements, path permissions and startup environment can differ from the current session. Keep auth, the native DB process and Channel 99 until their roles are explicitly tested. The two regular channels’ identical maps make Channel 2 the strongest candidate for simplification. Keep the three core assignments of the remaining regular channel for the first trial so map ownership stays intact. Channel 2 client listeners bind to the public IPv4 address. Ordinary UFW allowances cover Channel 1, auth and Channel 99 only.

## Security findings

Severity reflects likely impact in this single-node setup. No intrusive testing was performed and no compromise was established.

| Severity | Verified condition and consequence |
|---|---|
| High | `/etc/dokploy` is `0777 root:root` without a sticky bit. The parent permits any local user with path access to replace entries within it, including directories holding root-owned configuration consumed by Dokploy and Traefik. The children being `0755` does not remove parent-directory replacement rights. See R2. |
| High | Dokploy TCP 3000 and application PostgreSQL TCP 19331 are published on IPv4 and IPv6 wildcard addresses. The observed IPv4 Docker rules admit both forwards and `DOCKER-USER` only returns. Ordinary UFW rules do not provide the expected filter on that Docker path. PostgreSQL TLS is off, and the 15 observed clients were private and non-TLS. Internet reachability of either publication depends on provider policy and was not tested. See R1. [Docker packet filtering and UFW](https://docs.docker.com/engine/network/packet-filtering-firewalls/) |
| High | The host still runs kernel `6.8.0-71-generic`, with `6.8.0-149-generic` installed and the reboot marker present since 14 Nov. Livepatch service was inactive. Docker 26.0.2 and Traefik 3.1.2 also warrant a planned supported-version review. Docker documents that releases before 28 can expose loopback-published ports to hosts on the same L2 segment. MariaDB’s Internet accessibility was not established. See R4. [Ubuntu reboot guidance](https://ubuntu.com/security/livepatch/docs/client/explanation/troubleshooting/do-i-need-to-reboot/) · [Docker loopback publication](https://docs.docker.com/engine/network/port-publishing/) |
| High | The game exposes login and game ports to UFW’s allowed inbound paths and handles clients in root-owned native processes. Moving away from root reduces the impact of a game-process compromise. Private tester access is an option if all testers can use WireGuard. See R1 and R3. |
| Medium | Traefik’s insecure API is enabled and listening on container TCP 8080. It is reachable on the shared administration/application overlay where peers can route to it. No host publication or `api@internal` public router was found. Dokploy and Traefik mount the Docker socket, and Alloy’s service account belongs to the Docker group. Docker API access is a host-level trust boundary. See R6. [Traefik v3.1 API](https://doc.traefik.io/traefik/v3.1/operations/api/) |
| Medium | A direct, named TLS handshake to the localhost Traefik origin passed with TLS 1.3 for three configured names and failed for the Dokploy hostname with the self-signed Traefik default certificate. The three valid origin certificates had 33–85 days remaining. The ACME resolver uses HTTP-01. Browser-facing behavior depends on the DNS and Cloudflare mode, which were outside the SSH evidence. See R1/R6. |
| Medium | SSH uses key authentication, permits direct root login, permits X11 and TCP forwarding, and has four root authorized-key entries with no source, restriction, or forced-command prefix detected. There were two regular shell accounts, no sudo group members, and no `Match` blocks. Confirm intended key ownership and a tested alternative admin path before changing root access. See R6. |
| Medium | Alloy’s Loki basic-auth password is inline in a `0640` root/group config under a `0770` root/Alloy directory. The socket is `0660 root:docker`. Swarm declares zero secrets and zero configs. Secret exposure was not observed. Verify storage, rotation, and credentials’ scopes when reviewing how deployment and backup configs are protected. See R6/R10. |
| Low | Swarm TCP 2377, TCP/UDP 7946 and UDP 4789 are present at the host or Docker namespace boundary. No corresponding ordinary UFW allow rules were seen. The single-node manager has no dependence on Internet-facing cluster ports. Verify provider filtering and preserve internal overlay connectivity. See R1. |

## Linux administration, observability and recovery

**Linux.** APT list updates and unattended upgrades run and had same-day timestamps. `ssh.socket` is enabled and active, which explains the service’s disabled unit-file state despite an active SSH daemon. Both Docker and WireGuard are enabled. Timers cover sysstat, APT, logrotate, package metadata backup, trim and other OS tasks. `sysstat-collect.timer` is active at ten-minute cadence with `HISTORY=7`, even though the legacy defaults file says `ENABLED=false`. The boot analyzer reported about 11 seconds for OS startup, which excludes application readiness. NTP is synchronized. The persistent journal has no explicit retention override in the inspected config. UFW, rsyslog, cron and atd run. Multipathd was about 26 MiB RSS with no multipath device in the block inventory. These are modest candidates for dependency review, especially multipath and editor artifacts. Preserve QEMU guest, cloud-init, NTP, network and console functionality. The `dpkg-db-backup` timer covers package metadata.

**Observability.** Alloy 1.22.0 is a systemd service. Its pipeline is `discovery.docker → discovery.relabel → loki.source.docker → loki.write`, with a Grafana Cloud destination and loopback-only self metrics. The selected self counters showed 382 sent entries and zero drops/retries in the current reporting lifetime. Existing configuration contains no Prometheus scrape or remote-write pipeline and no native Metin2 file or journal source. Docker log rotation is already bounded. Further checks should measure access-log volume and avoid forwarding private data, full SQL, or user identifiers as labels. Grafana Cloud ingestion, retention, alerts and uptime check configuration were not verified on the account side. See R10. [Grafana Alloy Linux monitoring](https://grafana.com/docs/alloy/latest/monitor/monitor-linux/)

**Recovery.** No backup-tool references appeared in the inspected host cron/override locations, no database timed backup was identified there, and PostgreSQL WAL archiving is off. Dokploy-managed backup schedules, MariaDB binary-log retention, off-site retention, access to encryption keys, and past restore tests remain unverified. The critical scope is both PostgreSQL clusters and their roles, MariaDB and its users/grants and mixed-engine data, Metin2 configuration/assets/launcher files under the live checkout and any dependencies in the separate `/opt/metin2` tree, Dokploy’s database and bind-mount data, Traefik routes and ACME state, Redis if Dokploy relies on its persistent data, WireGuard and SSH recovery material, and host unit, firewall and package definitions. Treat registry credentials, WireGuard keys and ACME state as secrets. Provider Backups or Snapshots are disk copies useful for machine recovery. Hetzner excludes attached Cloud Volumes, and an independently verified database-consistent backup still has a separate purpose. Hetzner Backup retention is seven rolling daily slots if enabled. [Hetzner backup and snapshot overview](https://docs.hetzner.com/cloud/servers/backups-snapshots/overview/)

### Administration tools and their costs

| Tool | Classification and use | Cost, risk and operational handling |
|---|---|---|
| `sysstat` | Safe and high-value. Already collecting. Use `sar`, `iostat` and `pidstat` for history and deploy windows. | Current history is about 11 MiB. Reading it has minimal cost. Verify timer and file freshness. Release interactive sampling with Ctrl+C. |
| `btop` | Useful but optional for a quick interactive cross-workload view. | No resident daemon; polling costs CPU only while open. Validate against `ps` or `pidstat`. Quit after use. |
| `ncdu` | Useful but optional for periodic disk inventories. | Directory scans consume I/O and cache. Use read-only mode on narrow paths outside deployment windows. Confirm numbers with `du -x`. End the scan if I/O climbs. |
| `smem` | Useful but optional when partitioning shared and swapped memory. | An occasional `/proc` scan is sufficient. Existing `smaps_rollup` can cover a few named PIDs without installing it. Verify sums against the same sampling method. |
| `iotop` | Useful but optional if disk waits recur and a process must be identified. | May require privileges or kernel task accounting. Begin with existing `iostat`/`pidstat`; verify the relevant PID and stop the session. Avoid enabling extra accounting solely to keep the tool running. |
| Lazydocker | Useful but optional as an interactive Docker UI. | No always-on agent is needed. The Docker access and mutation-capable controls carry administrative risk. Use trusted operator access only and close it after use. Existing CLI commands cover the audit. |
| Lynis | Useful but optional for a periodic host benchmark once the specific findings are addressed. | A scheduled scan adds transient CPU/I/O and may write report files. Run on demand only with approval, compare with this baseline, and discard unneeded output through normal retention. |

## Prioritized recommendations

The changes below are implementation proposals. Risk refers to making the change. Expected savings are estimates where explicitly stated. Verification and rollback apply before promotion to the next stage.

### R1. Restrict administrative and database ingress

- **Classification and risk.** Requires downtime or elevated privileges. High priority. Medium implementation risk because admin access and integration paths can be interrupted.
- **Condition and evidence.** IPv4 Docker DNAT accepts 3000 and 19331 outside ordinary UFW INPUT. IPv6 wildcard listeners exist. The measured PostgreSQL clients were all private. WireGuard is already enabled. The game permits anonymous network arrival on its allowed client ports.
- **Improvement and expected impact.** Inspect both address families in Hetzner Cloud Firewall. If PostgreSQL has no direct external client, remove the Swarm host publication and keep overlay connectivity. Allow the Dokploy UI only through a tested private path, including after confirming the hostname route. Preserve intentional public HTTPS, SSH recovery and WireGuard. Consider moving game tester access behind WireGuard only after proving client addressing and map transfers work. No material host CPU/RAM cost. Hetzner currently describes its Cloud Firewall as free. [Hetzner Cloud Firewalls](https://docs.hetzner.com/cloud/firewalls/overview/)
- **Dependencies and verification.** Inventory database/editor and game-client access, verify console access and a second SSH/WireGuard session, preserve ACME renewal. Test authorized traffic, ordinary web/game operations and denied traffic from an operator-controlled external client in both IP families after authorization.
- **Rollback.** Keep the existing access session and console open. Restore the captured provider/host rules and service port declaration for the affected service. Confirm legitimate access before closing either session.

### R2. Fix the Dokploy configuration directory boundary

- **Classification and risk.** Requires downtime or elevated privileges. High priority. Low-to-medium change risk if service ownership is confirmed first.
- **Condition and evidence.** `/etc/dokploy` is root-owned with mode `0777`, while key child directories and files have stricter permissions.
- **Improvement and expected impact.** Confirm intended Dokploy/Traefik writer UID and set a root-controlled directory mode with write access only for required writers. Audit direct children for unsafe links or changes through provenance and metadata. No material resource cost.
- **Dependencies and verification.** Record ACLs, modes and trusted configuration hashes. Check a local unprivileged account has no write access and verify the UI, routes, ACME paths and a normal authorized deployment can still use their directories.
- **Rollback.** Restore the recorded ACL or mode only to the affected path if required for recovery and apply a narrower writer grant after identifying the failing process.

### R3. Build a verified recovery path and make Metin2 bootable

- **Classification and risk.** Safe and high-value for documentation and backup verification. Requires downtime or elevated privileges for service migration or a consistent backup of mutable nontransactional tables. High operational risk until the restore path is proven.
- **Condition and evidence.** No inspected job establishes a usable off-site copy. Metin2 is in a root session scope, with no verified launcher at boot. MariaDB has mixed engines. All material persistent data is on one disk.
- **Improvement and expected impact.** Record the existing start sequence, then define narrowly scoped systemd units or a target for the game with database readiness, explicit working directories and an eventual dedicated service account. Use encrypted, off-host exports for both PostgreSQL clusters including globals, and a MariaDB-supported consistent method that accounts for MyISAM and Aria, with a brief write-quiescent window if needed. Back up application and platform configuration selectively. Initial targets for a personal VPS are a recovery point of one day, daily/weekly retention within existing storage budget and recovery in a single maintenance session. These are proposed objectives. Dumps cost transient I/O, transfer and compression CPU. Effective sizes and durations need a trial.
- **Dependencies and verification.** Identify approved backup storage and credentials, check provider backup settings, and put backup encryption and registry access in the recovery inventory. Before the reboot, verify fresh files/checksums and document a fallback game launch. Plan a later isolated restore into disposable databases and validate roles, integrity, login and client map transfers. For host loss, regain provider console access, provision Ubuntu and networking, restore secrets/configs and data, redeploy pinned images, start the game and verify DNS, TLS, logs, backups and access.
- **Rollback.** Disable only newly introduced schedules or units, retain the last known-good off-site artifacts and return to the recorded game launcher. Restore-tests should target disposable destinations so a failed test has no live rollback requirement.

### R4. Boot the patched kernel and schedule supported container updates

- **Classification and risk.** Requires downtime or elevated privileges. High priority after recovery prerequisites. Medium-to-high implementation risk due to the single host.
- **Condition and evidence.** Installed kernel differs from the running kernel, Ubuntu requests reboot, Native Metin2 startup is unverified, and Docker is several Engine releases behind its APT candidate.
- **Improvement and expected impact.** In one window boot the installed patched kernel and validate game compatibility. In a separate window review Docker/containerd release and packaging transitions and upgrade Docker, Dokploy and Traefik in supported steps. Record tested image digests and resist automatically promoting mutable tags. No defensible steady-state savings. A few minutes of interruption are possible, with full recovery dependent on the game and network checks. [Ubuntu automatic updates](https://ubuntu.com/server/docs/how-to/software/automatic-updates/)
- **Dependencies and verification.** R3, console/rescue access, known boot fallback, maintenance window, volume/config backups and compatible package versions. After boot check `uname`, SSH/WireGuard, Swarm leader, all tasks, private DBs, Traefik/TLS, Alloy delivery and real game login/map flows. Recheck IPv4/IPv6 publications and MariaDB loopback behavior after Docker updates.
- **Rollback.** Boot the previous kernel through the console if needed and preserve it until validated. For platform updates follow the tested package/image restore path using saved config and data; migrations may require a matched control-plane database backup.

### R5. Cap journal growth and review inactive cache

- **Classification and risk.** Safe and high-value to establish a retention budget. Requires elevated privileges to apply. Medium risk when historical records or active editor versions are removed.
- **Condition and evidence.** About 3.7 GiB of journal and 3.3 GiB of root remote-editor files. Docker reports roughly 79 MB of reclaimable images and no cache.
- **Improvement and expected impact.** Choose a persistent journal budget around 0.75–1 GiB and reserve enough incident history or forward selected host events before old archives expire. Review individual editor versions with active sessions in mind. An eventual journal recovery around 2.7–3.0 GiB is an estimate if usage settles at the cap. Editor savings depend on the verified inactive subset. No reason for broad pruning or removing named volumes.
- **Dependencies and verification.** Preserve needed September incident evidence, confirm a reasonable log history, identify editor processes and measure sizes before/after. Verify recent boots and failed services remain diagnosable.
- **Rollback.** Restore the old journal policy and approved editor versions if needed. Keep required historical records before applying retention; expired local records cannot be recovered without another copy.

### R6. Harden administrative access and secrets in small steps

- **Classification and risk.** Requires downtime or elevated privileges. Medium change risk and lockout dependency.
- **Condition and evidence.** Direct root access via four unscoped keys, unused forwarding status unknown, unsecured Traefik API on the overlay, failed Dokploy origin certificate, and three components with direct or group-mediated Docker access. Alloy has an inline scoped credential whose effective scope is unverified.
- **Improvement and expected impact.** Confirm intended keys, create and test an individual key-based admin account with the minimal practical sudo policy, and restrict direct root and unused forwards only after retaining a working recovery path. Fix or remove the Dokploy hostname route and disable Traefik insecure API unless needed privately through authenticated access. Audit Docker socket consumers and split platform/data networks when dependencies are understood. Restrict Alloy credential access, use a supported credential file or service credential, and retain the Docker socket only while its log-ingest design needs it. Prefer leaving local logging in place while testing any ingress alternative. This improves isolation with negligible resource cost and no extra long-lived proxy required for the first pass.
- **Dependencies and verification.** R1/R2, provider console, second SSH session, recorded component dependencies, and known-good Traefik config. Validate SSH config and a second session, origin and public certificate behavior through the intended paths, ACME renewal, Dokploy deployments and Alloy log delivery.
- **Rollback.** Restore previous settings over the open session or provider console. Keep valid credentials during overlap if supported and restore the old socket/network configuration if platform automation fails.

### R7. Move one Java image build to GitHub Actions

- **Classification and risk.** Useful but optional. Medium implementation risk, with a reversible one-service rollout.
- **Condition and evidence.** Both services are locally built with Git checkout and Docker build markers. Local build time and start-first JVM overlap happen on a 3.7 GiB host. Evidence does not assign past OOMs to builds.
- **Improvement and expected impact.** Pilot with the standard app. Hosted GitHub Actions runs the existing tests, builds the repository’s image, publishes a private GHCR image with a commit-derived tag and immutable digest, and hands the exact image to Dokploy through its Docker-image source. Use a pull-only registry credential and keep the two latest verified digests. Add lightweight readiness checks to the delivery gate in R9. CPU and transient build allocations move off the host. It still needs pull/unpack space and may still start two JVMs during rollout. GHCR currently lists container-image storage and bandwidth as free; private Actions minutes depend on account quota. [Dokploy application configuration](https://docs.dokploy.com/docs/core/applications) · [GitHub Packages billing](https://docs.github.com/en/billing/concepts/product-billing/github-packages)
- **Dependencies and verification.** Existing pipeline/test prerequisites, registry permissions, supported Dokploy source, `linux/amd64`, and a rollbackable app/data migration. Compare the next ordinary local and external-build deploy for wall time, CPU, RAM/PSI, swap-outs, disk, and readiness. No production load test is needed.
- **Rollback.** Repoint Dokploy to the previously verified image digest or the prior Git source configuration. Check database migration compatibility before rolling an app image back.

### R8. Test removal of the duplicate Metin2 channel and add isolation

- **Classification and risk.** Requires additional measurements. A channel change or unit/cgroup rollout requires downtime or elevated privileges. Medium risk to game behavior.
- **Condition and evidence.** The second regular channel exactly duplicates 42 map assignments, is bound publicly but lacks the observed UFW client allowances, and consumed about 278 MiB resident PSS plus 559 MiB proportional swap in the sample. No sustained idle busy wait was observed.
- **Improvement and expected impact.** Test one regular channel with the intended 10–20-person development use during a normal session. Validate login, transfers, spawn/event behavior and Channel 99 dependencies, then retire Channel 2 only if the intended behavior holds. The measured footprint bounds a plausible saving around 278 MiB resident and 559 MiB swap, subject to cache/shared allocations and future traffic. Once the game is bootable under systemd, start with accounting and possibly a relative CPU weight. A hard CPU quota or `MemoryMax` needs separate latency and memory evidence.
- **Dependencies and verification.** R3, launcher and routing inventory, backups and real client checks. Sample per-core PSS/CPU and host PSI before/after while idle and while testers play, and check DB reconnect, map changes and latency.
- **Rollback.** Restore the second channel’s saved config, startup entries and intended routes, or restore the previous unit weights. Confirm both channels with real client checks.

### R9. Measure Java and database behavior before tuning

- **Classification and risk.** Requires additional measurements. Low risk for metric collection. Medium risk for a rollout policy, pool, or resource limit change.
- **Condition and evidence.** Both JVMs can allocate 1 GiB heap plus native memory. Restart overlap and five-second update monitoring coexist with 12-second and 216-second measured app starts. Current database pools look idle, and MariaDB metadata is incomplete.
- **Improvement and expected impact.** Tie an internal readiness check and update monitoring to measured startup and dependencies. Check failure/rollback with a controlled deployment. Measure per-JVM committed and live heap, GC, and Hikari saturation. Only trial a heap, pool or reservation adjustment when real peaks and native overhead leave a defensible margin. Consider aggregate PostgreSQL wait and query stats only if latency points there; use a read-only metrics role for MariaDB. A stop-first update can avoid overlapping JVMs if measured overlap threatens availability and brief downtime is acceptable. Savings remain unquantified. Metrics and agreed readiness checks cost modest additional work per interval.
- **Dependencies and verification.** R7/R10, private actuator route or internal scrape target, baseline startup and normal load, explicit memory and latency criteria. Compare deploy memory/PSI, readiness delay, p95 request latency, GC pauses, pool wait/timeouts, and database connected/active counts. Verify external availability and restart behavior.
- **Rollback.** Restore the previous Docker/Swarm approach, JVM flags and datasource settings by redeploying the prior verified release. Remove any telemetry that exceeds the agreed overhead or exposes sensitive fields.

### R10. Extend Alloy and keep a small historical baseline

- **Classification and risk.** Safe and high-value. Low-to-medium risk from credentials, labels or excessive collection.
- **Condition and evidence.** Sysstat offers roughly a week of local host history. Alloy forwards Docker logs but no metrics. Game log and alert coverage were unverified.
- **Improvement and expected impact.** Add selected Alloy Unix exporter collectors at 60-second intervals plus Prometheus remote write. Exclude veth/overlay series and high-cardinality labels, budget the series and WAL on this host, and keep existing sysstat. Start with CPU/steal, memory available and PSI, swap rates, disk and network, then service/cgroup, Java and DB health where it answers an operational question. Use one external uptime check for a public critical endpoint and probe private readiness internally. Alert on sustained pressure, OOM, insufficient disk, unhealthy tasks, TLS expiry and missing backup freshness. Consider selected native game or journal events after setting retention and redaction. No reliable agent overhead estimate until the pilot. [Grafana Alloy Linux monitoring](https://grafana.com/docs/alloy/latest/monitor/monitor-linux/)
- **Dependencies and verification.** Scoped Grafana Cloud metrics credentials, account quota, private scrape endpoints, and a budget for collection, label count and egress. Compare Alloy RSS, CPU, disk/WAL and active series for a week. Test alert delivery and gaps in sample ingestion. Use `sysstat` and `docker stats` to cross-check.
- **Rollback.** Disable new scrape/export/write components and keep the original Loki pipeline and local sysstat collection. Preserve known-good configs for a quick revert.

### R11. Maintain a minimal private infrastructure repository

- **Classification and risk.** Safe and high-value for source control and runbooks. Optional for Ansible. Low risk until automated changes are introduced.
- **Condition and evidence.** Live platform config, socket access, game boot order and backup responsibilities depend on one host and one operator.
- **Improvement and expected impact.** Store reviewed templates, package inventory and exact recovery steps in a private repo with encrypted secrets kept separately. Start with read-only checks and a simple config comparison against reviewed artifacts. Document intentional drift. Add small Ansible roles only when manual provisioning and maintenance become repetitive or testable in a local VM. Keep app builds in app repositories. No persistent process or recurring service cost is needed.
- **Dependencies and verification.** Agree authoritative paths and exclude credentials/data. Review CI validation, run inventory and checksums on demand, and rehearse provisioning locally with dummy credentials before any production automation.
- **Rollback.** Revert the repository change. For any later apply, use its captured before-state, recreate the previous config or service definition and run the matching runbook verification.

### R12. Retain swap and defer speculative changes

- **Classification and risk.** Requires additional measurements for ZRAM or zswap. Not recommended now for blanket caps, game tick edits, broad pruning, a bigger VPS, or another monitoring server.
- **Condition and evidence.** Swap occupancy is high and paging has occurred, with zero current memory PSI and generally low CPU/disk contention. Zswap is disabled; the kernel supports zswap and has the ZRAM module. There are two historical global OOM kills. No retained per-workload history explains initial installation CPU use.
- **Improvement and expected impact.** Keep the current 4 GiB swap safety margin while collecting normal, deploy and occupied-game data. If repeatable swap I/O correlates with latency and CPU has margin, compare compression with the existing configuration in a separate authorized maintenance trial. Compressed RAM consumes RAM and CPU and saves some disk operations only when pages compress and the workload benefits. Leave service/disk consolidation of unclassified data until usage and ownership are verified.
- **Dependencies and verification.** R8–R10 and repeatable evidence of swap-related stalls. Compare memory PSI, CPU, swap activity and workload latency at the same operating points. Retain disk-backed fallback and avoid moving active swap on a busy host.
- **Rollback.** Keep the current swap configuration if the hypothesis fails. For an approved trial, restore the original configuration in a planned window and verify swap availability and headroom before resuming normal operation.

## Suggested infrastructure repository

```text
infra-private/
  README.md                 # Inventory, ownership, release and recovery entry points
  inventory/                # Host roles, port intents, private network and service dependencies
  host/                     # Package baseline, cloud-init template, units, timers and policy files
  deployments/              # Dokploy settings or templates, image digests, network intent
  observability/            # Alloy templates, alert rules and uptime check expectations
  backups/                  # Backup scripts, retention policy, manifest and restore checks
  scripts/                  # Read-only health, backup freshness and drift checks
  runbooks/                 # Deploy, reboot, restore, access recovery and Metin2 operation
  .github/workflows/        # Template validation and secret scanning
```

Keep secrets out of Git, build artifacts and example outputs. Use shell scripts for bounded, readable administration tasks with a documented purpose and error handling. Track the deployed image digest and configured ports, package versions, selected file hashes and service health. A periodic read-only diff is sufficient to identify drift. Begin with manual review before applying a diff. Use a local VM for provisioning rehearsals and recovery practice.

## Staged implementation roadmap

| Stage | Priority and exit condition |
|---|---|
| 1. Confirm access and recoverability | Verify console and a second admin path. Inspect Hetzner Firewall and backup state and identify direct database consumers. Address R1 and R2 with a tested rollback. Record the game launcher and verify off-host backups and access under R3. |
| 2. Patch and secure | Reboot into the installed kernel only after the game recovery procedure and backup checks are ready. Validate the full service chain. Make platform upgrades and R6 access/TLS changes in separate windows to keep failures attributable. |
| 3. Observe and deliver | Apply R5’s retention budget and R10’s minimal host metrics. Collect a normal week and a deployment sample, then run R7’s one-app external build pilot. Add readiness for the standard app and diagnose the rewrite’s startup under R9. |
| 4. Simplify and rehearse | Test one game channel with real development activity before deciding to keep the second. Finish service isolation and recovery rehearsal, then codify the verified setup with R11. Keep the existing plan unless later measurements show a repeatable limit. |

## Supporting command output

Selected sanitized excerpts. Service suffixes, host addresses, peer identifiers and sensitive fields are omitted. A repeated counter across commands describes the same sample unless a different window is stated.

```text
$ uname -srmo
Linux 6.8.0-71-generic x86_64 GNU/Linux
$ free -m
              total  used  free  shared  buff/cache  available
Mem:           3819  2809   166      25        1161       1010
Swap:          4095  2103  1992
$ cat /proc/pressure/memory
some avg10=0.00 avg60=0.00 avg300=0.00 total=720530766
full avg10=0.00 avg60=0.00 avg300=0.00 total=561433306
$ df -hT /                     # selected fields
ext4  38G  22G  14G  62%  /
$ journalctl --disk-usage
Archived and active journals take up 3.7G in the file system.
$ journalctl -k                 # selected OOM rows and fields
2026-09-21T20:26:05Z  CONSTRAINT_NONE  java  anon_kib=692592
2026-09-21T20:27:18Z  CONSTRAINT_NONE  java  anon_kib=632188
$ docker system df
TYPE           TOTAL  ACTIVE  SIZE      RECLAIMABLE
Images             8       8  5.517GB   78.81MB
Containers         8       8  1.447MB    0B
Local Volumes      6       5  533.8MB    0B
Build Cache        0       0  0B        0B
$ iptables -S DOCKER-USER
-N DOCKER-USER
-A DOCKER-USER -j RETURN
$ iptables -t nat -S DOCKER     # destination port and address-scope summary
DNAT dport 19331 loopback=no
DNAT dport 3000 loopback=no
DNAT dport 3306 loopback=yes
$ stat -c '%a %U:%G %n' /etc/dokploy /etc/dokploy/traefik
777 root:root /etc/dokploy
755 root:root /etc/dokploy/traefik
$ sshd -T                       # selected settings
permitrootlogin without-password
pubkeyauthentication yes
passwordauthentication no
kbdinteractiveauthentication no
$ sadf -j /var/log/sysstat/sa24 -- -u -W   # matching deployment intervals
23:10:05 UTC    nonidle=8.90%   swap_out=101.06 pages/s
23:50:15 UTC    nonidle=6.14%   swap_out=9.19 pages/s
$ loginctl show-session [omitted] -p State -p Type -p Remote -p Service
Remote=yes
Service=sshd
Type=tty
State=closing
```
