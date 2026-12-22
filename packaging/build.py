"""Build on the target OS. Python 3.10+ standard library only."""
import argparse
import hashlib
import os
from pathlib import Path
import platform
import plistlib
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parent.parent
TOOLS = ROOT / "packaging"
BUILD = ROOT / "target"
OUT = BUILD / "release"
VERSION = ET.parse(ROOT / "pom.xml").findtext("{*}version")
MAIN = "dev.seekos.desktop.DesktopLauncher"
JAR = "seekos-desktop.jar"
BUNDLE = "dev.seekos.desktop"
UPGRADE = "a705367e-00be-4b57-90c8-9c6735d37356"
MODULES = "javafx.controls,java.se,jdk.unsupported,jdk.unsupported.desktop,jdk.charsets,jdk.localedata,jdk.zipfs,jdk.crypto.ec,jdk.accessibility"
HOSTS = {
    ("Linux", "x86_64"): ("linux-x86_64", "linux", "Linux/x86_64", "png", ("deb", "rpm")),
    ("Darwin", "arm64"): ("macos-arm64", "mac-aarch64", "Mac/aarch64", "icns", ("dmg",)),
    ("Windows", "amd64"): ("windows-x64", "win", "Windows/x86_64", "ico", ("msi", "exe")),
}
SYSTEM = platform.system()
WINDOWS = SYSTEM == "Windows"
MAC = SYSTEM == "Darwin"
LOG = []


def check(condition, message):
    if not condition:
        raise RuntimeError(message)


def report(line):
    print(line, flush=True)
    LOG.append(line)


def run(cmd, **kwargs):
    subprocess.run(cmd, check=True, cwd=ROOT, **kwargs)


def output(*cmd):
    return subprocess.check_output(cmd, text=True, stderr=subprocess.STDOUT).strip()


def digest(path):
    sha = hashlib.sha256()
    with path.open("rb") as f:
        for data in iter(lambda: f.read(1024 * 1024), b""):
            sha.update(data)
    return sha.hexdigest()


def host_info():
    machine = platform.machine().lower()
    check((SYSTEM, machine) in HOSTS, f"Unsupported native host {SYSTEM} {machine}")
    return HOSTS[SYSTEM, machine]


def preflight(formats):
    label, fx, sqlite, ext, _ = host_info()
    check(re.fullmatch(r"\d+\.\d+\.\d+", VERSION), "Expected a numeric Maven version")
    home = Path(os.environ.get("JAVA_HOME", "")).resolve()
    java = home / "bin" / ("java.exe" if WINDOWS else "java")
    jp = java.with_name("jpackage.exe" if WINDOWS else "jpackage")
    check(java.is_file() and jp.is_file(), "Set JAVA_HOME to a full JDK 21 with jpackage")
    props = output(java, "-XshowSettings:properties", "-version")
    arch = "aarch64" if MAC else "amd64"
    check(f"os.arch = {arch}" in props and "java.specification.version = 21" in props,
          f"Use native {arch} JDK 21")
    jpv = output(jp, "--version")
    check(jpv.startswith("21.") or jpv == "21", "Use JDK 21 jpackage")
    report(f"SeekOS {VERSION} / {label} / jpackage {jpv} / JavaFX {fx}")
    check((home / "jmods/java.base.jmod").is_file(), "Install the full JDK 21 including jmods")
    if MAC:
        check(output("uname", "-m") == "arm64", "Use an Apple Silicon shell")
        if formats:
            output("xcode-select", "-p")
            check(shutil.which("hdiutil"), "Install Xcode command line tools")
    if WINDOWS and formats:
        for name in ("candle", "light"):
            tool = shutil.which(name)
            check(tool, "Add WiX 3.14.1 bin to PATH")
            line = output(tool, "-?").splitlines()[0]
            check("3.14.1." in line, f"Expected WiX 3.14.1 for {name}")
            report(line)
    for fmt, command in [("deb", "dpkg-deb"), ("rpm", "rpmbuild"), ("rpm", "rpm")]:
        if fmt in formats:
            check(shutil.which(command), f"Install {command} to build {fmt}")
            report(output(command, "--version").splitlines()[0])
    return jp, TOOLS / "icons" / ("SeekOS." + ext)


def stage(repo):
    """Use the exact runtime closure Maven calculated, excluding empty OpenJFX marker jars."""
    _, fx, sqlite, _, _ = host_info()
    folder = BUILD / "desktop-input"
    folder.mkdir()
    fx_path = BUILD / "fx-modules"
    fx_path.mkdir()
    with zipfile.ZipFile(BUILD / JAR) as jar:
        manifest = jar.read("META-INF/MANIFEST.MF").decode().replace("\r\n ", "")
        check("Main-Class: " + MAIN in manifest, "Incorrect desktop entry point")
        dependencies = re.search(r"(?m)^Class-Path: (.+)$", manifest).group(1).split()
        check("version=" + VERSION in jar.read("desktop/version.properties").decode(), "Version mismatch")
        # jpackage supplies its own flat classpath. Do not carry repository-relative URLs into the image.
        with zipfile.ZipFile(folder / JAR, "w") as out:
            for item in jar.infolist():
                data = jar.read(item)
                if item.filename == "META-INF/MANIFEST.MF":
                    data = re.sub(r"(?m)^Class-Path: .+\n", "", manifest).encode()
                out.writestr(item, data)
    modules = set()
    for rel in dependencies:
        path = repo / rel
        check(path.is_file() and not Path(rel).is_absolute() and ".." not in Path(rel).parts,
              f"Missing Maven runtime artifact {Path(rel).name}. Check the local repository.")
        dest = folder / path.name
        check(not dest.exists(), "Duplicate runtime JAR " + path.name)
        if rel.startswith("org/openjfx/"):
            if re.fullmatch(r"javafx-\w+-[\d.]+\.jar", path.name):
                with zipfile.ZipFile(path) as jar:
                    check(not any(n.endswith(".class") for n in jar.namelist()), "Unexpected generic JavaFX JAR")
                continue
            check(path.name.endswith("-" + fx + ".jar"), "Foreign JavaFX classifier " + path.name)
            modules.add(path.name.split("-")[1])
            dest = fx_path / path.name
        if rel.startswith("org/xerial/"):
            with zipfile.ZipFile(path) as jar:
                check(any(p.startswith(f"org/sqlite/native/{sqlite}/") and not p.endswith("/")
                          for p in jar.namelist()), "Missing native SQLite library")
                check("META-INF/services/java.sql.Driver" in jar.namelist(), "Missing JDBC provider")
        shutil.copyfile(path, dest)
    check(modules == {"base", "controls", "graphics"}, "Missing JavaFX modules")
    shutil.copyfile(ROOT / "THIRD_PARTY_NOTICES.md", folder / "THIRD_PARTY_NOTICES.md")
    shutil.copytree(ROOT / "licenses", folder / "licenses")
    report(f"Staged {len(list(folder.glob('*.jar')))} application and dependency JARs")
    return folder


def launcher(image):
    return image / ("Contents/MacOS/SeekOS" if MAC else "SeekOS.exe" if WINDOWS else "bin/SeekOS")


def smoke(image, gui):
    """Run outside the checkout. A Windows GUI launcher may have no stdout, so require a success file."""
    with tempfile.TemporaryDirectory(prefix="SeekOS check ") as work:
        temp = Path(work)
        env = os.environ.copy()
        for key in ("JAVA_HOME", "JDK_HOME", "JRE_HOME", "CLASSPATH", "JAVA_TOOL_OPTIONS",
                    "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "MAVEN_OPTS", "MAVEN_ARGS"):
            env.pop(key, None)
        env["PATH"] = str(Path(env["SystemRoot"]) / "System32") if WINDOWS else str(temp)
        check(not shutil.which("java", path=env["PATH"]), "External Java still on smoke PATH")
        for flag in (["--self-test", "--smoke-window"] if gui else ["--self-test"]):
            profile = temp / ("Café " + flag[2:])
            env["SEEKOS_HOME"] = str(profile)
            subprocess.run([launcher(image), flag], env=env, cwd=temp, timeout=75, check=True)
            check((profile / "passed.txt").read_text() == f"SeekOS {VERSION} {flag} PASS", "Missing smoke evidence")
            report(f"PASS {flag} / isolated profile, no Java on PATH")
    if not gui:
        report("Window smoke not requested")


def inspect_image(image, icon):
    check(launcher(image).is_file(), "Missing native launcher")
    app = image / ("Contents/app" if MAC else "app" if WINDOWS else "lib/app")
    cfg = (app / "SeekOS.cfg").read_text(encoding="utf-8")
    check(MAIN in cfg and JAR in cfg and "seekos.jar" not in cfg, "Invalid desktop classpath")
    check(all(p.name in cfg for p in app.glob("*.jar")), "Incomplete application classpath")
    check(str(ROOT) not in cfg, "Build directory leaked into launcher")
    runtime = image / ("Contents/runtime/Contents/Home" if MAC else "runtime" if WINDOWS else "lib/runtime")
    jvm = runtime / ("lib/server/libjvm.dylib" if MAC else "bin/server/jvm.dll" if WINDOWS else "lib/server/libjvm.so")
    check(jvm.is_file() and (runtime / "legal").is_dir(), "Missing JVM or license directory")
    linked = (runtime / "release").read_text(encoding="utf-8")
    for module in ["java.sql", "java.desktop", "javafx.controls", "javafx.graphics", "javafx.base"]:
        check(module in linked, "Missing runtime module " + module)
    check(not list(app.glob("javafx-*.jar")), "JavaFX module duplication")
    if MAC:
        with (image / "Contents/Info.plist").open("rb") as f:
            info = plistlib.load(f)
        check(info["CFBundleIdentifier"] == BUNDLE and info["CFBundleShortVersionString"] == VERSION,
              "macOS bundle metadata mismatch")
        check("arm64" in output("file", launcher(image)), "Expected arm64 Mach-O")
        check(any((image / "Contents/Resources").glob("*.icns")), "Missing bundle icon")
    elif WINDOWS:
        run(["powershell.exe", "-NoProfile", "-File", TOOLS / "inspect.ps1", launcher(image), VERSION])
    else:
        check((image / "lib/SeekOS.png").read_bytes() == icon.read_bytes(), "Linux icon mismatch")
        check(launcher(image).read_bytes()[18:20] == b">\0", "Expected x86_64 ELF")
    report("PASS launcher, bundled runtime, platform metadata and icon")


def image_build(jp, icon, staging):
    dest = BUILD / "image"
    args = [jp, "--type", "app-image", "--dest", dest, "--name", "SeekOS", "--app-version", VERSION,
            "--vendor", "SeekOS", "--description", "Offline search for source code and documents",
            "--input", staging, "--main-jar", JAR, "--main-class", MAIN, "--icon", icon,
            "--module-path", os.pathsep.join([str(jp.parent.parent / "jmods"), str(BUILD / "fx-modules")]),
            "--add-modules", MODULES, "--java-options", "-Dfile.encoding=UTF-8"]
    if MAC:
        args += ["--mac-package-identifier", BUNDLE, "--mac-package-name", "SeekOS"]
    run(args)
    image = dest / ("SeekOS.app" if MAC else "SeekOS")
    inspect_image(image, icon)
    return image


def archive(image, base):
    if WINDOWS:
        target = OUT / (base + "-app-image.zip")
        with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as z:
            for path in sorted(image.rglob("*")):
                check(not path.is_symlink(), "Unexpected link in Windows image")
                z.write(path, path.relative_to(image.parent))
    else:
        target = OUT / (base + "-app-image.tar.gz")
        with tarfile.open(target, "w:gz", compresslevel=6, dereference=False) as tar:
            def sanitize(entry):
                entry.uid = entry.gid = 0
                entry.uname = entry.gname = "root"
                return entry
            tar.add(image, arcname=image.name, filter=sanitize)
    return target


def linux_package(image, fmt, dest):
    # Keep install and removal declarative. Installing the application never runs user code.
    root = BUILD / ("payload-" + fmt)
    shutil.copytree(image, root / "opt/seekos", symlinks=True)
    desktop = root / "usr/share/applications/dev.seekos.SeekOS.desktop"
    desktop.parent.mkdir(parents=True)
    shutil.copyfile(TOOLS / "seekos.desktop", desktop)
    if fmt == "deb":
        control = root / "DEBIAN/control"
        control.parent.mkdir()
        template = (TOOLS / "control").read_text()
        control.write_text(template.replace("@VERSION@", VERSION))
        run(["dpkg-deb", "--root-owner-group", "-Zxz", "-z4", "--build", root, dest])
        for field, value in [("Package", "seekos"), ("Version", VERSION), ("Architecture", "amd64")]:
            check(output("dpkg-deb", "-f", dest, field) == value, f"Bad deb {field}")
        paths = output("dpkg-deb", "-c", dest)
    else:
        with tempfile.TemporaryDirectory(prefix="seekos-rpm-") as tmp:
            env = dict(os.environ, SEEKOS_PAYLOAD=str(root))
            run(["rpmbuild", "-bb", "--define", "_topdir " + tmp, "--define", "seekos_version " + VERSION,
                 TOOLS / "seekos.spec"], env=env)
            package, = Path(tmp, "RPMS").rglob("*.rpm")
            shutil.copyfile(package, dest)
        metadata = output("rpm", "-qp", "--queryformat", "%{NAME} %{VERSION} %{ARCH}", dest)
        check(metadata == f"seekos {VERSION} x86_64", "Bad RPM metadata")
        paths = output("rpm", "-qpl", dest)
    for path in ("/opt/seekos/bin/SeekOS", "/opt/seekos/lib/SeekOS.png", "/" + str(desktop.relative_to(root))):
        check(path in paths, f"Missing {path} in {fmt}")


def check_applications_link(link):
    check(link.is_symlink() and os.readlink(link) == "/Applications",
          "Expected Applications -> /Applications in the mounted DMG")


def mac_dmg(image, target):
    # Stage an explicit link so even a headless runner gets the same drag target.
    with tempfile.TemporaryDirectory(prefix="seekos-dmg-") as stage:
        root = Path(stage)
        run(["/usr/bin/ditto", image, root / "SeekOS.app"])
        (root / "Applications").symlink_to("/Applications", target_is_directory=True)
        run(["hdiutil", "create", "-volname", "SeekOS", "-srcfolder", root,
             "-fs", "HFS+", "-format", "UDZO", target])
    run(["hdiutil", "verify", target])
    with tempfile.TemporaryDirectory(prefix="seekos-mount-") as mount:
        run(["hdiutil", "attach", "-readonly", "-nobrowse", "-mountpoint", mount, target])
        try:
            check_applications_link(Path(mount, "Applications"))
            inspect_image(Path(mount, "SeekOS.app"), TOOLS / "icons/SeekOS.icns")
        finally:
            run(["hdiutil", "detach", mount])


def installer(image, fmt, base, jp):
    name = base + ("-setup" if WINDOWS else "") + "." + fmt
    target = OUT / name
    if SYSTEM == "Linux":
        linux_package(image, fmt, target)
    elif MAC:
        mac_dmg(image, target)
    else:
        dest = BUILD / ("native-" + fmt)
        args = [jp, "--type", fmt, "--app-image", image, "--dest", dest,
                "--name", "SeekOS", "--app-version", VERSION, "--vendor", "SeekOS",
                "--win-menu", "--win-menu-group", "SeekOS", "--win-shortcut-prompt",
                "--win-shortcut", "--win-per-user-install", "--win-upgrade-uuid", UPGRADE]
        run(args)
        original, = dest.glob("*." + fmt)
        original.rename(target)
        run(["powershell.exe", "-NoProfile", "-File", TOOLS / "inspect.ps1", target, VERSION, UPGRADE])
    check(target.stat().st_size > 0, f"Empty {fmt} installer")
    report("PASS inspected " + name)
    return target


def build():
    parser = argparse.ArgumentParser()
    parser.add_argument("target", choices=["image", "all", "deb", "rpm", "dmg", "msi", "exe"], default="image", nargs="?")
    parser.add_argument("--window", action="store_true", help="Also show and close a real JavaFX window")
    parser.add_argument("--repo", type=Path, default=Path.home() / ".m2/repository")
    options = parser.parse_args()
    label, _, _, _, supported = host_info()
    formats = supported if options.target == "all" else [] if options.target == "image" else [options.target]
    check(all(fmt in supported for fmt in formats), "Build this format on its native OS")
    jp, icon = preflight(formats)
    check(not BUILD.is_symlink(), "Refusing a symlinked target directory")
    repo = options.repo.resolve()
    wrapper = ["cmd.exe", "/d", "/c", "mvnw.cmd"] if WINDOWS else ["sh", "./mvnw"]
    run(wrapper + ["-B", "-ntp", "-Pdesktop", f"-Dmaven.repo.local={repo}", "clean", "verify"])
    report("PASS Maven clean verify with desktop profile")
    image = image_build(jp, icon, stage(repo))
    smoke(image, options.window)
    OUT.mkdir()
    base = f"SeekOS-{VERSION}-{label}"
    files = [archive(image, base)]
    files.extend(installer(image, fmt, base, jp) for fmt in formats)
    check(all(f.stat().st_size for f in files) and len(files) == 1 + len(formats), "Incomplete outputs")
    log = OUT / (base + "-checks.txt")
    log.write_text("\n".join(LOG) + "\n", encoding="utf-8")
    checksums = "".join(f"{digest(f)}  {f.name}\n" for f in files + [log])
    (OUT / (base + "-SHA256SUMS.txt")).write_text(checksums, encoding="ascii", newline="\n")
    print(checksums)


if __name__ == "__main__":
    try:
        build()
    except (OSError, RuntimeError, ValueError, subprocess.SubprocessError) as exc:
        sys.exit(f"Packaging failed. {exc}")
