# Reference package: pytest issue 13634 / merged fix 14018

LOCAL RESEARCH REFERENCE, ANSWER AND FIX INCLUDED. Not a blind benchmark, publication or newcomer outcome.

Original reporter: osvenskan. Fix contributor: Bubble-Interface (Michael Reznik added to AUTHORS). Repository copyright Holger Krekel and others; source LICENSE is MIT. Issue and PR prose have no separately verified reuse license; retain attribution, local research only, do not treat repository MIT as licensing all platform prose.

Pinned before: 8f5b07d87bf803622bb96227ed939f3c95f8809b, sole parent of after 004a96740fb990c7d6dc39bd305b08852635ec5d. PR 14018 metadata says merged 2025-12-29T11:16:10Z; merge SHA matches after; commit says Fixes #13634, PR says closes #13634. Before is actual parent, not a guessed release tag.

Static observations: source consider_pluginarg adds an early name.endswith("conftest.py") UsageError. testing/test_config.py test_config_does_not_load_blocked_plugin_from_args adds runpytest(str(p), "-p no:/path/to/conftest.py", "-s"), stderr ERROR:*Blocking conftest files*, ExitCode.USAGE_ERROR. Existing pytester context creates a test with capfd and tests capture-plugin blocking. This saved upstream regression is a reference solution, not a newly authored reproducer. Source claims and expected assertions are not observed fail/pass results.

Candidate inadequacy: issue author explicitly could not reproduce the original assertion in a simple project, and their production suite is unavailable. Maintainers asked for a reproducer, then agreed early rejection of unsupported conftest blocking was appropriate (comments 3289781456 and 3299236730). Thus this is NOT a verified independently reproducible original-crash task. It can support a future scoped CLI diagnostic regression exercise with the agreed early-error requirement, after separate authorized environment/oracle/runtime validation. Do not invent a crash reproducer.

Future independent task could ask a newcomer to add a regression for rejection of -p no:<path>/conftest.py with diagnostic and usage exit, given a separately authored policy requirement. Withhold answer/source-after/patch and meaningful file-location hints from that participant. This package is not blinded; it contains those answers. A second independent issue/task, tour, reviewer rubric, installed environment, fail-before/pass-after logs, assistance journal and actual newcomer are absent. No independence or learning result follows.

Saved full before source archive is pinned and small; not extracted. Relevant source/test/config/license files exist on both sides, changelog on after. No tests, package installation, formatters, patch application, compilation or domain runtime were performed. No downloaded instructions/code were executed. No external model calls, GitHub writes or publication. Acquisition/metadata parsing/hashing only.
