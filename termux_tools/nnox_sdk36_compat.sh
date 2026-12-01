#!/data/data/com.termux/files/usr/bin/bash
HOST_SDK=$(getprop ro.build.version.sdk)
TARGET_SDK=36
[ "${HOST_SDK:-36}" -lt 36 ] && TARGET_SDK="${HOST_SDK:-35}"
echo "Host SDK: ${HOST_SDK:-36} -> Target SDK: $TARGET_SDK"
mkdir -p "$HOME/nnox_logs"
logcat -c && logcat -v time *:E *:W | grep -iE "nnox|blackbox|blastbuffer|renderthread|activitymanager|androidruntime|fatal" | tee -a "$HOME/nnox_logs/sdk36_compat.log"
