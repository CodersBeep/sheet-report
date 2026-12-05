#!/usr/bin/env bash
# Keep asking Oracle Cloud for an Always Free Ampere A1 instance until it has capacity.
#
# Mumbai (ap-mumbai-1) has one availability domain and free A1 capacity comes and goes,
# so the console often answers "Out of capacity". This retries the same launch on an
# interval and stops the moment one succeeds (or if the instance already exists).
#
# Needs: OCI CLI (`brew install oci-cli`) configured in ~/.oci/config (API key).
# Run:   caffeinate -i ./deploy/oracle-launch-retry.sh      # keeps the Mac awake
#
# Settings (env vars, all optional):
#   OCI_CLI_REGION   default ap-mumbai-1
#   COMPARTMENT_ID   default: the tenancy (root compartment) from ~/.oci/config
#   INSTANCE_NAME    default sheet-report
#   OCPUS / MEMORY_GB / BOOT_GB   default 4 / 24 / 100   (free limits: 4 OCPU, 24 GB, 200 GB)
#   SSH_PUBKEY       default ~/.ssh/sheetreport_oracle.pub
#   INTERVAL         seconds between tries, default 60 (don't go much lower: Oracle rate-limits)
#   SUBNET_ID        use an existing public subnet instead of creating sheet-report-vcn
set -euo pipefail

export OCI_CLI_REGION="${OCI_CLI_REGION:-ap-mumbai-1}"
export SUPPRESS_LABEL_WARNING=True
INSTANCE_NAME="${INSTANCE_NAME:-sheet-report}"
SHAPE="VM.Standard.A1.Flex"
OCPUS="${OCPUS:-4}"
MEMORY_GB="${MEMORY_GB:-24}"
BOOT_GB="${BOOT_GB:-100}"
SSH_PUBKEY="${SSH_PUBKEY:-$HOME/.ssh/sheetreport_oracle.pub}"
INTERVAL="${INTERVAL:-60}"
VCN_NAME="sheet-report-vcn"
SUBNET_NAME="sheet-report-public"

log() { printf '%s  %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*"; }
die() { log "ERROR: $*"; exit 1; }

command -v oci >/dev/null || die "oci CLI not found (brew install oci-cli)"
[ -f "$HOME/.oci/config" ] || die "~/.oci/config missing: set up an API key first"
[ -f "$SSH_PUBKEY" ] || die "SSH public key not found: $SSH_PUBKEY"

if [ -z "${COMPARTMENT_ID:-}" ]; then
  COMPARTMENT_ID="$(awk -F= '/^\[/{p=($0=="[DEFAULT]")} p && $1~/^tenancy/{gsub(/[ \t]/,"",$2); print $2; exit}' "$HOME/.oci/config")"
fi
[ -n "$COMPARTMENT_ID" ] || die "could not read tenancy from ~/.oci/config; set COMPARTMENT_ID"
C="$COMPARTMENT_ID"

existing_instance() {
  oci compute instance list --compartment-id "$C" --display-name "$INSTANCE_NAME" --all \
    --query "data[?\"lifecycle-state\"!='TERMINATED' && \"lifecycle-state\"!='TERMINATING'].id | [0]" \
    --raw-output 2>/dev/null || true
}

show_ip_and_exit() {
  local id="$1" ip
  log "Waiting for $id to be RUNNING..."
  oci compute instance get --instance-id "$id" --wait-for-state RUNNING --max-wait-seconds 900 >/dev/null || true
  ip="$(oci compute instance list-vnics --instance-id "$id" --query 'data[0]."public-ip"' --raw-output 2>/dev/null || true)"
  log "Instance: $id"
  log "Public IP: ${ip:-<none yet: check the console>}"
  [ -n "$ip" ] && log "SSH: ssh -i ${SSH_PUBKEY%.pub} ubuntu@$ip"
  command -v osascript >/dev/null && osascript -e "display notification \"Public IP: ${ip:-pending}\" with title \"Oracle instance $INSTANCE_NAME is up\"" || true
  exit 0
}

# 0. Already have one? Then there's nothing to do (avoids duplicates on re-runs).
id="$(existing_instance)"
if [ -n "$id" ] && [ "$id" != "null" ]; then
  log "Instance '$INSTANCE_NAME' already exists."
  show_ip_and_exit "$id"
fi

# 1. Network (one-time): VCN + internet gateway + default route + public subnet.
if [ -z "${SUBNET_ID:-}" ]; then
  VCN_ID="$(oci network vcn list --compartment-id "$C" --display-name "$VCN_NAME" \
    --lifecycle-state AVAILABLE --query 'data[0].id' --raw-output 2>/dev/null || true)"
  if [ -z "$VCN_ID" ] || [ "$VCN_ID" = "null" ]; then
    log "Creating VCN $VCN_NAME (10.0.0.0/16)..."
    VCN_ID="$(oci network vcn create --compartment-id "$C" --display-name "$VCN_NAME" \
      --cidr-blocks '["10.0.0.0/16"]' --dns-label sheetreport \
      --wait-for-state AVAILABLE --query 'data.id' --raw-output)"
  fi

  IGW_ID="$(oci network internet-gateway list --compartment-id "$C" --vcn-id "$VCN_ID" \
    --query 'data[0].id' --raw-output 2>/dev/null || true)"
  if [ -z "$IGW_ID" ] || [ "$IGW_ID" = "null" ]; then
    log "Creating internet gateway..."
    IGW_ID="$(oci network internet-gateway create --compartment-id "$C" --vcn-id "$VCN_ID" \
      --is-enabled true --display-name "${VCN_NAME}-igw" \
      --wait-for-state AVAILABLE --query 'data.id' --raw-output)"
    RT_ID="$(oci network vcn get --vcn-id "$VCN_ID" --query 'data."default-route-table-id"' --raw-output)"
    oci network route-table update --rt-id "$RT_ID" --force \
      --route-rules "[{\"destination\":\"0.0.0.0/0\",\"destinationType\":\"CIDR_BLOCK\",\"networkEntityId\":\"$IGW_ID\"}]" >/dev/null
  fi

  SUBNET_ID="$(oci network subnet list --compartment-id "$C" --vcn-id "$VCN_ID" \
    --display-name "$SUBNET_NAME" --query 'data[0].id' --raw-output 2>/dev/null || true)"
  if [ -z "$SUBNET_ID" ] || [ "$SUBNET_ID" = "null" ]; then
    log "Creating public subnet 10.0.0.0/24..."
    SUBNET_ID="$(oci network subnet create --compartment-id "$C" --vcn-id "$VCN_ID" \
      --cidr-block 10.0.0.0/24 --display-name "$SUBNET_NAME" --dns-label public \
      --wait-for-state AVAILABLE --query 'data.id' --raw-output)"
  fi
fi

# 2. Availability domain and latest Ubuntu 24.04 build for the A1 (ARM) shape.
AD="$(oci iam availability-domain list --compartment-id "$C" --query 'data[0].name' --raw-output)"
IMAGE_ID="$(oci compute image list --compartment-id "$C" --operating-system "Canonical Ubuntu" \
  --operating-system-version "24.04" --shape "$SHAPE" --sort-by TIMECREATED --sort-order DESC \
  --query 'data[0].id' --raw-output)"
[ -n "$IMAGE_ID" ] && [ "$IMAGE_ID" != "null" ] || die "no Ubuntu 24.04 image found for $SHAPE"

log "Region $OCI_CLI_REGION, AD $AD"
log "Shape $SHAPE ${OCPUS} OCPU / ${MEMORY_GB} GB, boot ${BOOT_GB} GB, every ${INTERVAL}s"

# 3. Retry loop.
attempt=0
wait_s="$INTERVAL"
while :; do
  attempt=$((attempt + 1))
  if out="$(oci compute instance launch \
      --availability-domain "$AD" --compartment-id "$C" \
      --shape "$SHAPE" --shape-config "{\"ocpus\":$OCPUS,\"memoryInGBs\":$MEMORY_GB}" \
      --image-id "$IMAGE_ID" --boot-volume-size-in-gbs "$BOOT_GB" \
      --subnet-id "$SUBNET_ID" --assign-public-ip true \
      --display-name "$INSTANCE_NAME" --ssh-authorized-keys-file "$SSH_PUBKEY" \
      --query 'data.id' --raw-output 2>&1)"; then
    log "Attempt $attempt: launched!"
    show_ip_and_exit "$out"
  fi

  if echo "$out" | grep -qiE 'out of (host )?capacity|InternalError'; then
    log "Attempt $attempt: out of capacity, retrying in ${wait_s}s"
    wait_s="$INTERVAL"
  elif echo "$out" | grep -qiE 'TooManyRequests|429'; then
    wait_s=$((wait_s * 2)); [ "$wait_s" -gt 600 ] && wait_s=600
    log "Attempt $attempt: rate-limited, backing off to ${wait_s}s"
  else
    # Anything else (auth, limits, bad parameter) will not fix itself by retrying.
    echo "$out" >&2
    # A launch that timed out client-side may still have gone through.
    id="$(existing_instance)"
    [ -n "$id" ] && [ "$id" != "null" ] && show_ip_and_exit "$id"
    die "attempt $attempt failed with an error that retrying won't fix (see above)"
  fi
  sleep "$wait_s"
done
