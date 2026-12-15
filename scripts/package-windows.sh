#!/usr/bin/env bash
#
# Builds the Windows MSI from the Compose app image.
#
# Why this script exists: jpackage cannot finish its MSI step in this
# environment because light.exe runs ICE validation, which needs the Windows
# Installer service. The app image it produces first is fine, so we let
# jpackage fail at the light step and then link the MSI ourselves with -sval.
#
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

APP="desktop-app/build/compose/binaries/main/app/MijianKeepass"
# Read the version from the Gradle config so the two cannot drift apart.
# MSI major upgrades only replace an installed copy when this number grows;
# rebuilding the same version yields "another version of this product is
# already installed" (1638) because jpackage picks a new ProductCode each time.
VERSION="$(sed -n 's/.*packageVersion = "\([^"]*\)".*/\1/p' desktop-app/build.gradle.kts | head -1)"
if [ -z "$VERSION" ]; then
  echo "error: packageVersion not found in desktop-app/build.gradle.kts"
  exit 1
fi
UPGRADE_UUID="6f1f4c62-5c2b-4f9a-9f4e-2b0d6c0e7a11"
WIX_DIR="$ROOT/build/wix311"
TMP_INPUT="$ROOT/.tmp-msi-input"
TMP_JP="$ROOT/.tmp-jp-msi"
DEST="$ROOT/desktop-app/build/dist-msi"

if [ ! -d "$APP" ]; then
  echo "error: app image missing. run:"
  echo "  ./gradlew :desktop-app:createDistributable -x downloadWix"
  exit 1
fi

if [ ! -x "$WIX_DIR/light.exe" ]; then
  echo "error: WiX not found in $WIX_DIR"
  echo "  see docs/multiplatform-migration-plan.md section 2.6"
  exit 1
fi

# The whole app directory is required. skiko-windows-x64.dll and icudtl.dat are
# native dependencies; shipping only the jars makes the installed app fail with
# "Failed to launch JVM".
rm -rf "$TMP_INPUT"
mkdir -p "$TMP_INPUT"
cp -r "$APP/app/." "$TMP_INPUT/"
rm -f "$TMP_INPUT/MijianKeepass.cfg"

MAIN_JAR="$(ls "$APP/app" | grep -E '^desktop-app.*\.jar$' | head -1)"
if [ -z "$MAIN_JAR" ]; then
  echo "error: main jar not found in $APP/app"
  exit 1
fi

rm -rf "$TMP_JP" "$DEST"
mkdir -p "$DEST"
export PATH="$WIX_DIR:$PATH"

echo "packaging $MAIN_JAR"
set +e
jpackage --type msi \
  --name MijianKeepass \
  --app-version "$VERSION" \
  --input "$(cygpath -w "$TMP_INPUT")" \
  --main-jar "$MAIN_JAR" \
  --main-class com.mijian.keepass.desktop.MainKt \
  --runtime-image "$APP/runtime" \
  --java-options '-Dcompose.application.resources.dir=$APPDIR/resources' \
  --java-options '-Dcompose.application.configure.swing.globals=true' \
  --java-options '-Dskiko.library.path=$APPDIR' \
  --icon "$(cygpath -w "$ROOT/desktop-app/icons/app.ico")" \
  --dest "$(cygpath -w "$DEST")" \
  --win-dir-chooser \
  --win-menu \
  --win-shortcut \
  --win-upgrade-uuid "$UPGRADE_UUID" \
  --vendor "Mijian" \
  --description "KeePass KDBX password manager" \
  --temp "$(cygpath -w "$TMP_JP")"
JPACKAGE_EXIT=$?
set -e

if [ ! -f "$TMP_JP/wixobj/main.wixobj" ]; then
  echo "error: jpackage produced no wixobj (exit $JPACKAGE_EXIT)"
  exit 1
fi

# Remember the install directory across upgrades.
# jpackage picks a new ProductCode per run and always defaults to the same
# directory, so a major upgrade lands back on C:. Patch the generated main.wxs
# to read/write the chosen directory in the registry, then recompile it with
# the same -d variables jpackage uses (WinMsiBundler.prepareMainProjectFile).
MAIN_WXS="$TMP_JP/config/main.wxs"
MAIN_OBJ="$TMP_JP/wixobj/main.wixobj"
if [ -f "$MAIN_WXS" ] && [ -f "$MAIN_OBJ" ]; then
  cp "$MAIN_OBJ" "$MAIN_OBJ.orig"
  if python "$(cygpath -w "$ROOT/scripts/patch-main-wxs.py")" "$(cygpath -w "$MAIN_WXS")"; then
    PRODUCT_CODE="$(python -c 'import uuid; print(uuid.uuid4())')"
    APP_SIZE_KB="$(du -sk "$APP" | cut -f1)"
    if candle.exe -nologo "$(cygpath -w "$MAIN_WXS")" \
      -ext WixUtilExtension \
      -arch x64 \
      -out "$(cygpath -w "$MAIN_OBJ")" \
      -dJpProductCode="$PRODUCT_CODE" \
      -dJpProductUpgradeCode="$UPGRADE_UUID" \
      -dJpAllowUpgrades=yes \
      -dJpAllowDowngrades=yes \
      -dJpAppName="MijianKeepass" \
      -dJpAppDescription="KeePass KDBX password manager" \
      -dJpAppVendor="Mijian" \
      -dJpAppVersion="$VERSION" \
      -dJpIsSystemWide=yes \
      -dJpIcon="$(cygpath -w "$TMP_JP/icons/MijianKeepass.ico")" \
      -dJpAppSizeKb="$APP_SIZE_KB" \
      -dJpConfigDir="$(cygpath -w "$TMP_JP/config")"; then
      echo "main.wxs recompiled with install-dir memory"
    else
      echo "warning: candle failed, using jpackage's original main.wixobj"
      cp "$MAIN_OBJ.orig" "$MAIN_OBJ"
    fi
  fi
fi

echo "linking MSI with -sval"
light.exe -nologo -sval -spdb \
  -ext WixUtilExtension \
  -out "$(cygpath -w "$DEST/MijianKeepass-$VERSION.msi")" \
  -ext WixUIExtension \
  -b "$(cygpath -w "$TMP_JP/config")" \
  -loc "$(cygpath -w "$TMP_JP/config/MsiInstallerStrings_en.wxl")" \
  -loc "$(cygpath -w "$TMP_JP/config/MsiInstallerStrings_zh_CN.wxl")" \
  -cultures:zh-cn \
  "$(cygpath -w "$TMP_JP/wixobj/main.wixobj")" \
  "$(cygpath -w "$TMP_JP/wixobj/bundle.wixobj")" \
  "$(cygpath -w "$TMP_JP/wixobj/ui.wixobj")" \
  "$(cygpath -w "$TMP_JP/wixobj/InstallDirNotEmptyDlg.wixobj")"

rm -rf "$TMP_JP" "$TMP_INPUT"
ls -lh "$DEST"
