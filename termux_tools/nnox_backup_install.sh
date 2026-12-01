#!/data/data/com.termux/files/usr/bin/bash
BACKUP_DIR="/storage/emulated/0/DevicePhone/Backup"
STAGING_DIR="$HOME/nnox_staging"
mkdir -p "$STAGING_DIR"
case "$1" in
  access) termux-setup-storage; mkdir -p "$BACKUP_DIR" 2>/dev/null || true; echo "Backup dir: $BACKUP_DIR" ;;
  backup) APK=$(pm path "$2" 2>/dev/null | head -n 1 | sed "s/^package://"); mkdir -p "$BACKUP_DIR"; cp "$APK" "$BACKUP_DIR/${2}_$(date +%Y%m%d_%H%M%S).apk" && echo "Backed up $2" ;;
  install-backup) APK=$(ls -1t "$BACKUP_DIR"/*.apk 2>/dev/null | head -n 1); cp "$APK" "$STAGING_DIR/" && chmod 600 "$STAGING_DIR/$(basename "$APK")" && export NNOX_BLOCK_HOST_STORAGE=1; pm install -r "$STAGING_DIR/$(basename "$APK")" ;;
  install-device) cp "$2" "$STAGING_DIR/" && chmod 600 "$STAGING_DIR/$(basename "$2")" && export NNOX_BLOCK_HOST_STORAGE=1; pm install -r "$STAGING_DIR/$(basename "$2")" ;;
  *) echo "usage: $0 {access|backup <pkg>|install-backup|install-device <apk>}" ;;
esac
