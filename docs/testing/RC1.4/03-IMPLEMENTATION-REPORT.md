# RC1.4 implementation record
The base f34411a contains build 38 despite its branch name. The comparison branch is release/1.1.0-rc1.2. Use git log --reverse f34411a..HEAD and git diff f34411a for the change log. The tested application sources match e38ef7a. Build metadata can vary with the checkout. Earlier revisions and field evidence remain in place.
- Raise version after checking history. Preserve internal, capture, debug and production identities.
- Replace repeated directory row inflation with ten reusable rows. Build normalized names, sort keys and display fingerprints on workers. Editing an ID drops verification. Bulk deletion uses a frozen selection and confirmation.
- Reauthenticate PIN changes under the vault lock. Persist failed attempts. Store idle timeout, checked export metadata and installation certificate lists inside the encrypted vault. No new NXB1 fields.
- Add lab Wi-Fi transfer independent of proxy transport. NSD supplies untrusted hints. Require full certificate pins and explicit consent. One channel per operation, one active UI transfer per handset.
- Add field and emulator guards, separate evidence and a bilingual static site. Keep placeholders out of the application. UI review is incomplete. The large Activity still needs decomposition.
- Initial failures included proxy access, incomplete local SDK metadata, missing JDK compiler, JDK trust store mismatch and an internal Kotlin lint resolver exception. Use JDK 17, the system trust store, verified Google package metadata and a stable source tree. The clean repeat passed without suppressing lint. No platform or cryptographic downgrade.

## Final local checks
The development branch accepted the manual workflow. The default branch is unchanged. LOCAL CI PASSED using MESH_OFFLINE=1 bash tools/ci.sh. GITHUB ACTIONS NOT RUN. Release and internal unsigned packages and debug APK passed static checks. Lint checks remained enabled. Native 16 KiB static alignment checks do not establish runtime compatibility. The connected task first lacked offline UTP dependencies. After resolving these it stopped with No connected devices. No Android test ran.
The owner artifact embeds d16af97. Reports added after that build do not change application inputs. Use the matching entry in 21 and never install the unsigned file.
