# Experimental migration from 1.0.2

Keep the original installation, encrypted file and separate password. Never clear or uninstall the old app or install a differently signed package over it. Use a separate .debug vault with synthetic data.

1. Export NXB1 from an isolated reference installation. Record identity, aliases, IDs, timestamps and verification flags.
2. Back up the destination vault first. In Settings choose Import NXB1, select the local file, unlock again, then enter the 8–128 character backup password.
3. Compare the short fingerprint and counts before confirming. Only identity and contacts are replaced. Local PIN, settings and audit stay local. No browsing or transfer history is imported.
4. Check every record on a separate device before any removal. Stop on a mismatch. The lab limits files to 1 MiB and 250 contacts. Duplicate IDs, malformed fields and noncanonical files are rejected. Never reset on a read error.
5. A sample from the original exporter was tested. Full UI migration, disk exhaustion, interruption and physical hardware testing remain open. Same-certificate upgrades are a separate test.
