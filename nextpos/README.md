# NextPOS changes to RustDesk

This folder holds what NextPOS adds to RustDesk to build its support program. The rules and records for it live in the `nextposv2-remote-backend` repository.

- `make_workflow.py` writes `.github/workflows/nextpos-build.yml` from RustDesk's own build workflow. Run `python3 nextpos/make_workflow.py --check` to confirm the two match.
- `make_icons.py` makes the NextPOS icons.
- `check_brand.py` and `brand-allowlist.txt` are the brand check that runs on every pull request.

Every pull request to master runs two checks: the NextPOS build (Windows and Android, with no signing or server secrets) and the brand check.
