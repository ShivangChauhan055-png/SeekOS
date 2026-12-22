# Installing, updating and removing SeekOS

Use only a package built for your CPU and operating system. This is an unsigned review build. [Check what was exercised](VALIDATION.md) and verify the supplied SHA-256 manifest before opening any binary. The native launcher includes Java 21 and JavaFX. End users do not need a development kit, Maven, IntelliJ or a login. The machine must allow the native libraries to load and the local profile and temporary directories to be writable. Keep desktop security protections enabled.

## macOS · Apple Silicon

Build on a native arm64 Mac with the [packaging guide](PACKAGING.md). For an approved artifact, verify the hash, open `SeekOS-1.0.0-macos-arm64.dmg`, then drag SeekOS.app to Applications. Launch from Finder. The portable alternative is the extracted .app bundle. Keep the whole bundle together. No Developer ID or notarization is supplied. Gatekeeper can block an unsigned download. If blocked, stop and use a trusted locally built image or obtain an approved signed build. Do not change global security settings.

Quit the application and eject the mounted disk image. To uninstall, move only the installed SeekOS.app to Trash. The profile is separate in `~/Library/Application Support/SeekOS`.

## Windows · x64

Choose **one** of `SeekOS-1.0.0-windows-x64-setup.exe` or `SeekOS-1.0.0-windows-x64-setup.msi`. Run the wizard under your own account. Use the Start menu and optional desktop shortcut. For a portable build extract the complete app-image ZIP and launch `SeekOS\SeekOS.exe`. The EXE inside that folder starts the app. Keep app and runtime directories beside it. SmartScreen may warn about an unknown publisher. Check the source and hash. Stop if your policy blocks execution.

Quit SeekOS. In Settings → Apps → Installed apps choose SeekOS → Uninstall, or remove only the portable extraction. Data stays in `%LOCALAPPDATA%\SeekOS`. The two installers target the same product. Test them in separate disposable Windows environments.

## Linux · x86_64 glibc

Use a graphical desktop with GTK 3, X11 or XWayland, working fonts, fontconfig, ALSA and OpenGL libraries. Use a recent system such as Debian 13 or Ubuntu 24.04 for the DEB. Verify compatibility on the intended distribution. A system package installation needs administrator authorization. Run the app as a normal user. These packages use `/opt/seekos` and a desktop entry in `/usr/share/applications`.

**Portable directory** · Extract into a new location. This is a jpackage application image distributed as a tar archive.

```sh
destination="$(mktemp -d)"
tar -xzf SeekOS-1.0.0-linux-x86_64-app-image.tar.gz -C "$destination"
"$destination/SeekOS/bin/SeekOS"
```

**Debian or Ubuntu** · From the folder containing the verified DEB

```sh
dpkg-deb -f SeekOS-1.0.0-linux-x86_64.deb Package Version Architecture Depends
sudo apt install ./SeekOS-1.0.0-linux-x86_64.deb
/opt/seekos/bin/SeekOS
```

After quitting, uninstall that test installation with `sudo apt remove seekos`.

**Fedora** · After building the RPM in the Linux job

```sh
rpm -qpi SeekOS-1.0.0-linux-x86_64.rpm
sudo dnf install ./SeekOS-1.0.0-linux-x86_64.rpm
/opt/seekos/bin/SeekOS
```

After quitting, uninstall that test installation with `sudo dnf remove seekos`. For the portable copy, remove only its own application directory. Data stays in `$XDG_DATA_HOME/seekos` or `~/.local/share/seekos`.

## Updates, rollback and privacy

1. Quit all windows and writers. Copy the complete data directory, including index.sqlite, any matching WAL/SHM sidecars, desktop.properties and demo files. Keep backups private and outside the installation. Check for an explicit `SEEKOS_HOME` override first.
2. Update the application using the same package family or switch to a separately extracted image. Start with an isolated copy of the backup if needed. Schema v2 is unchanged. A restored index still references its original absolute folder paths. Avoid sharing an active database between programs.
3. Verify folders, preferences, a known query and pause/resume before removing the previous binary. For recovery, quit and return to the prior binary with a separate intact backup.
4. The profile is stored separately and is intended to survive removal. Verify retention on the target OS. The local database can contain readable extracted content, paths and code symbols. Preferences can include stars, recent files and optional history. If you intend to erase local data, first inspect the exact directory in Settings and preserve any files you need. Never delete an indexed source folder as part of removing SeekOS.

## Smoke checklist on a disposable host

- Start with no installed Java required and networking disconnected. Confirm the logo, empty library and Settings → About version. Try demo, wait for 3 folders and 9 indexed files. Search `binary search`. Expect 6 hits, BinarySearch.java line 3 first and Algorithms.pdf page 2.
- Confirm `getOrDefault` gives 3, `calls:getOrDefault` gives 2, `method:getOrDefault` gives 1 and `deadlock type:pdf` opens page 3. Toggle themes and open Performance. Alternate two queries and observe a cache hit. Confirm the Java and PDF readers, keyboard shortcuts and external reveal where supported.
- Add a temporary folder. Create a UTF-8 note, search for a unique word, edit, rename and delete. Watch the query refresh. Pause, create a note and resume. Remove that folder from SeekOS and verify the file remains.
- Quit normally. Reopen the same profile and check preferences, persistence and lock release. Uninstall only the disposable installation, then check original notes and profile files. Record the actual OS, architecture, package hash, launch mode, warnings and result.
