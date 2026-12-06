# Debloat list sources — license check (W11.2, STEP 0)

Checked 2026-12-06, before any entry was imported.

## UAD-ng (Universal Android Debloater Next Generation)

- Repository:
  https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation
- Commit at check time: `61fda8ba7b07aff0fb1351e705455ae3961fb868`
  (default branch `main`).
- The package list lives in the repo (`crates/uad-core/src/uad_lists.rs`,
  fetched by the app from GitHub). There is **no separate license file
  for the list data** — the whole repository, list included, is under
  the single `LICENSE` file.
- **License: GNU General Public License v3.0 (GPL-3.0).** Confirmed
  three ways: the GitHub repository license field ("GNU General Public
  License v3.0 (GPL-3.0)"), the SPDX identifier `GPL-3.0-only` in
  third-party manifests of the project, and the `LICENSE` file in the
  repo root (standard GPL-3.0 text).

## What GPL-3.0 allows — and what it does not

GPL-3.0 does allow copying, modifying and redistributing the list,
but only **under GPL-3.0 terms**: it is a copyleft license. A
distributed work that contains GPL-licensed material must itself be
licensed under GPL-3.0, with corresponding source made available.
Attribution alone does **not** satisfy it — attribution is the
requirement of permissive licences (MIT / Apache-2.0 / CC-BY), not
of the GPL.

## Decision: NOT imported

Rubidium is not GPL-licensed. Shipping the UAD-ng list inside
Rubidium's assets would make the distributed app a combined work
under GPL-3.0 terms that Shabab has not agreed to, so **no UAD-ng
entry was imported** — not the package names, not the descriptions,
not the safety ratings.

`assets/debloat_db.json` therefore holds only a small seed of
well-known preinstalled packages, each marked `"verified": false`.
Unverified entries are **never removable** (see `DebloatGating`):
they show in the list with their provisional rating and a clear
"Unverified" mark, and the Remove button stays disabled. Nothing in
the seed was copied from UAD-ng — the package names are factual
identifiers of widely preinstalled apps and the descriptions are
written here, in our own words.

## What would change this decision

1. Rubidium is relicensed under GPL-3.0 (Shabab's call), or
2. a debloat list under a permissive licence (MIT / Apache-2.0 /
   CC-BY / CC0) is found — then import it with attribution in
   `debloat_db.json` metadata and here, or
3. UAD-ng relicenses the list data separately under a permissive
   licence (no such file exists as of the check above).

Until one of those happens, the Debloater rates nothing as
removable on its own: every entry a future list adds must carry
`"verified": true` and a real source, or it stays locked.
