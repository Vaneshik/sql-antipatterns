# Public dataset, read-only extraction

Pinned source: SPEAR-SE/empirical-db-issue-data commit `1907b3695584ad5a70b8f9814a24217712d2af82`. Original XLSX bytes remain unchanged; sizes, SHA256 and Git blob SHA1 are in `acquisition.json`.

`*-cells.json` preserves each stored nonempty cell with sheet, row, A1 coordinate, OOXML type and resolved literal. Formula text/cache and hyperlink relationships are separate; neither workbook contains formulas or hyperlink objects. Plain issue/commit URL strings are still present. Blank styled cells are omitted; empty/absent values are not filled across merges.

`studied-rows.json` and `taxonomy-rows.json` provide header-named fields plus coordinates. `issue-row-join.json` joins taxonomy Issue to studied issue exactly; it does not fetch source issues or patches. `../048-dataset-inventory.json` contains counts, label rows, field availability and interpretation limits.

The spreadsheets read-only skill was applied. The bundled Artifact Tool Node executable failed before import on NixOS (exit127, generic Linux executable); `artifact-tool-setup.json` preserves that limit. No repair, authoring, re-export, recalculation, visual/native Excel verification or execution of repository Python scripts was performed. Exact storage extraction uses our `extract.py` with Python standard-library ZIP/XML, including links/cached formula distinctions unavailable from a plain value table.

Reproduce from originals with `python3 extract.py`, then `python3 inventory.py` in this directory. Those scripts only read originals and write JSON; `acquire.py` records the original connector/base64 and raw HTTP acquisition flow. The temporary base64 transport file has been removed, so acquire.py is a historical command record rather than a standalone current downloader. `inspect.mjs` is the attempted Artifact Tool reader, not a successful import.

Labels are the dataset authors' annotations, not our independently adjudicated SQL misuse or optimizer opportunity labels. No SQL execution or new bug corpus was created.
