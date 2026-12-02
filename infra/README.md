# SpotTrack infra (GCP)

Two environments, one GCP project (`spottrack-507400`). Every resource name starts with `spottrack-dev-` or `spottrack-prod-`.

| Branch    | Env  | Deployed by                                  |
|-----------|------|----------------------------------------------|
| `develop` | dev  | `.github/workflows/deploy.yml`, on push      |
| `main`    | prod | same workflow, after approval on `prod` env  |

Each env has:
- **Backend VM** (`spottrack-<env>-backend`): Caddy (HTTPS) → API, both in Docker. Caddy's certs live on the `spottrack-<env>-data` disk.
- **Database VM** (`spottrack-<env>-db`): MySQL 8.4 in Docker, reached by the API at a fixed internal IP. Port 3306 is open only to the backend VM; data lives on the `spottrack-<env>-db-data` disk, so it survives VM rebuilds.
- **3 Mosquitto brokers** + a TCP load balancer for the emulator. TLS only (port 8883), no anonymous clients (see [MQTT channel](#mqtt-channel)).
- **Cloud NAT** (`spottrack-<env>-nat`): the brokers and the DB VM have no public IP and reach the internet through it. The project allows only 4 in-use external IPs per region; with the NAT an env uses 3 (backend, MQTT balancer, NAT). Reach a broker through the balancer or over IAP, not by its own IP.
- **Secrets** in Secret Manager (`spottrack-<env>-*`).

Terraform builds the infra. GitHub Actions ships the app. They don't overlap.

## One-time setup

```bash
gcloud config set project spottrack-507400

# 1. State bucket (shared by bootstrap, dev and prod)
gcloud storage buckets create gs://spottrack-507400-tfstate --location us-central1 --uniform-bucket-level-access
gcloud storage buckets update gs://spottrack-507400-tfstate --versioning

# 2. Project-wide pieces: APIs, registry, GitHub deploy identity
cd infra/terraform/bootstrap
terraform init -backend-config="bucket=spottrack-507400-tfstate"
terraform apply -var project_id=spottrack-507400
terraform output github_variables
```

3. In GitHub → Settings → Secrets and variables → Actions → **Variables**, add the three values printed above: `GCP_PROJECT_ID`, `GCP_WIF_PROVIDER` and `GCP_DEPLOY_SA`.
4. In GitHub → Settings → Environments, create `dev` and `prod`. Add required reviewers to `prod`.

## Create or update an env

```bash
cd infra/terraform
./tf.sh dev plan
./tf.sh dev apply

# Stripe values are never in Terraform. Add them once per env:
printf %s 'sk_test_...' | gcloud secrets versions add spottrack-dev-stripe-api-key --data-file=-
printf %s 'whsec_...'   | gcloud secrets versions add spottrack-dev-stripe-webhook-secret --data-file=-

./tf.sh dev output api_url    # https://<ip>.sslip.io
```

Same thing for `prod`. After the first apply, push to `develop` (or re-run the workflow) to ship the app.

## Day to day

- **App change:** merge to `develop` → dev updates. Merge `develop` into `main` → prod updates after approval.
- **Infra change:** edit the `.tf` files, then `./tf.sh dev apply`, check it, then `./tf.sh prod apply`.
- **Bad deploy:** if the new image doesn't answer `/v3/api-docs` within 5 minutes, `deploy.sh` restarts the previous container and the workflow fails. `app-image` (what the VM redeploys on boot) only moves to images that came up healthy.
- **`scripts/deploy.sh` change:** GitHub deploys use the repo's copy right away; run `./tf.sh <env> apply` so boots use it too.
- **Manual redeploy / debug:**
  ```bash
  gcloud compute ssh spottrack-dev-backend --zone us-central1-a --tunnel-through-iap
  sudo docker logs -f spottrack
  ```

## MQTT channel

Brokers accept only TLS on **8883**. Port 1883 is closed. Every client logs in:

| Client  | Username            | Can do                                         |
|---------|---------------------|------------------------------------------------|
| Sensor  | its `device_id`     | write `sensors/<device_id>/signal` and `/heartbeat` |
| Backend | `spottrack-backend` | read `sensors/+/signal` and `sensors/+/heartbeat`   |

- TLS uses a private CA made by Terraform (`mqtt_security.tf`). The broker certificate covers the balancer IP and the brokers' internal IPs.
- Passwords and the TLS key live in Secret Manager (`spottrack-<env>-mqtt-broker-users`, `spottrack-<env>-mqtt-tls-key`). Only the broker VMs' service account reads them.
- **Add a sensor (recommended, `dynsec`):** register it and issue its pairing QR (`POST /api/v1/monitoring/motion-sensors/<id>/pairing`, ADMIN). The QR carries `deviceId`, `secret`, broker endpoint, CA pin and payload profile; no apply, no broker reset. See [Emulator via pairing](#emulator-via-pairing-recommended).
- **Add a sensor (legacy, `static` only):** put its `device_id` in `mqtt_device_ids` (`envs/<env>.tfvars`), run `./tf.sh <env> apply`, then reset the brokers (below).
- **Broker config, ACL or credentials changed:** the startup script only runs on boot, so reset the brokers after the apply:
  ```bash
  gcloud compute instances reset spottrack-dev-broker-1 spottrack-dev-broker-2 spottrack-dev-broker-3 --zone us-central1-a
  ```
- **Emulator settings:** the recommended flow is the pairing QR, see [Emulator via pairing](#emulator-via-pairing-recommended). Legacy flow (`static` brokers, sensors of `mqtt_device_ids`):
  ```bash
  ./tf.sh dev output mqtt_lb_endpoint                    # ssl://<ip>:8883
  ./tf.sh dev output -raw mqtt_ca_cert > mqtt-ca.crt
  ./tf.sh dev output -json mqtt_device_credentials       # LEGACY: device_id -> password (static mode only)
  ```
- **Broker image:** pinned to `eclipse-mosquitto:2.1.2-alpine` (`mosquitto_image`, default in `variables.tf`). The tag `2.1.2` without `-alpine` does not exist. Digest verified on 2026-11-15 (arm64, = what `:2` resolved to then): `sha256:75d6662dee52c947dc9dd9c29f1d8d7ffef78ddaf38001caa09755681e8bbc98`. To reproduce exactly, set `mosquitto_image = "eclipse-mosquitto@sha256:75d6662dee52c947dc9dd9c29f1d8d7ffef78ddaf38001caa09755681e8bbc98"`.
- **Auth modes** (`mqtt_auth_mode`, default `static`): `static` is the table above (password file + ACL file). `dynsec` uses Mosquitto's dynamic-security plugin so the backend creates and revokes each paired sensor's account at runtime; see [Activating pairing](#activating-pairing-dynsec).
- **Check that it rejects strangers** (QA-05):
  ```bash
  mosquitto_pub -h <lb-ip> -p 8883 --cafile mqtt-ca.crt -t sensors/x/signal -m hi                 # not authorised
  mosquitto_pub -h <lb-ip> -p 8883 --cafile mqtt-ca.crt -u <device_id> -P wrong -t sensors/x/signal -m hi
  mosquitto_pub -h <lb-ip> -p 8883 --cafile mqtt-ca.crt -u <device_id> -P <pw> -q 1 -V mqttv5 \
    -t sensors/other-device/signal -m hi                                                            # PUBACK 135
  ```
  Broker side: `sudo docker logs mosquitto` on a broker VM shows the refused connections and `Denied PUBLISH`.

## Emulator via pairing (recommended)

With `mqtt_auth_mode = "dynsec"` and `pairing_provisioner_mode = "dynsec"` (already the case in `envs/dev.tfvars`) a sensor gets its credential from the pairing QR, not from Terraform outputs. The emulator lives in the `spottrack-iot-simulator` repo and takes the QR content as `--pairing-json` / `PAIRING_JSON`.

1. Register the sensor (`POST /api/v1/monitoring/motion-sensors`) or reuse one.
2. Issue the pairing as ADMIN, optionally assigning the payload profile: `POST /api/v1/monitoring/motion-sensors/<id>/pairing` with `{"payloadProfile":"compact-emulator"}` (or no body to keep the sensor's profile). Keep `payloadJson` from the response: it is the exact QR text and the secret is returned only once.
3. Give the emulator the CA (`./tf.sh <env> output -raw mqtt_ca_cert > mqtt-ca.crt`); it checks it against `caSha256` from the QR.
4. Run the emulator with `PAIRING_JSON='<payloadJson>'`. It connects as `deviceId`/`secret` to `host:port`, publishes the heartbeat and signals in the QR's `profile`; the first heartbeat moves the pairing to `USED`.

`mqtt_device_credentials` and `mqtt_device_ids` are **legacy** (static mode only); they stay because rolling back to `static` depends on them.

## Activating pairing (dynsec)

Pairing QR codes (TA-04, `docs/sensor-qr-pairing.md`) only work against brokers whose accounts the backend can create. That needs two switches, both off by default:

| Variable | Value | Effect |
|---|---|---|
| `mqtt_auth_mode` | `dynsec` | Brokers load the dynamic-security plugin; `scripts/broker-startup.sh` seeds roles and accounts. |
| `pairing_provisioner_mode` | `dynsec` | The backend provisions/revokes the sensor account on the brokers. Provisioning succeeds when at least one broker applies it (the others are logged as a WARN); simulated sensors are reconciled on every broker later, see [`docs/sensor-qr-pairing.md`](../docs/sensor-qr-pairing.md) 5.2. Requires `mqtt_auth_mode = "dynsec"` (validated). |

What the startup script does in `dynsec` mode (every boot, `scripts/broker-startup.sh`):

1. Wipes `/home/chronos/mosquitto` (config, certs) as before. The plugin state lives in **`/var/lib/mosquitto-dynsec`**, which is never wiped: it survives a VM reset but **not** a VM recreate.
2. First boot: `mosquitto_ctrl dynsec init` offline (temporary container, mounted directory) creates the state with `spottrack-dynsec-admin`. Later boots: the admin password is reset offline (`mosquitto_ctrl -f <json> dynsec setClientPassword`) with the broker stopped, so the secret in Secret Manager always wins.
3. Starts the broker published **only on the VM's internal IP** (`--restart=no`). The load balancer and its health check use the balancer IP, so no sensor reaches the broker, and the VM is unhealthy in the LB, until the seeding is verified.
4. Seeds over TLS with `mosquitto_ctrl -h <internal IP> --cafile ca.crt` (no `--insecure`, no `127.0.0.1`): roles `sensor`, `backend-reader`, the narrowed `admin`, default ACL access `deny`, the `spottrack-backend` account and the legacy sensors of `mqtt_device_ids` (created only if absent).
5. Verifies the final state (`listClients`, `getClient`, `getDefaultACLAccess`, and every role must contain **exactly** the expected ACLs), then restarts the broker published on `8883` with `--restart=always`.
6. If anything fails it prints why, removes the container and exits non-zero: **the broker does not accept traffic** and stays unhealthy in the LB.

`mosquitto_ctrl` exit codes are not trusted (a TLS failure and "Client already exists" both exit `0`), so the script inspects every reply and tolerates only `Client already exists`, `Role already exists`, `ACL with this topic already exists`, `ACL not found` and `Client not found`. `addClientRole` on an already assigned role answers `Error: Internal error.`, so the script asks `getClient` first.

Roles (Mosquitto 2.1.2 ACL type names; `%u` is the username):

| Role | ACLs |
|---|---|
| `sensor` | `publishClientSend sensors/%u/signal`, `publishClientSend sensors/%u/heartbeat`. Nothing else, no subscribe. |
| `backend-reader` | `subscribeLiteral` + `publishClientReceive` on `sensors/+/signal` and `sensors/+/heartbeat`. |
| `admin` | `publishClientSend`, `publishClientReceive`, `subscribePattern` on `$CONTROL/dynamic-security/#` only (`dynsec init` also grants `#` and `$SYS/#`; the script removes them). |

> **Finding.** With the static ACL a sensor can subscribe to `#` and `sensors/#` (SUBACK `0`, checked on 2.0.22 and 2.1.2). In a test with a second sensor publishing, the subscriber received nothing (the ACL is also applied on delivery), so no leak was observed, but the subscription is granted. In `dynsec` mode the sensor has no subscribe permission: SUBACK `135`.

### Secrets

- `spottrack-<env>-mqtt-dynsec-admin-password` (generated, readable by the backend's service account; `deploy.sh` writes it to the container env as `MQTT_DYNSEC_ADMIN_PASSWORD`, tolerating its absence on an older environment).
- In `dynsec` mode the brokers read the admin password as the line `spottrack-dynsec-admin:<password>` of `mqtt-broker-users` (the same secret that already carries the backend line and the legacy sensors). In `static` mode that line is not written.
- During seeding each account's password is visible in the `docker run` arguments on the broker VM for an instant.

### Rolling out (one broker at a time)

Nothing here runs `apply` for you. Dev first, then prod.

1. In `envs/<env>.tfvars` set `mqtt_auth_mode = "dynsec"`; leave `pairing_provisioner_mode = "noop"`. `./tf.sh <env> plan`, review (broker metadata changes, a new secret, the broker secret gets the admin line), `./tf.sh <env> apply`. Nothing restarts yet: the startup script only runs on boot.
2. Reset **one** broker, wait, then the next:
   ```bash
   gcloud compute instances reset spottrack-<env>-broker-1 --zone us-central1-a
   # 1) the broker is healthy in the load balancer again (it stays unhealthy until the seeding is verified):
   gcloud compute backend-services get-health spottrack-<env>-mqtt-backend --region us-central1
   # 2) the backend sees it connected again (log line 'MQTT broker ssl://<ip>:8883 connected'):
   gcloud compute ssh spottrack-<env>-backend --zone us-central1-a --tunnel-through-iap -- \
     "sudo docker logs --since 5m spottrack 2>&1 | grep 'MQTT broker'"
   # 3) on the broker VM the log ends with 'broker-startup: broker up in dynsec mode':
   gcloud compute ssh spottrack-<env>-broker-1 --zone us-central1-a --tunnel-through-iap -- 'sudo journalctl -u google-startup-scripts --no-pager | tail -20'
   ```
   Only then reset broker-2, then broker-3. The two other brokers keep serving sensors meanwhile; resetting all three together takes MQTT down.
3. Set `pairing_provisioner_mode = "dynsec"`, `apply`, and redeploy the backend so the new env reaches the container: run the deploy workflow (it runs `scripts/deploy.sh` on the VM, which reads the new `app-env` metadata and the admin secret), or reset the backend VM (the startup script runs the `deploy-script` metadata). If the config is incomplete the app **refuses to start** with `pairing.provisioner.mode=dynsec but the configuration is incomplete: ...` (the previous container is restored by `deploy.sh`).
4. Verify (below).

Sensors listed in `mqtt_device_ids` keep working: they are created in the plugin with the `sensor` role if absent. A legacy sensor revoked later is **recreated on the next broker boot** while it is still listed; remove it from `mqtt_device_ids` once it is paired.

### Rollback

- **Provisioner only:** `pairing_provisioner_mode = "noop"`, apply, redeploy the backend. Brokers and the accounts already created are untouched.
- **Brokers back to static:** `mqtt_auth_mode = "static"`, apply, then reset the brokers one at a time as above. The accounts created at runtime by pairing are **lost** (the static mode only knows `mqtt_device_ids`); the plugin state stays in `/var/lib/mosquitto-dynsec` and is picked up again if you switch back. Do not leave `pairing_provisioner_mode = "dynsec"` with static brokers: the apply is rejected by the variable validation.

### Verify manually (issued credentials against the LB)

Issue a pairing (`POST /api/v1/monitoring/motion-sensors/<id>/pairing`, ADMIN) and take `deviceId` and `secret` from the QR payload (`host` is the balancer), then:

```bash
./tf.sh <env> output -raw mqtt_ca_cert > mqtt-ca.crt
# accepted: PUBACK 0 (16 = no subscriber right now, also fine)
mosquitto_pub -h <lb-ip> -p 8883 --cafile mqtt-ca.crt -V mqttv5 -u <device_id> -P <secret> -q 1 -d -t sensors/<device_id>/signal    -m '{"deviceId":"<device_id>","signalType":"MOTION","durationMs":800}'
mosquitto_pub -h <lb-ip> -p 8883 --cafile mqtt-ca.crt -V mqttv5 -u <device_id> -P <secret> -q 1 -d -t sensors/<device_id>/heartbeat -m '{}'
# refused: PUBACK 135
mosquitto_pub ... -t sensors/someone-else/signal -m x
mosquitto_pub ... -t other/topic -m x
# refused: 'Subscribed (mid: 1): 135'
mosquitto_sub -h <lb-ip> -p 8883 --cafile mqtt-ca.crt -V mqttv5 -u <device_id> -P <secret> -t '#' -C 1 -W 2 -d
# after regenerating the pairing the OLD secret gets CONNACK 135
```

Repeat against each broker's internal IP from the backend VM (`<broker-ip>` instead of `<lb-ip>`; the certificate covers them) because the balancer picks one broker per connection: a credential must work on all three.

### Local test procedure (Docker, checklist used for this PR)

Run on a laptop with Docker; it exercises the real startup script and the Java adapter, no GCP.

- [ ] A CA and a server certificate with SAN IPs of the three broker containers and `127.0.0.1`; a `docker network` with fixed IPs.
- [ ] Three `docker:dind` containers (`--privileged`, `-e DOCKER_TLS_CERTDIR=`), each with `eclipse-mosquitto:2.1.2-alpine` loaded (`docker save | docker exec -i vmN docker load`) and `bash` installed (`apk add bash curl`). The inner daemon takes ~15 s to come up.
- [ ] A fixture per broker: `attributes/` (`project-id`, `secret-prefix`, `mosquitto-image`, `mqtt-auth-mode`, `mqtt-backend-username`, `mqtt-dynsec-admin-username`, `mosquitto-conf`, `mqtt-ca-cert`, `mqtt-tls-cert`), `ip`, `secrets/` (`mqtt-tls-key`, `mqtt-broker-users` with the backend, admin and one legacy sensor).
- [ ] `docker exec vmN env BROKER_STARTUP_LOCAL_DIR=/fixture bash /broker-startup.sh` (the variable is a test hook: attributes, VM IP and secrets come from the fixture directory). First boot: `init`, seed, verify, open. Exit `0` and a `mosquitto` container published on `8883`.
- [ ] Run it again: the offline admin reset and the seeding are idempotent. Tamper first (add an ACL to `sensor`, set a default ACL to `allow`, remove the backend's role, change the admin password in the fixture) and check the script puts everything back.
- [ ] Failure: feed an invalid username (`printf 'bad\xffname:pw'`) or a wrong CA: exit `1`, message `the broker is NOT serving traffic`, no `mosquitto` container left.
- [ ] Java adapter, with the brokers' `8883` published on `127.0.0.1:18881-3`: `provision` creates the account on all three; `mosquitto_pub -V mqttv5` as that device gets PUBACK `0` on its own `signal`/`heartbeat` and `135` on another device's topic, on `other/topic` and on `subscribe '#'`; the backend account receives the messages on every broker.
- [ ] `revoke` while the device is connected: `disconnected: administrative action`, then CONNACK `135`; a second `revoke` is a no-op.
- [ ] `provision` with one or two brokers unreachable: succeeds, the account exists on the reachable ones and a WARN names the others. With all three unreachable: `BrokerProvisioningException`. Re-issuing with all up: the old secret gets CONNACK `135` on all three. `revoke` with one broker down: the others are cleaned and the exception is raised at the end.
- [ ] Simulated traffic with two brokers stopped: turning it on works; start them again and, within `simulation.reconcile-interval-ms` (or right when the backend reconnects to each of them), every simulated account exists on all three.
- [ ] Stop the three brokers, start them again: without restarting the backend, `GET /api/v1/monitoring/health` (or the log `MQTT broker ... connected, subscribed to [...]`) shows every broker connected within ~30 s, and signals are ingested again.
- [ ] Static mode regression (`mqtt-auth-mode=static` fixture): a legacy sensor publishes only to its own topics.

## Moving MySQL off the backend VM

Envs created before `database.tf` ran MySQL on the backend VM (`/mnt/data/mysql`). To move one, in this order:

```bash
ENV=dev; Z=us-central1-a
cd infra/terraform
./tf.sh $ENV apply   # creates the DB VM (empty) and points app-env at it; the running app keeps the old DB

# Stop writes, then copy the data across (MYSQL_ROOT_PASSWORD is already set inside each container).
gcloud compute ssh spottrack-$ENV-backend --zone $Z --tunnel-through-iap -- 'sudo docker stop spottrack'
gcloud compute ssh spottrack-$ENV-backend --zone $Z --tunnel-through-iap -- \
  'sudo docker exec mysql sh -c "exec mysqldump -uroot -p\"\$MYSQL_ROOT_PASSWORD\" --single-transaction --routines --triggers spottrack"' > spottrack.sql
gcloud compute ssh spottrack-$ENV-db --zone $Z --tunnel-through-iap -- \
  'sudo docker exec -i mysql sh -c "exec mysql -uroot -p\"\$MYSQL_ROOT_PASSWORD\" spottrack"' < spottrack.sql
```

Then re-run the deploy workflow (or `sudo bash -c "$(curl -sf -H Metadata-Flavor:Google http://metadata.google.internal/computeMetadata/v1/instance/attributes/deploy-script)"` on the backend VM): the new container reads the new `DATABASE_URL`. Once the app works, remove the old container with `sudo docker rm -f mysql` on the backend VM. Its files stay in `/mnt/data/mysql` as a fallback until you delete them.

If the backend VM reboots between the apply and the import, the app comes up against the empty DB VM; import and redeploy as above.

## Notes

- DB shell: `gcloud compute ssh spottrack-dev-db --zone us-central1-a --tunnel-through-iap`, then `sudo docker exec -it mysql mysql -u spottrack -p spottrack` (password: `gcloud secrets versions access latest --secret spottrack-dev-db-password`).
- `./tf.sh dev destroy` deletes the `db-data` disk, and the database with it. There are no automatic backups: dump it first if you need the data.
- The backend talks to the brokers by internal IP (same VPC). The emulator uses the `mqtt_lb_endpoint` output.
- Point the frontend's API base URL at the env's `api_url`. If the frontend moves to a new host, add it to `allowedOriginPatterns` in `WebConfig.java`.
