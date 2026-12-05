#!/bin/sh
# Daily database backup, kept 14 days. Run from the repository folder, e.g. from cron:
#   15 3 * * * cd /opt/sheet-report && deploy/backup.sh >> backups/backup.log 2>&1
# Copy the backups folder off the server too (e.g. to object storage): a backup on the same disk is not enough.
set -eu
mkdir -p backups
file="backups/sheetreport-$(date +%Y%m%d-%H%M%S).sql.gz"
docker compose -f docker-compose.prod.yml exec -T db sh -c 'pg_dump -U "$POSTGRES_USER" -d sheetreport --no-owner' | gzip > "$file"
find backups -name 'sheetreport-*.sql.gz' -mtime +14 -delete
echo "$(date) backup written: $file"
