#!/bin/bash
# Install isolated loopback service only; HTTPS vhost integration is a separate reviewed step.
set -euo pipefail
cd -- "$(dirname -- "$0")"
[[ $EUID -eq 0 ]] || { echo 'Run as root';exit 1; }
[[ $# -eq 1 && -f "$1" ]] || { echo 'Usage: sudo bash install.sh /absolute/private/master.json';exit 1; }
master=$(realpath -- "$1")
[[ $(df -B1 --output=avail / | tail -1) -ge 1073741824 ]] || { echo 'BLOCKED: less than 1 GiB available';exit 1; }
for p in /opt/ape-ott-api /var/lib/ape-ott-api /etc/ape-ott-api.env /etc/systemd/system/ape-ott-api.service /etc/nginx/snippets/ape-ott-api.conf; do [[ ! -e "$p" ]] || { echo 'Existing installation; review before changing';exit 1; }; done
! ss -H -lnt 'sport = :8765' | grep -q . || { echo 'Port 8765 already used';exit 1; }
nginx -t
python3 - "$master" <<'PY'
import json,sys,hashlib
x=json.load(open(sys.argv[1],encoding='utf-8'));i=x['_meta']['integrity'];s=i['self_sha256'];i['self_sha256']=''
assert s==hashlib.sha256(json.dumps(x,sort_keys=True,separators=(',',':'),ensure_ascii=False,allow_nan=False).encode()).hexdigest()
assert len(x['profiles'])==12 and x['_meta']['ott_navigator_api']['revision']=='2.0.0'
PY
if ! id ape-ott-api >/dev/null 2>&1; then useradd --system --user-group --shell /usr/sbin/nologin --no-create-home ape-ott-api; fi
install -d -o root -g ape-ott-api -m 0750 /opt/ape-ott-api
install -o root -g ape-ott-api -m 0640 server.py runtime.py health-check.py /opt/ape-ott-api/
install -o root -g ape-ott-api -m 0640 "$master" /opt/ape-ott-api/APE-Fusion-Premium-OTT-API.json
install -m 0644 ape-ott-api.service /etc/systemd/system/ape-ott-api.service
(umask 077; python3 - <<'PY' > /etc/ape-ott-api.env
import secrets
for k in ('APE_WRITE_TOKEN','APE_READ_TOKEN','APE_AGENT_TOKEN'): print(k+'='+secrets.token_urlsafe(32))
PY
)
install -m 0644 nginx-ape-ott-api.conf /etc/nginx/snippets/ape-ott-api.conf
systemctl daemon-reload
systemctl enable --now ape-ott-api.service
sleep 1
systemctl is-active ape-ott-api.service
python3 /opt/ape-ott-api/health-check.py
echo 'Loopback ready; inspect and add HTTPS snippet only after nginx review. Tokens are private in /etc/ape-ott-api.env.'
