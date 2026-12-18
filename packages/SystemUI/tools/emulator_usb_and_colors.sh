#!/usr/bin/env bash
# Tries the USB-C port tile and the three color combo on a running emulator (eng/userdebug).
#
#   usb-add      puts the usb_port tile into Quick Settings
#   usb*         the port settings are protected from the shell: try the tile by hand
#   combo H1 H2 H3  applies three colors, as hex without #, e.g. combo 4285F4 EA4335 FBBC05
#   combo-open   opens the three color screen
#   push         pushes the built SystemUI, ThemePicker and framework only (see README below)
set -euo pipefail
adb root >/dev/null
g() { adb shell settings "$@"; }
case "${1:-}" in
usb-add)
  cur=$(g get secure sysui_qs_tiles)
  [[ "$cur" == *usb_port* ]] || g put secure sysui_qs_tiles "$cur,usb_port"
  echo "tiles: $(g get secure sysui_qs_tiles)" ;;
usb|usb-timer|usb-show)
  # These settings are protected (only SystemUI and Settings may use them), so the shell is
  # denied. Test the tile itself: tap it, long press it, and watch it change.
  echo "usb_port settings are protected; use the tile (tap = toggle, long press = dialog)"
  adb shell dumpsys activity service SystemUIService | grep -i "usb_port" | head -5 ;;
combo)
  json=$(g get secure theme_customization_overlay_packages)
  [[ "$json" == null || -z "$json" ]] && json='{}'
  json=$(python3 - "$json" "$2" "$3" "$4" <<'PY'
import json,sys
j=json.loads(sys.argv[1]); h=sys.argv[2:5]
j["android.theme.customization.system_palette"]=h[0]
j["android.theme.customization.accent_color"]=h[0]
j["android.theme.customization.seed_secondary"]=h[1]
j["android.theme.customization.seed_tertiary"]=h[2]
j["android.theme.customization.color_source"]="preset"
j.setdefault("android.theme.customization.theme_style","TONAL_SPOT")
print(json.dumps(j))
PY
)
  g put secure theme_customization_overlay_packages "$json"
  echo "applied: $json" ;;
combo-open)
  adb shell am start -n com.android.wallpaper/com.android.customization.picker.combo.CustomColorComboActivity ;;
push)
  adb remount >/dev/null || { adb disable-verity; adb reboot; adb wait-for-device; adb root; adb remount; }
  adb sync system_ext product system   # only the files that changed
  adb shell killall com.android.systemui || true ;;
*) sed -n 2,11p "$0"; exit 1 ;;
esac
