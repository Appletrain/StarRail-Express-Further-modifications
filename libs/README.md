# Local Vendor Dependencies (`libs/`)

This directory does **not** track binary JARs in Git.

- `org.agmas:star_rail_express:5.0.0:dev` is resolved via Maven (`mavenLocal()` or Appletrain GitHub Packages).
- Third-party vendor JARs (`wathe`, `sre-lib`, `ratatouille`, `fabric-carpet`, `voicechat`, `exposure`, `ForgeConfigAPIPort`, `architectury`, `sodium`) are resolved automatically from `../../shared-libs/` (or `-PappletrainSharedLibs=<dir>` / `APPLETRAIN_SHARED_LIBS`, falling back to `libs/`).
