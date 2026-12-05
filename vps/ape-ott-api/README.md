# APE OTT API v2.0 — Live Intelligence

Standalone, opt-in module for the APE repository. The native OTT Navigator API is a backup API, not an arbitrary profile importer or a telemetry endpoint. This module never rewrites native backup bytes, changes a provider session limit, intercepts media, or promises that OTT executes APE filters. The APE master is private and remains separate from the native backup.

Official protocol: <https://faq.ott-nav.com/business/own-backup-server>. Save = POST `text/plain; charset=utf-8`, success HTTP 200; restore = GET returns the exact saved body. Backup data may include usernames and passwords: enable a backup password in OTT. Do not publish backups, tokens, or the private master.

## Layout

- `prepare-master.py` + `integration-template.json`: validate the original canonical SHA-256, preserve all 12 homologated profiles, add `_meta.ott_navigator_api`, and recalculate the canonical digest. This is a checksum, not a digital signature.
- `server.py`: bounded loopback HTTP gateway, immutable versioned backups, hash verification, atomic latest pointer, separate read/write/agent tokens, storage guard.
- `runtime.py`: RAM-only dual EWMA throughput estimator, absolute-deviation penalty, coverage and buffer hysteresis, render budget guard, profile and generation protection. Advisory only.
- `ape-ott-client.mjs`: optional same-origin APE web-player adapter, passive Hls.js fragment and frame observations, asynchronous telemetry, atomic generation/attempt commit gate. No automatic OTT or APE UI wiring; existing playback engine must explicitly integrate these hooks.
- `install.sh`, `ape-ott-api.service`, `nginx-ape-ott-api.conf`, `health-check.py`: Ubuntu/systemd/Nginx deployment and health probe.
- `test-api.py`, `test-client.mjs`: loopback API tests, deterministic algorithm tests and atomic state-machine tests. Synthetic test fixtures are not native OTT backup samples or evidence of real streaming performance.

## Prepare and validate (private)

The repo deliberately does not contain the master or any real credentials. On a private machine use the original homologated JSON supplied by the operator:

```sh
python3 prepare-master.py /private/original.json /private/APE-Fusion-Premium-OTT-API.json
APE_TEST_MASTER=/private/APE-Fusion-Premium-OTT-API.json python3 test-api.py
node test-client.mjs
bash -n install.sh
```

The ZIP distribution includes the already-generated private JSON; do not commit it to a public repository. The `prepare-master.py` script uses exclusive creation, so supply a new output path or explicitly move the old generated file yourself. Source profile flags such as `SIMULATED_EXECUTED` are preserved as source declarations; the gateway does not certify actual output, 6K/4K input, HDR, FPS, no freeze, or zapping time. All runtime measurements must come from an authorized adapter.

## API contract (replace DOMAIN and tokens, never use placeholders literally)

| Method | Route after `https://DOMAIN` | Body / response | Consumer |
|---|---|---|---|
| POST | `/ape/ott/backup/WRITE-TOKEN` | Native backup text; 200 OK | OTT Navigator |
| GET | `/ape/ott/restore/READ-TOKEN` | Exact latest native backup | OTT Navigator |
| GET | `/ape/ott/restore/READ-TOKEN/VERSION-ID` | Exact selected native backup | OTT Navigator |
| GET | `/ape/ott/config/READ-TOKEN` | Complete private APE master JSON | APE only |
| GET | `/ape/ott/profiles/READ-TOKEN` | 12-profile index | APE only |
| GET | `/ape/ott/status/READ-TOKEN` | Backup index, storage and integrity metadata | Administration |
| POST | `/ape/ott/telemetry/AGENT-TOKEN` | JSON sample; returns live advice | Authorized APE adapter |
| GET | `/ape/ott/runtime/READ-TOKEN/SESSION-ID` | Latest fresh advice | Administration |

GET restore is 404 until an actual native backup has been received. Wrong tokens return 404. Do not give the `config` URL to OTT's restore menu. No remote mutation of the four HTTP provider settings is enabled. Capture two password-protected backups on a test installation, changing only known fields, then inspect the format through authorized means; restore requires a real native compatibility test.

## Live measurements and algorithm

The adapter sends `session_id` (random UUID), `profile_id`, `generation`, `seq`, `download_bytes`, `download_ms`, `source_bitrate_mbps`, `buffer_s`, `render_p95_ms`, `presented_fps`. The two render fields can be null if unavailable; no fabrication. HLS observation uses bytes per segment duration as a payload bitrate estimate (including transport/audio overhead), not an exact codec bitrate measurement. `source_bitrate_mbps` must be measured, not copied from the nominal profile. The governor estimates throughput as bytes × 8 / (download milliseconds × 1000), uses EWMA alphas 0.45/0.15 and deviation alpha 0.25, then `max(0,min(fast,slow)-deviation)`. Coverage is estimate / measured payload bitrate. Risk enters immediately below coverage 1.0 or near-empty buffer, or after two bad samples; recovery requires three good samples above 1.5× and adequate buffer. These are initial advisory thresholds, not measured optimums. The original effective buffer target is preserved; suspend optional speculative work only. Renderer budget is `0.85 * 1000 / measured_fps`, optional processing is deferred without measured renderer evidence. One foreground session is the conservative recommendation; the provider's stricter limits always govern. No source/profile/cadence changes are issued. No real-time media transcoding is performed.

State is RAM-only, expires after 90 seconds, up to 64 sessions; generate a new random session ID after restart/expiry if continuing a fresh sequence. Duplicate/older generation and sequence, or profile change in the same generation, are rejected while state exists. Advice is not applied automatically; `client_reported_unverified` is not independent verification. No telemetry from OTT backup; no viewing history, provider credentials, channel names, or URLs in runtime samples.

### APE integration example (same-origin HTTPS; token supplied privately at runtime)

```js
import {AtomicGate, LiveAdvisor, bindHlsTelemetry} from './ape-ott-client.mjs';
const gate = new AtomicGate();
const advisor = new LiveAdvisor({endpoint: privateTelemetryEndpoint});
// Existing player opens one authorized candidate with this ticket; old candidates release their resources.
const ticket = gate.select(selectedProfileId);
const dispose = bindHlsTelemetry({hls, fragmentLoadedEvent: Hls.Events.FRAG_LOADED,
  video, advisor, ticket,
  isCurrent: t => t.generation === gate.generation && t.attempt === gate.attempt,
  onAdvice: advice => consumeAdvisoryInExistingPlayer(advice),
  getRenderP95Ms: () => measuredRenderP95OrNull()});
// Existing real first-frame callback: if (gate.commit(ticket, isPresentable)) commitExistingPlayer();
// Existing selection/stop: dispose(); gate.stop(); releaseExistingLoader();
```

The caller supplies the existing playback functions; this module does not implement them or patch OTT. Do not put the read/write tokens in browser JavaScript. `LiveAdvisor` takes the separate, restricted agent URL; it refuses redirects and drops busy samples rather than blocking playback. Bind each hook to its own loader and dispose on retirement. The `AtomicGate` does not bypass connection quotas or independently open streams. No cross-origin CORS policy is enabled.

## Ubuntu deployment (only after storage remediation)

1. Copy the ZIP to a private directory, or obtain the module from the repository and generate the private master locally. Never copy these files into the public `/var/www/html` or `/var/www/lists` trees. Check at least 1 GiB available; 5 GiB is recommended on the root filesystem. The last VPS inspection showed 100% usage; the installer refuses low space and does not delete anything. `sudo bash install.sh /absolute/private/APE-Fusion-Premium-OTT-API.json` verifies available disk, existing service/files, Nginx syntax, port 8765, and master integrity; installs only the loopback service and snippet. If it fails, inspect partial files before rerunning.
2. Back up the existing Nginx HTTPS vhost privately, review route collisions, and insert only `include snippets/ape-ott-api.conf;` inside the existing TLS `server {}`. Run `nginx -t && systemctl reload nginx`. Do not add it to the HTTP vhost or expose 8765 in the firewall. On failure restore the vhost; do not restart unrelated APE components.
3. Run `sudo python3 /opt/ape-ott-api/health-check.py`; read the three tokens from `/etc/ape-ott-api.env` in a private console, never in chat, logs, screenshots, or Git. Use the actual HTTPS domain in the routes above. Protect access logs at every proxy/CDN and keep HTTPS end-to-end to your trusted ingress. The URL tokens are bearer credentials.
4. In OTT: Settings > General > Backup and restore > Other backup options > Use user-provided server for storing data (API). First choose backup, enter POST route, select contents and password; then test GET on a disposable/test configuration. The feature is present in standalone/Aptoide versions, not Google Play/Huawei builds per official docs. No data extraction or modification of encrypted backup internals is performed.

### Storage and rollback

Private `/var/lib/ape-ott-api/versions/ID/backup.nav` + `metadata.json` + `latest`. At most 20 versions and 16 MiB each by default; refuse new writes (507) below 1 GiB free or at the version limit; no automatic deletion. The proxy may still buffer an incoming request before the app checks space; remedy disk saturation before exposing the route. Backups are stored opaque; digest checks detect accidental corruption, not a hostile administrator. Export an independent encrypted backup periodically. Existing backup bytes are never wrapped in JSON. The original native schema remains unverified; `status.native_restore_tested` remains false until external validation.

Remove only the new Nginx include, validate and reload, then `systemctl disable --now ape-ott-api.service`. Keep private master and backups safe. This is not a deployment to production: final Nginx and real TV tests must run on the target after storage recovery.
