# Native publisher workload generator, scoped cycle196

contract-v1.json and acquired source SHA were written before any generator execution. compose-post.lua is unchanged publisher material. Lua5.5.1 actually loads it; harness.lua stubs only require(socket).gettime and wrk.format. A fixed clock12345.678 plus real max_user_index=8 env and the same Lua PRNG/interpreter produce two identical20-request sequences. This is neither wrk2 execution nor HTTP serialization/network I/O nor DeathStarBench service execution.

check.py separately checks captured fields, bounds and deterministic equality. Replay: LUA_EXE=/path/to/lua python check.py from any directory. Native interpreter and commands/environment are recorded. No claim of same sequence across Lua/LuaJIT versions. Actual generator loops are inclusive, hence mentions1..6 and media1..5 under this source; these are observations/source properties, not an invented intended API rule.

A Python SyntaxWarning for a non-raw regex string was emitted during checker startup; verification completed and source/pattern behavior were unaffected. No runtime failure or oracle amendment. No backend acceptance, response assertions, functional application result, SLO, release acceptance or human benefit was checked. Source docGPLv2statement was read in195rootREADME; no further license audit here.

No service/container/ports/network capture or provider started. Nix binary-cache acquisition remains in the shared store; no system/user profile install or local package cache. All own files retained; no unrelated cleanup.
