#!/usr/bin/env python
"""
Patch jpackage's generated main.wxs so the next MSI install reuses the
install directory chosen last time.

What is added (inside <Product>):

  * MJ_PREV_INSTALL_DIR  - RegistrySearch of
    HKLM\\Software\\Mijian\\MijianKeepassSettings\\InstallDir (raw)
  * SetProperty INSTALLDIR = [MJ_PREV_INSTALL_DIR] before CostFinalize
    (both UI and execute sequences), enabled only when the search hit
  * Component MjInstallDirMarker under DIRECTORY INSTALLDIR that writes
    [INSTALLDIR] back to the same registry value, with Permanent="yes"
    so the value survives the RemoveExistingProducts step of the next
    major upgrade. Without Permanent the old product's uninstall would
    delete the value before AppSearch runs (RemoveExistingProducts sits
    before CostInitialize in jpackage's template).

Exit codes: 0 = patched, 2 = anchors missing (skip), anything else = error.
"""
import sys

MARKER = "MjInstallDirMarker"
GUID = "{8E0F2C1A-3B4D-4E5F-9A6B-7C8D9E0F1A2B}"
REG_KEY = r"Software\Mijian\MijianKeepassSettings"

FEATURE_ANCHOR = '<ComponentGroupRef Id="Shortcuts"/>'
PRODUCT_END_ANCHOR = "  </Product>"

BLOCK = """\
    <!-- Mijian: remember the install directory across upgrades -->
    <Property Id="MJ_PREV_INSTALL_DIR">
      <RegistrySearch Id="MjPrevInstallDirSearch" Root="HKLM" Key="{key}" Name="InstallDir" Type="raw" />
    </Property>
    <SetProperty Id="INSTALLDIR" Value="[MJ_PREV_INSTALL_DIR]" Before="CostFinalize" Sequence="both">MJ_PREV_INSTALL_DIR</SetProperty>
    <DirectoryRef Id="INSTALLDIR">
      <Component Id="MjInstallDirMarker" Guid="{guid}" Permanent="yes">
        <RegistryValue Root="HKLM" Key="{key}" Name="InstallDir" Type="string" Value="[INSTALLDIR]" KeyPath="yes" />
      </Component>
    </DirectoryRef>
""".format(key=REG_KEY, guid=GUID)


def main():
    if len(sys.argv) != 2:
        print("usage: patch-main-wxs.py <main.wxs>", file=sys.stderr)
        return 1

    path = sys.argv[1]
    with open(path, "r", encoding="utf-8") as f:
        src = f.read()

    if MARKER in src:
        print("already patched")
        return 0

    if FEATURE_ANCHOR not in src:
        print("skip: feature anchor not found", file=sys.stderr)
        return 2
    if PRODUCT_END_ANCHOR not in src:
        print("skip: product end anchor not found", file=sys.stderr)
        return 2

    src = src.replace(
        FEATURE_ANCHOR,
        '<ComponentRef Id="MjInstallDirMarker"/>\n      ' + FEATURE_ANCHOR,
        1,
    )
    src = src.replace(PRODUCT_END_ANCHOR, BLOCK + PRODUCT_END_ANCHOR, 1)

    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(src)

    print("patched " + path)
    return 0


if __name__ == "__main__":
    sys.exit(main())
