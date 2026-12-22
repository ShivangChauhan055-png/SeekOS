import unittest
from pathlib import Path
import tempfile
from unittest.mock import Mock, patch

import build
from checksums import verify


class ReleaseTests(unittest.TestCase):
    def test_supported_architectures_and_artifact_names(self):
        for host, fx, formats in [
            (("Darwin", "arm64"), "mac-aarch64", ("dmg",)),
            (("Windows", "AMD64"), "win", ("msi", "exe")),
            (("Linux", "x86_64"), "linux", ("deb", "rpm")),
        ]:
            with patch.object(build, "SYSTEM", host[0]), patch.object(build.platform, "machine", return_value=host[1]):
                label, classifier, _, _, supported = build.host_info()
                self.assertEqual(classifier, fx)
                self.assertEqual(formats, supported)
                self.assertEqual(label, {"Darwin": "macos-arm64", "Windows": "windows-x64", "Linux": "linux-x86_64"}[host[0]])

    def test_reject_mislabelled_host(self):
        with patch.object(build, "SYSTEM", "Darwin"), patch.object(build.platform, "machine", return_value="x86_64"):
            with self.assertRaises(RuntimeError):
                build.host_info()

    def test_hash_rejects_change_and_omission(self):
        with tempfile.TemporaryDirectory() as directory:
            folder = Path(directory)
            archive = folder / "SeekOS-example.zip"
            archive.write_bytes(b"portable")
            manifest = folder / "SeekOS-example-SHA256SUMS.txt"
            manifest.write_text(build.digest(archive) + "  " + archive.name)
            verify(folder)
            archive.write_bytes(b"altered")
            with self.assertRaises(ValueError):
                verify(folder)
            manifest.write_text("")
            with self.assertRaises(ValueError):
                verify(folder)

    def test_applications_link_must_point_to_system_applications(self):
        link = Mock()
        link.is_symlink.return_value = False
        with self.assertRaises(RuntimeError):
            build.check_applications_link(link)
        link.is_symlink.return_value = True
        with patch.object(build.os, "readlink", return_value="/tmp/Applications"):
            with self.assertRaises(RuntimeError):
                build.check_applications_link(link)
        with patch.object(build.os, "readlink", return_value="/Applications"):
            build.check_applications_link(link)

    def test_dmg_stages_link_and_detaches_on_invalid_image(self):
        with patch.object(build, "run") as run, patch.object(Path, "symlink_to") as make_link, \
                patch.object(build, "check_applications_link") as check_link, \
                patch.object(build, "inspect_image", side_effect=RuntimeError("incomplete bundle")):
            image = Path("SeekOS.app")
            target = Path("SeekOS.dmg")
            with self.assertRaisesRegex(RuntimeError, "incomplete bundle"):
                build.mac_dmg(image, target)
        make_link.assert_called_once_with("/Applications", target_is_directory=True)
        copy, create, verify, attach, detach = [c.args[0] for c in run.call_args_list]
        self.assertEqual(copy, ["/usr/bin/ditto", image, create[create.index("-srcfolder") + 1] / image])
        self.assertEqual(create[:2], ["hdiutil", "create"])
        self.assertEqual(verify, ["hdiutil", "verify", target])
        self.assertIn("-readonly", attach)
        mount = attach[attach.index("-mountpoint") + 1]
        check_link.assert_called_once_with(Path(mount, "Applications"))
        self.assertEqual(detach, ["hdiutil", "detach", mount])

    def test_windows_options_and_module_path(self):
        source = Path(build.__file__).read_text()
        self.assertNotIn("--win-console", source)
        self.assertIn("--win-upgrade-uuid", source)
        self.assertIn("--module-path", source)
        self.assertIn("javafx.controls", build.MODULES)
        self.assertIn("java.se", build.MODULES)
