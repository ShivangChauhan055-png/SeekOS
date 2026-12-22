Name: seekos
Version: %{seekos_version}
Release: 1
Summary: Offline desktop search for Java, notes and text PDFs
License: LicenseRef-SeekOS
ExclusiveArch: x86_64
Requires: gtk3, libX11, libXtst, libXi, libXrender, libXext, freetype, fontconfig, alsa-lib, libstdc++, glibc >= 2.38, zlib, libglvnd-glx
# Retain the tested bundled runtime verbatim, including internal JVM libraries.
AutoReqProv: no
%global __os_install_post %{nil}
%global debug_package %{nil}
%description
Search selected local folders using a persistent index and bundled Java runtime.
%install
mkdir -p "%{buildroot}"
cp -a "$SEEKOS_PAYLOAD/." "%{buildroot}/"
%files
%defattr(-,root,root,-)
/opt/seekos
/usr/share/applications/dev.seekos.SeekOS.desktop
