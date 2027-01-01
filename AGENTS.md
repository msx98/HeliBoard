# HeliBoard Personal

## Working directory

Use the root of this checkout (`/home/user/Repositories/HeliBoardPersonal` on the project host). Keep `AGENTS.md` and `TODO.md` tracked. Use `TODO.md` for open work and verification status.

## Project

This is the personal Android fork of HeliBoard. The visual references are in `~/keyboard/layout/` and `~/aa.txt` records the original emoji-panel feedback.

## Build and edit

- Run `make` to build and verify a local APK at `~/android-builds/HeliBoard.apk`. Override `APK_DEST` to publish elsewhere. The Makefile uses the shared `/mnt/local2/android-dev` toolchain when the related environment variables are unset.
- Keep the emoji palette, search UI, and query keyboard in the existing IME window. Only an explicitly selected emoji should be sent to the editor from emoji search.
- Pushing to GitHub triggers the APK build. On `main`, the workflow signs and publishes a commit-specific release.
