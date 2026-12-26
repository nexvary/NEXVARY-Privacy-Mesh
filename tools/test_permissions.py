"""Check Android package policy without installing an APK or using a device."""
import unittest
from ci import verify_badging


class PackagePolicy(unittest.TestCase):
    base = "com.nexvary.privacymesh"
    common = ("INTERNET", "ACCESS_NETWORK_STATE")
    lab = common + ("ACCESS_LOCAL_NETWORK",)

    def badging(self, suffix, permissions, api=37):
        return "\n".join([
            f"package: name='{self.base}{suffix}' versionCode='39'",
            f"targetSdkVersion:'{api}'",
            *(f"uses-permission: name='android.permission.{key}'" for key in permissions),
        ])

    def test_release_and_lab(self):
        for suffix in ("", ".internal", ".debug", ".capture"):
            listing = self.badging(suffix, self.lab if suffix else self.common)
            self.assertEqual(verify_badging(listing), self.base + suffix)

    def test_release_rejects_local_or_unrelated_permissions(self):
        for permissions in (self.lab, self.common + ("CAMERA",), ("INTERNET",)):
            with self.assertRaises(SystemExit):
                verify_badging(self.badging("", permissions))

    def test_ambiguous_manifest_is_rejected(self):
        listing = self.badging(".internal", self.lab)
        for extra in ("targetSdkVersion:'37'", "uses-permission: name='android.permission.INTERNET'",
                      "uses-permission-sdk-23: name='android.permission.INTERNET'"):
            with self.subTest(extra=extra), self.assertRaises(SystemExit):
                verify_badging(listing + "\n" + extra)

    def test_labs_require_network_consent_declaration(self):
        for suffix in (".internal", ".debug", ".capture"):
            with self.assertRaises(SystemExit):
                verify_badging(self.badging(suffix, self.common))

    def test_reject_wrong_package_target_and_versioned_permission(self):
        for listing in (
            self.badging(".unknown", self.lab),
            self.badging("", self.common, 35),
            self.badging("", self.common) + "\nuses-permission-sdk-23: name='android.permission.CAMERA'",
        ):
            with self.assertRaises(SystemExit):
                verify_badging(listing)


if __name__ == "__main__":
    unittest.main()
